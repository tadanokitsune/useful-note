package com.usefulnote.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class NotebookRepository(private val context: Context) {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val notebooksRoot: File
        get() = File(context.filesDir, "notebooks").apply { mkdirs() }

    private val prefsFile: File
        get() = File(context.filesDir, "preferences.json")

    private val imageCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun notebookDir(notebookId: String): File =
        File(notebooksRoot, notebookId).apply { mkdirs() }

    fun assetsDir(notebookId: String): File =
        File(notebookDir(notebookId), "assets").apply { mkdirs() }

    fun pdfFile(notebookId: String, fileName: String): File =
        File(notebookDir(notebookId), fileName)

    fun assetFile(notebookId: String, fileName: String): File =
        File(assetsDir(notebookId), fileName)

    suspend fun listNotebooks(): List<Notebook> = withContext(Dispatchers.IO) {
        val dirs = notebooksRoot.listFiles { f -> f.isDirectory } ?: return@withContext emptyList()
        dirs.mapNotNull { dir ->
            val file = File(dir, "notebook.json")
            if (!file.exists()) return@mapNotNull null
            runCatching { json.decodeFromString<Notebook>(file.readText()) }.getOrNull()
        }.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenByDescending { it.updatedAt })
    }

    suspend fun loadNotebook(id: String): Notebook? = withContext(Dispatchers.IO) {
        val file = File(notebookDir(id), "notebook.json")
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<Notebook>(file.readText()) }.getOrNull()
    }

    suspend fun saveNotebook(notebook: Notebook) = withContext(Dispatchers.IO) {
        val updated = notebook.copy(updatedAt = System.currentTimeMillis())
        val dir = notebookDir(updated.id)
        val tmp = File(dir, "notebook.json.tmp")
        val target = File(dir, "notebook.json")
        tmp.writeText(json.encodeToString(updated))
        tmp.renameTo(target)
    }

    suspend fun createNotebook(
        title: String,
        paperSize: PaperSize,
        orientation: PaperOrientation,
        template: PaperTemplate,
        backgroundColor: PaperBackgroundColor,
        folderName: String = "",
        coverTemplate: String? = null,
        coverImageBitmap: Bitmap? = null
    ): Notebook = withContext(Dispatchers.IO) {
        val (w, h) = paperSize.dimensionsFor(orientation)
        val baseNotebook = Notebook(
            title = title.ifBlank { "無題のノート" },
            folderName = folderName.trim(),
            defaultPaperSize = paperSize,
            defaultOrientation = orientation,
            defaultTemplate = template,
            defaultBackgroundColor = backgroundColor,
            coverTemplate = if (coverImageBitmap == null) coverTemplate else null,
            pages = listOf(
                PageData(
                    widthPt = w,
                    heightPt = h,
                    template = template,
                    backgroundColor = backgroundColor
                )
            )
        )
        val coverImgName = if (coverImageBitmap != null) {
            saveImageBitmap(baseNotebook.id, coverImageBitmap)
        } else null
        val notebook = if (coverImgName != null) {
            baseNotebook.copy(coverTemplate = null, coverImageFileName = coverImgName)
        } else baseNotebook
        saveNotebook(notebook)
        notebook
    }

    suspend fun setNotebookCover(
        id: String,
        coverTemplate: String?,
        coverImageBitmap: Bitmap?
    ): Notebook? = withContext(Dispatchers.IO) {
        val nb = loadNotebook(id) ?: return@withContext null
        val coverImgName = if (coverImageBitmap != null) saveImageBitmap(id, coverImageBitmap) else null
        val updated = nb.copy(
            coverTemplate = if (coverImgName == null) coverTemplate else null,
            coverImageFileName = coverImgName,
            updatedAt = System.currentTimeMillis()
        )
        saveNotebook(updated)
        updated
    }

    suspend fun deleteNotebook(id: String) = withContext(Dispatchers.IO) {
        notebookDir(id).deleteRecursively()
    }

    suspend fun renameNotebook(id: String, newTitle: String): Notebook? = withContext(Dispatchers.IO) {
        val nb = loadNotebook(id) ?: return@withContext null
        val updated = nb.copy(title = newTitle.ifBlank { nb.title }, updatedAt = System.currentTimeMillis())
        saveNotebook(updated)
        updated
    }

    suspend fun togglePinNotebook(id: String): Notebook? = withContext(Dispatchers.IO) {
        val nb = loadNotebook(id) ?: return@withContext null
        val updated = nb.copy(isPinned = !nb.isPinned)
        saveNotebook(updated)
        updated
    }

    suspend fun setNotebookFolder(id: String, folderName: String): Notebook? = withContext(Dispatchers.IO) {
        val nb = loadNotebook(id) ?: return@withContext null
        val updated = nb.copy(folderName = folderName.trim())
        saveNotebook(updated)
        updated
    }

    suspend fun duplicateNotebook(id: String): Notebook? = withContext(Dispatchers.IO) {
        val orig = loadNotebook(id) ?: return@withContext null
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val srcDir = notebookDir(id)
        val dstDir = notebookDir(newId)
        // Copy PDFs & assets directory
        srcDir.listFiles()?.forEach { child ->
            if (child.isFile && child.name != "notebook.json" && child.name != "notebook.json.tmp") {
                child.copyTo(File(dstDir, child.name), overwrite = true)
            } else if (child.isDirectory && child.name == "assets") {
                val dstAssets = assetsDir(newId)
                child.listFiles { f -> f.isFile }?.forEach { asset ->
                    asset.copyTo(File(dstAssets, asset.name), overwrite = true)
                }
            }
        }
        val copy = orig.copy(
            id = newId,
            title = "${orig.title} のコピー",
            createdAt = now,
            updatedAt = now,
            isPinned = false,
            pages = orig.pages.map { it.copy(id = UUID.randomUUID().toString()) }
        )
        saveNotebook(copy)
        copy
    }

    suspend fun saveImageBitmap(notebookId: String, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val fileName = "${UUID.randomUUID()}.png"
        val outFile = assetFile(notebookId, fileName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        imageCache.put("$notebookId/$fileName", bitmap)
        fileName
    }

    suspend fun importImageFromUri(notebookId: String, uri: Uri): Pair<String, Bitmap>? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sampleSize = 1
            val maxDim = 2048
            while (opts.outWidth / sampleSize > maxDim || opts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@withContext null
            val fileName = saveImageBitmap(notebookId, bitmap)
            fileName to bitmap
        }.getOrNull()
    }

    fun getImageBitmapSync(notebookId: String, fileName: String): Bitmap? {
        val key = "$notebookId/$fileName"
        imageCache.get(key)?.let { return it }
        val file = assetFile(notebookId, fileName)
        if (!file.exists()) return null
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        imageCache.put(key, bmp)
        return bmp
    }

    suspend fun loadPreferences(): AppPreferences = withContext(Dispatchers.IO) {
        if (!prefsFile.exists()) return@withContext AppPreferences()
        runCatching { json.decodeFromString<AppPreferences>(prefsFile.readText()) }
            .getOrDefault(AppPreferences())
    }

    suspend fun savePreferences(prefs: AppPreferences) = withContext(Dispatchers.IO) {
        prefsFile.writeText(json.encodeToString(prefs))
    }

    private val stickersFile: File
        get() = File(context.filesDir, "stickers.json")

    suspend fun loadStickers(): List<com.usefulnote.app.model.StickerItem> = withContext(Dispatchers.IO) {
        if (!stickersFile.exists()) return@withContext com.usefulnote.app.model.DefaultStickers.presets()
        runCatching {
            json.decodeFromString<List<com.usefulnote.app.model.StickerItem>>(stickersFile.readText())
        }.getOrElse { com.usefulnote.app.model.DefaultStickers.presets() }
    }

    suspend fun saveStickers(stickers: List<com.usefulnote.app.model.StickerItem>) = withContext(Dispatchers.IO) {
        stickersFile.writeText(json.encodeToString(stickers))
    }
}
