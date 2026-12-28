package com.usefulnote.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Imports PDF documents into UsefulNote for full handwriting/highlighter annotation,
 * and renders crisp high-DPI page bitmaps using Android's native PdfRenderer.
 */
class PdfImporter(
    private val context: Context,
    private val repository: NotebookRepository
) {
    private val pdfPageCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun importPdfAsNotebook(uri: Uri): Notebook? = withContext(Dispatchers.IO) {
        runCatching {
            val notebookId = UUID.randomUUID().toString()
            val pdfFileName = "source.pdf"
            val destFile = repository.pdfFile(notebookId, pdfFileName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            val pages = mutableListOf<PageData>()
            ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) return@withContext null
                    for (i in 0 until count) {
                        renderer.openPage(i).use { pdfPage ->
                            pages.add(
                                PageData(
                                    widthPt = pdfPage.width.toFloat().coerceAtLeast(100f),
                                    heightPt = pdfPage.height.toFloat().coerceAtLeast(100f),
                                    template = PaperTemplate.BLANK,
                                    backgroundColor = PaperBackgroundColor.WHITE,
                                    pdfFileName = pdfFileName,
                                    pdfPageIndex = i
                                )
                            )
                        }
                    }
                }
            }

            val title = queryDisplayName(uri)?.removeSuffix(".pdf")?.removeSuffix(".PDF")
                ?: "PDFノート"

            val notebook = Notebook(
                id = notebookId,
                title = title,
                isPdfNotebook = true,
                pages = pages
            )
            repository.saveNotebook(notebook)
            notebook
        }.getOrNull()
    }

    suspend fun renderPdfPage(
        notebookId: String,
        pdfFileName: String,
        pageIndex: Int,
        scale: Float = 2.5f
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$notebookId/$pdfFileName/$pageIndex/$scale"
        pdfPageCache.get(key)?.let { return@withContext it }

        val file = repository.pdfFile(notebookId, pdfFileName)
        if (!file.exists()) return@withContext null

        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                    renderer.openPage(pageIndex).use { page ->
                        val bmpW = (page.width * scale).roundToInt().coerceIn(64, 3200)
                        val bmpH = (page.height * scale).roundToInt().coerceIn(64, 3200)
                        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pdfPageCache.put(key, bmp)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * Renders a specific cropped region of a PDF page directly at ultra-high resolution
     * using RENDER_MODE_FOR_PRINT so PDF text and diagrams stay razor-sharp in screenshots.
     */
    fun renderPdfCropSync(
        notebookId: String,
        pdfFileName: String,
        pageIndex: Int,
        cropRectPt: com.usefulnote.app.model.RectBounds,
        outWidthPx: Int,
        outHeightPx: Int
    ): Bitmap? {
        val file = repository.pdfFile(notebookId, pdfFileName)
        if (!file.exists()) return null

        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return null
                    renderer.openPage(pageIndex).use { page ->
                        val bmp = Bitmap.createBitmap(
                            outWidthPx.coerceIn(32, 4096),
                            outHeightPx.coerceIn(32, 4096),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(Color.WHITE)
                        val scaleX = bmp.width.toFloat() / cropRectPt.width.coerceAtLeast(1f)
                        val scaleY = bmp.height.toFloat() / cropRectPt.height.coerceAtLeast(1f)
                        val matrix = android.graphics.Matrix().apply {
                            postTranslate(-cropRectPt.left, -cropRectPt.top)
                            postScale(scaleX, scaleY)
                        }
                        page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    suspend fun importDocumentAsNotebook(uri: Uri): Notebook? = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri) ?: "アップロード"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        when {
            ext == "pdf" || mime == "application/pdf" -> importPdfAsNotebook(uri)
            ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") || mime.startsWith("image/") ->
                importImageAsNotebook(uri, displayName)
            ext == "pptx" || mime.contains("presentationml") ->
                importPptxAsNotebook(uri, displayName)
            ext == "docx" || mime.contains("wordprocessingml") ->
                importDocxAsNotebook(uri, displayName)
            else -> importPdfAsNotebook(uri)
        }
    }

    private suspend fun importImageAsNotebook(uri: Uri, displayName: String): Notebook? = withContext(Dispatchers.IO) {
        runCatching {
            val notebookId = UUID.randomUUID().toString()
            val ext = displayName.substringAfterLast('.', "png").lowercase().ifBlank { "png" }
            val imgFileName = "img_upload_${UUID.randomUUID()}.$ext"
            val destFile = repository.assetFile(notebookId, imgFileName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: return@withContext null

            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(destFile.absolutePath, opts)
            val bmpW = opts.outWidth.coerceAtLeast(1)
            val bmpH = opts.outHeight.coerceAtLeast(1)
            val isLandscape = bmpW > bmpH
            val pageW = if (isLandscape) 842f else 595f
            val pageH = (pageW * (bmpH.toFloat() / bmpW.toFloat())).coerceIn(320f, 1400f)

            val imgItem = com.usefulnote.app.model.PastedImage(
                fileName = imgFileName,
                x = 0f,
                y = 0f,
                width = pageW,
                height = pageH,
                zIndex = 0
            )
            val title = displayName.substringBeforeLast('.').ifBlank { "画像ノート" }
            val nb = Notebook(
                id = notebookId,
                title = title,
                defaultOrientation = if (isLandscape) com.usefulnote.app.model.PaperOrientation.LANDSCAPE else com.usefulnote.app.model.PaperOrientation.PORTRAIT,
                defaultTemplate = PaperTemplate.BLANK,
                defaultBackgroundColor = PaperBackgroundColor.WHITE,
                pages = listOf(
                    PageData(
                        widthPt = pageW,
                        heightPt = pageH,
                        template = PaperTemplate.BLANK,
                        backgroundColor = PaperBackgroundColor.WHITE,
                        images = listOf(imgItem)
                    )
                )
            )
            repository.saveNotebook(nb)
            nb
        }.getOrNull()
    }

    private suspend fun importPptxAsNotebook(uri: Uri, displayName: String): Notebook? = withContext(Dispatchers.IO) {
        runCatching {
            val notebookId = UUID.randomUUID().toString()
            val entries = readZipEntries(uri)
            val slideKeys = entries.keys
                .filter { Regex("^ppt/slides/slide\\d+\\.xml$", RegexOption.IGNORE_CASE).matches(it) }
                .sortedBy { Regex("slide(\\d+)\\.xml", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }

            val slideW = 792f
            val slideH = 446f
            val pages = mutableListOf<PageData>()

            for (slideKey in slideKeys) {
                val xmlBytes = entries[slideKey] ?: continue
                val paragraphs = extractXmlParagraphs(xmlBytes, pTag = "p", tTag = "t")

                // Extract slide images via _rels
                val slideFile = slideKey.substringAfterLast('/')
                val relsBytes = entries["ppt/slides/_rels/$slideFile.rels"]
                val images = mutableListOf<com.usefulnote.app.model.PastedImage>()
                if (relsBytes != null) {
                    val targets = extractImageRelTargets(relsBytes)
                    targets.take(4).forEachIndexed { idx, target ->
                        val normalized = target.replace(Regex("^(\\.\\./)+"), "ppt/")
                        val mediaBytes = entries[normalized] ?: entries["ppt/media/${target.substringAfterLast('/')}"] ?: return@forEachIndexed
                        val ext = normalized.substringAfterLast('.', "png").lowercase()
                        if (ext !in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")) return@forEachIndexed
                        val fn = "pptx_img_${UUID.randomUUID()}.$ext"
                        val dest = repository.assetFile(notebookId, fn)
                        dest.writeBytes(mediaBytes)
                        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(dest.absolutePath, opts)
                        val bw = opts.outWidth.coerceAtLeast(1).toFloat()
                        val bh = opts.outHeight.coerceAtLeast(1).toFloat()
                        val maxW = if (paragraphs.isNotEmpty()) slideW * 0.42f else slideW * 0.78f
                        val maxH = slideH * 0.65f
                        val sc = minOf(maxW / bw, maxH / bh)
                        val w = bw * sc
                        val h = bh * sc
                        images.add(
                            com.usefulnote.app.model.PastedImage(
                                fileName = fn,
                                x = if (paragraphs.isNotEmpty()) slideW - w - 28f else (slideW - w) * 0.5f,
                                y = 70f + idx * 24f,
                                width = w,
                                height = h,
                                zIndex = idx
                            )
                        )
                    }
                }

                val textBoxes = mutableListOf<com.usefulnote.app.model.TextBoxItem>()
                var curY = 36f
                val textMaxW = if (images.isNotEmpty()) slideW * 0.50f else slideW - 72f
                paragraphs.forEachIndexed { idx, para ->
                    if (curY > slideH - 36f) return@forEachIndexed
                    val isHeading = idx == 0
                    val fontSize = if (isHeading) 22f else 14f
                    val wrapped = wrapSimpleText(para, textMaxW, fontSize)
                    textBoxes.add(
                        com.usefulnote.app.model.TextBoxItem(
                            text = wrapped,
                            x = 36f,
                            y = curY,
                            width = textMaxW,
                            fontSizePt = fontSize,
                            colorArgb = if (isHeading) 0xFF0F172A.toInt() else 0xFF334155.toInt(),
                            zIndex = 10 + idx
                        )
                    )
                    val lines = wrapped.count { it == '\n' } + 1
                    curY += lines * (fontSize * 1.45f) + if (isHeading) 16f else 8f
                }

                pages.add(
                    PageData(
                        widthPt = slideW,
                        heightPt = slideH,
                        template = PaperTemplate.BLANK,
                        backgroundColor = PaperBackgroundColor.WHITE,
                        images = images,
                        textBoxes = textBoxes,
                        recognizedText = paragraphs.joinToString("\n")
                    )
                )
            }

            if (pages.isEmpty()) {
                pages.add(PageData(widthPt = slideW, heightPt = slideH, template = PaperTemplate.BLANK))
            }
            val title = displayName.substringBeforeLast('.').ifBlank { "スライドノート" }
            val nb = Notebook(
                id = notebookId,
                title = title,
                defaultOrientation = com.usefulnote.app.model.PaperOrientation.LANDSCAPE,
                defaultTemplate = PaperTemplate.BLANK,
                defaultBackgroundColor = PaperBackgroundColor.WHITE,
                pages = pages
            )
            repository.saveNotebook(nb)
            nb
        }.getOrNull()
    }

    private suspend fun importDocxAsNotebook(uri: Uri, displayName: String): Notebook? = withContext(Dispatchers.IO) {
        runCatching {
            val notebookId = UUID.randomUUID().toString()
            val entries = readZipEntries(uri)
            val docBytes = entries["word/document.xml"] ?: return@withContext null
            val paragraphs = extractXmlParagraphs(docBytes, pTag = "p", tTag = "t")

            val pageW = 595f
            val pageH = 842f
            val marginX = 48f
            val marginTop = 52f
            val marginBottom = 52f
            val contentW = pageW - marginX * 2f

            val pages = mutableListOf<PageData>()
            val curBoxes = mutableListOf<com.usefulnote.app.model.TextBoxItem>()
            val curText = mutableListOf<String>()
            var curY = marginTop

            fun flush() {
                pages.add(
                    PageData(
                        widthPt = pageW,
                        heightPt = pageH,
                        template = PaperTemplate.BLANK,
                        backgroundColor = PaperBackgroundColor.WHITE,
                        textBoxes = curBoxes.toList(),
                        recognizedText = curText.joinToString("\n")
                    )
                )
                curBoxes.clear()
                curText.clear()
                curY = marginTop
            }

            paragraphs.forEachIndexed { idx, para ->
                val isHeading = idx == 0 && para.length < 60
                val fontSize = if (isHeading) 18f else 13f
                val wrapped = wrapSimpleText(para, contentW, fontSize)
                val blockH = (wrapped.count { it == '\n' } + 1) * (fontSize * 1.48f) + if (isHeading) 14f else 8f
                if (curY + blockH > pageH - marginBottom && curBoxes.isNotEmpty()) {
                    flush()
                }
                curBoxes.add(
                    com.usefulnote.app.model.TextBoxItem(
                        text = wrapped,
                        x = marginX,
                        y = curY,
                        width = contentW,
                        fontSizePt = fontSize,
                        colorArgb = if (isHeading) 0xFF0F172A.toInt() else 0xFF1E293B.toInt(),
                        zIndex = 10 + idx
                    )
                )
                curText.add(para)
                curY += blockH
            }
            if (curBoxes.isNotEmpty() || pages.isEmpty()) flush()

            // Append embedded images from word/media/*
            val mediaKeys = entries.keys.filter {
                Regex("^word/media/.+\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).matches(it)
            }.take(12)
            if (mediaKeys.isNotEmpty()) {
                var imgY = marginTop
                val batch = mutableListOf<com.usefulnote.app.model.PastedImage>()
                for (mk in mediaKeys) {
                    val bytes = entries[mk] ?: continue
                    val ext = mk.substringAfterLast('.', "png").lowercase()
                    val fn = "docx_img_${UUID.randomUUID()}.$ext"
                    val dest = repository.assetFile(notebookId, fn)
                    dest.writeBytes(bytes)
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(dest.absolutePath, opts)
                    val bw = opts.outWidth.coerceAtLeast(1).toFloat()
                    val bh = opts.outHeight.coerceAtLeast(1).toFloat()
                    val sc = minOf(contentW / bw, 300f / bh)
                    val w = bw * sc
                    val h = bh * sc
                    if (imgY + h > pageH - marginBottom && batch.isNotEmpty()) {
                        pages.add(PageData(widthPt = pageW, heightPt = pageH, template = PaperTemplate.BLANK, images = batch.toList()))
                        batch.clear()
                        imgY = marginTop
                    }
                    batch.add(com.usefulnote.app.model.PastedImage(fileName = fn, x = (pageW - w) * 0.5f, y = imgY, width = w, height = h, zIndex = batch.size))
                    imgY += h + 20f
                }
                if (batch.isNotEmpty()) {
                    pages.add(PageData(widthPt = pageW, heightPt = pageH, template = PaperTemplate.BLANK, images = batch.toList()))
                }
            }

            val title = displayName.substringBeforeLast('.').ifBlank { "ドキュメント" }
            val nb = Notebook(
                id = notebookId,
                title = title,
                defaultTemplate = PaperTemplate.BLANK,
                defaultBackgroundColor = PaperBackgroundColor.WHITE,
                pages = pages
            )
            repository.saveNotebook(nb)
            nb
        }.getOrNull()
    }

    private fun readZipEntries(uri: Uri): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        context.contentResolver.openInputStream(uri)?.use { raw ->
            java.util.zip.ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        map[entry.name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return map
    }

    private fun extractXmlParagraphs(xmlBytes: ByteArray, pTag: String, tTag: String): List<String> {
        val result = mutableListOf<String>()
        val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(xmlBytes.inputStream(), "UTF-8")
        var inParagraph = false
        var inText = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (event) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    if (parser.name == pTag) {
                        inParagraph = true
                        sb.clear()
                    } else if (inParagraph && parser.name == tTag) {
                        inText = true
                    }
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> {
                    if (inParagraph && inText) sb.append(parser.text)
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (parser.name == tTag) {
                        inText = false
                    } else if (parser.name == pTag && inParagraph) {
                        inParagraph = false
                        val line = sb.toString().trim()
                        if (line.isNotEmpty()) result.add(line)
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun extractImageRelTargets(relsBytes: ByteArray): List<String> {
        val targets = mutableListOf<String>()
        val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(relsBytes.inputStream(), "UTF-8")
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "Relationship") {
                val type = parser.getAttributeValue(null, "Type").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (type.contains("/image") || Regex("\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(target)) {
                    targets.add(target)
                }
            }
            event = parser.next()
        }
        return targets
    }

    private fun wrapSimpleText(text: String, maxWidthPt: Float, fontSizePt: Float): String {
        val maxChars = (maxWidthPt / (fontSizePt * 0.85f)).toInt().coerceAtLeast(10)
        val out = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            var cur = StringBuilder()
            for (ch in rawLine) {
                cur.append(ch)
                if (cur.length >= maxChars) {
                    out.add(cur.toString())
                    cur = StringBuilder()
                }
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
        }
        return out.joinToString("\n")
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
