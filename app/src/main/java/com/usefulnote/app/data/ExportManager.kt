package com.usefulnote.app.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.usefulnote.app.engine.LassoEngine
import com.usefulnote.app.engine.LassoSelection
import com.usefulnote.app.engine.StrokeRenderer
import com.usefulnote.app.engine.captureSelectionBitmap
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

enum class ExportFormat(val labelJa: String, val mimeType: String, val extension: String) {
    PDF("PDF", "application/pdf", "pdf"),
    JPEG("JPEG", "image/jpeg", "jpg"),
    PNG("PNG", "image/png", "png")
}

enum class ExportScope(val labelJa: String) {
    CURRENT_PAGE("現在のページ"),
    SELECTED_PAGES("選択したページ"),
    ALL_PAGES("すべてのページ"),
    LASSO_SELECTION("投げ縄選択範囲")
}

enum class ExportAction(val labelJa: String) {
    DOWNLOAD("ダウンロード保存"),
    COPY("クリップボードにコピー"),
    SHARE("共有"),
    PRINT("プリント")
}

data class ExportResult(
    val success: Boolean,
    val message: String,
    val shareIntent: Intent? = null,
    val printFile: File? = null,
    val printJobName: String? = null
)

/**
 * Exports notebook pages, annotated PDFs, or lasso-selected screenshots as PDF / JPEG / PNG / ZIP
 * with Download (MediaStore), Clipboard Copy (FileProvider ClipData), and Android Share Sheet.
 */
class ExportManager(
    private val context: Context,
    private val repository: NotebookRepository,
    private val pdfImporter: PdfImporter
) {
    private val exportCacheDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun preparePageForExport(
        page: PageData,
        includePaperBackground: Boolean,
        includeAnnotations: Boolean
    ): PageData {
        var p = page
        if (!includePaperBackground) {
            p = p.copy(
                template = com.usefulnote.app.model.PaperTemplate.BLANK,
                backgroundColor = com.usefulnote.app.model.PaperBackgroundColor.WHITE
            )
        }
        if (!includeAnnotations) {
            p = p.copy(
                strokes = emptyList(),
                images = emptyList(),
                textBoxes = emptyList(),
                maskTapes = emptyList()
            )
        }
        return p
    }

    suspend fun export(
        notebook: Notebook,
        currentPageIndex: Int,
        format: ExportFormat,
        scope: ExportScope,
        action: ExportAction,
        lassoSelection: LassoSelection? = null,
        selectedPageIndices: Set<Int> = emptySet(),
        includePaperBackground: Boolean = true,
        includeAnnotations: Boolean = true,
        packAsZip: Boolean = false,
        customFileName: String? = null,
        pdfFlattened: Boolean = true,
        includeSearchableOcr: Boolean = true
    ): ExportResult = withContext(Dispatchers.IO) {
        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val rawBase = customFileName?.trim()?.takeIf { it.isNotEmpty() } ?: notebook.title
            val safeTitle = rawBase.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "note" }
            val effectiveFormat = if (action == ExportAction.PRINT) ExportFormat.PDF else format
            val fileName = if (!customFileName.isNullOrBlank()) {
                val lower = safeTitle.lowercase(Locale.US)
                if (lower.endsWith(".${effectiveFormat.extension}")) safeTitle else "${safeTitle}.${effectiveFormat.extension}"
            } else {
                "${safeTitle}_${timestamp}.${effectiveFormat.extension}"
            }
            val tempFile = File(exportCacheDir, fileName)

            val targetIndices: List<Int> = when (scope) {
                ExportScope.ALL_PAGES -> notebook.pages.indices.toList()
                ExportScope.SELECTED_PAGES -> {
                    val chosen = selectedPageIndices.filter { it in notebook.pages.indices }.sorted()
                    if (chosen.isNotEmpty()) chosen else listOf(currentPageIndex.coerceIn(notebook.pages.indices))
                }
                ExportScope.CURRENT_PAGE, ExportScope.LASSO_SELECTION ->
                    listOf(currentPageIndex.coerceIn(notebook.pages.indices))
            }

            // Multi-page image export (individual files OR bundled ZIP)
            if (effectiveFormat != ExportFormat.PDF && scope != ExportScope.LASSO_SELECTION && targetIndices.size > 1) {
                val compressFormat = if (effectiveFormat == ExportFormat.JPEG) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                val renderedFiles = mutableListOf<Pair<String, File>>()
                for (pIdx in targetIndices) {
                    val page = notebook.pages[pIdx]
                    val pdfBg = page.pdfFileName?.let { fn ->
                        page.pdfPageIndex?.let { idx -> pdfImporter.renderPdfPage(notebook.id, fn, idx, 3.0f) }
                    }
                    val pToRender = preparePageForExport(page, includePaperBackground, includeAnnotations)
                    val bmp = renderPageBitmap(
                        notebookId = notebook.id,
                        page = pToRender,
                        pdfBackground = pdfBg,
                        scaleFactor = 3.0f,
                        includePaperBackground = includePaperBackground || effectiveFormat == ExportFormat.JPEG
                    )
                    val pageFileName = "${safeTitle}_P${(pIdx + 1).toString().padStart(2, '0')}.${effectiveFormat.extension}"
                    val outFile = File(exportCacheDir, pageFileName)
                    FileOutputStream(outFile).use { fos -> bmp.compress(compressFormat, 95, fos) }
                    bmp.recycle()
                    renderedFiles.add(pageFileName to outFile)
                }

                if (packAsZip) {
                    val zipName = "${safeTitle}.zip"
                    val zipFile = File(exportCacheDir, zipName)
                    ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                        for ((entryName, file) in renderedFiles) {
                            zos.putNextEntry(ZipEntry(entryName))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                    return@runCatching when (action) {
                        ExportAction.DOWNLOAD -> {
                            val savedPath = saveRawToDownloads(zipFile, zipName, "application/zip")
                            ExportResult(true, "ZIPを保存しました (${renderedFiles.size}枚): $savedPath")
                        }
                        ExportAction.COPY -> {
                            val uri = fileProviderUri(zipFile)
                            withContext(Dispatchers.Main) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, zipName, uri))
                            }
                            ExportResult(true, "ZIP (${renderedFiles.size}枚) をクリップボードにコピーしました")
                        }
                        ExportAction.SHARE, ExportAction.PRINT -> {
                            val uri = fileProviderUri(zipFile)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, notebook.title)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ExportResult(true, "ZIPを共有します", shareIntent = Intent.createChooser(intent, "ZIPを共有"))
                        }
                    }
                } else {
                    return@runCatching when (action) {
                        ExportAction.DOWNLOAD -> {
                            renderedFiles.forEach { (name, file) ->
                                saveToMediaStore(file, name, effectiveFormat)
                            }
                            ExportResult(true, "${renderedFiles.size}枚の${effectiveFormat.labelJa}画像を保存しました (Pictures/UfulNote)")
                        }
                        ExportAction.COPY -> {
                            val first = renderedFiles.first()
                            val uri = fileProviderUri(first.second)
                            withContext(Dispatchers.Main) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, first.first, uri))
                            }
                            ExportResult(true, "Androidのクリップボードは1枚ずつのため1枚目をコピーしました（一括は保存またはZIPをご利用ください）")
                        }
                        ExportAction.SHARE, ExportAction.PRINT -> {
                            val uris = ArrayList<Uri>(renderedFiles.map { fileProviderUri(it.second) })
                            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                type = effectiveFormat.mimeType
                                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                putExtra(Intent.EXTRA_SUBJECT, notebook.title)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ExportResult(true, "${renderedFiles.size}枚の画像を共有します", shareIntent = Intent.createChooser(intent, "${effectiveFormat.labelJa}を共有"))
                        }
                    }
                }
            }

            when (effectiveFormat) {
                ExportFormat.PDF -> {
                    val pagesToExport = targetIndices.map { notebook.pages[it] }
                    writePdfFile(
                        notebookId = notebook.id,
                        pages = pagesToExport,
                        outFile = tempFile,
                        includePaperBackground = includePaperBackground,
                        includeAnnotations = includeAnnotations,
                        pdfFlattened = pdfFlattened && action != ExportAction.PRINT,
                        includeSearchableOcr = includeSearchableOcr && action != ExportAction.PRINT
                    )
                }

                ExportFormat.JPEG, ExportFormat.PNG -> {
                    val pageIdxForImage = targetIndices.first()
                    val page = notebook.pages[pageIdxForImage]
                    val bitmap = if (scope == ExportScope.LASSO_SELECTION && lassoSelection != null && !lassoSelection.isEmpty) {
                        val pdfFn = page.pdfFileName
                        val pdfIdx = page.pdfPageIndex
                        val isRotated = ((page.rotationDeg % 360) + 360) % 360 != 0
                        val pdfBgForRotated = if (isRotated && pdfFn != null && pdfIdx != null) {
                            pdfImporter.renderPdfPage(notebook.id, pdfFn, pdfIdx, 4.0f)
                        } else {
                            null
                        }
                        val pdfCropRenderer: ((com.usefulnote.app.model.RectBounds, Int, Int) -> Bitmap?)? =
                            if (!isRotated && pdfFn != null && pdfIdx != null) {
                                { rect, w, h -> pdfImporter.renderPdfCropSync(notebook.id, pdfFn, pdfIdx, rect, w, h) }
                            } else {
                                null
                            }
                        LassoEngine.captureSelectionBitmap(
                            page = preparePageForExport(page, includePaperBackground, includeAnnotations),
                            selection = lassoSelection,
                            pdfBackground = pdfBgForRotated,
                            imageProvider = { repository.getImageBitmapSync(notebook.id, it) },
                            includePaperBackground = includePaperBackground || format == ExportFormat.JPEG,
                            scaleFactor = null,
                            pdfCropRenderer = pdfCropRenderer
                        ) ?: error("選択範囲の画像を作成できませんでした")
                    } else {
                        val pdfBg = page.pdfFileName?.let { fn ->
                            page.pdfPageIndex?.let { idx -> pdfImporter.renderPdfPage(notebook.id, fn, idx, 4.0f) }
                        }
                        val pToRender = preparePageForExport(page, includePaperBackground, includeAnnotations)
                        renderPageBitmap(
                            notebookId = notebook.id,
                            page = pToRender,
                            pdfBackground = pdfBg,
                            scaleFactor = 4.0f,
                            includePaperBackground = includePaperBackground || format == ExportFormat.JPEG
                        )
                    }

                    FileOutputStream(tempFile).use { fos ->
                        val compressFormat = if (format == ExportFormat.JPEG) {
                            Bitmap.CompressFormat.JPEG
                        } else {
                            Bitmap.CompressFormat.PNG
                        }
                        bitmap.compress(compressFormat, 98, fos)
                    }
                    bitmap.recycle()
                }
            }

            when (action) {
                ExportAction.DOWNLOAD -> {
                    val savedPath = saveToMediaStore(tempFile, fileName, effectiveFormat)
                    ExportResult(true, "保存しました: $savedPath")
                }

                ExportAction.COPY -> {
                    val uri = fileProviderUri(tempFile)
                    withContext(Dispatchers.Main) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newUri(context.contentResolver, fileName, uri)
                        clipboard.setPrimaryClip(clip)
                    }
                    ExportResult(true, "${effectiveFormat.labelJa}をクリップボードにコピーしました")
                }

                ExportAction.SHARE -> {
                    val uri = fileProviderUri(tempFile)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = effectiveFormat.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, notebook.title)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(intent, "${effectiveFormat.labelJa}を共有")
                    ExportResult(true, "共有シートを開きます", shareIntent = chooser)
                }

                ExportAction.PRINT -> {
                    ExportResult(true, "プリント画面を開きます", printFile = tempFile, printJobName = safeTitle)
                }
            }
        }.getOrElse { e ->
            ExportResult(false, "書き出しに失敗しました: ${e.message ?: "不明なエラー"}")
        }
    }

    private suspend fun writePdfFile(
        notebookId: String,
        pages: List<PageData>,
        outFile: File,
        includePaperBackground: Boolean,
        includeAnnotations: Boolean,
        pdfFlattened: Boolean = true,
        includeSearchableOcr: Boolean = true
    ) {
        val document = PdfDocument()
        try {
            pages.forEachIndexed { idx, page ->
                val pw = page.widthPt.roundToInt().coerceAtLeast(72)
                val ph = page.heightPt.roundToInt().coerceAtLeast(72)
                val pageInfo = PdfDocument.PageInfo.Builder(pw, ph, idx + 1).create()
                val pdfPage = document.startPage(pageInfo)
                val pdfBg = page.pdfFileName?.let { fn ->
                    page.pdfPageIndex?.let { pIdx -> pdfImporter.renderPdfPage(notebookId, fn, pIdx, 3.0f) }
                }
                val pageToRender = preparePageForExport(page, includePaperBackground, includeAnnotations)
                if (pdfFlattened) {
                    val bmp = renderPageBitmap(
                        notebookId = notebookId,
                        page = pageToRender,
                        pdfBackground = pdfBg,
                        scaleFactor = 2.5f,
                        includePaperBackground = true
                    )
                    pdfPage.canvas.drawBitmap(
                        bmp,
                        null,
                        android.graphics.RectF(0f, 0f, pw.toFloat(), ph.toFloat()),
                        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                    )
                    bmp.recycle()
                } else {
                    StrokeRenderer.renderPage(
                        canvas = pdfPage.canvas,
                        page = pageToRender,
                        pdfBackground = pdfBg,
                        imageProvider = { repository.getImageBitmapSync(notebookId, it) },
                        includePaperBackground = true
                    )
                }

                if (includeSearchableOcr && includeAnnotations) {
                    val ocrLines = buildList {
                        val rec = page.recognizedText.trim()
                        if (rec.isNotEmpty()) addAll(rec.lines())
                        page.textBoxes.forEach { tb ->
                            val t = tb.text.trim()
                            if (t.isNotEmpty()) addAll(t.lines())
                        }
                    }
                    if (ocrLines.isNotEmpty()) {
                        val invisiblePaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.TRANSPARENT
                            textSize = 9f
                        }
                        var y = 16f
                        for (line in ocrLines) {
                            if (y > ph - 12f) break
                            pdfPage.canvas.drawText(line, 12f, y, invisiblePaint)
                            y += 12f
                        }
                    }
                }

                document.finishPage(pdfPage)
            }
            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            document.close()
        }
    }

    private fun renderPageBitmap(
        notebookId: String,
        page: PageData,
        pdfBackground: Bitmap?,
        scaleFactor: Float,
        includePaperBackground: Boolean
    ): Bitmap {
        val w = (page.widthPt * scaleFactor).roundToInt().coerceIn(64, 4096)
        val h = (page.heightPt * scaleFactor).roundToInt().coerceIn(64, 4096)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scaleFactor, scaleFactor)
        StrokeRenderer.renderPage(
            canvas = canvas,
            page = page,
            pdfBackground = pdfBackground,
            imageProvider = { repository.getImageBitmapSync(notebookId, it) },
            includePaperBackground = includePaperBackground
        )
        return bmp
    }

    private fun saveRawToDownloads(sourceFile: File, displayName: String, mimeType: String): String {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/UfulNote")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                return "Downloads/UfulNote/$displayName"
            }
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "UfulNote").apply { mkdirs() }
        val dest = File(dir, displayName)
        sourceFile.copyTo(dest, overwrite = true)
        return dest.absolutePath
    }

    private fun saveToMediaStore(sourceFile: File, displayName: String, format: ExportFormat): String {
        if (format == ExportFormat.PDF) {
            return saveRawToDownloads(sourceFile, displayName, format.mimeType)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/UfulNote")
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            return "Pictures/UfulNote/$displayName"
        }
        error("保存先を作成できませんでした")
    }

    private fun fileProviderUri(file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
