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
            val pdfFileName = "source.pdf"
            val destPdf = repository.pdfFile(notebookId, pdfFileName)
            val entries = readZipEntries(uri)
            val slideKeys = entries.keys
                .filter { Regex("^ppt/slides/slide\\d+\\.xml$", RegexOption.IGNORE_CASE).matches(it) }
                .sortedBy { Regex("slide(\\d+)\\.xml", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }

            val slideW = 792
            val slideH = 446
            val pdfDoc = android.graphics.pdf.PdfDocument()
            val pages = mutableListOf<PageData>()

            val titlePaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 23f
                isFakeBoldText = true
            }
            val bodyPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#334155")
                textSize = 14f
            }
            val footerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 10f
            }
            val barPaint = android.graphics.Paint().apply { color = Color.parseColor("#2563EB") }
            val dividerPaint = android.graphics.Paint().apply {
                color = Color.parseColor("#E2E8F0")
                strokeWidth = 1f
            }

            try {
                for ((sIdx, slideKey) in slideKeys.withIndex()) {
                    val xmlBytes = entries[slideKey] ?: continue
                    val paragraphs = extractXmlParagraphs(xmlBytes, pTag = "p", tTag = "t")

                    val slideFile = slideKey.substringAfterLast('/')
                    val relsBytes = entries["ppt/slides/_rels/$slideFile.rels"]
                    val bitmaps = mutableListOf<Bitmap>()
                    if (relsBytes != null) {
                        for (target in extractImageRelTargets(relsBytes).take(4)) {
                            val normalized = target.replace(Regex("^(\\.\\./)+"), "ppt/")
                            val mediaBytes = entries[normalized] ?: entries["ppt/media/${target.substringAfterLast('/')}"] ?: continue
                            val bmp = android.graphics.BitmapFactory.decodeByteArray(mediaBytes, 0, mediaBytes.size)
                            if (bmp != null) bitmaps.add(bmp)
                        }
                    }

                    val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(slideW, slideH, sIdx + 1).create()
                    val pdfPage = pdfDoc.startPage(pageInfo)
                    val canvas = pdfPage.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.drawRect(0f, 0f, slideW.toFloat(), 6f, barPaint)

                    if (bitmaps.isNotEmpty()) {
                        val maxW = if (paragraphs.isNotEmpty()) slideW * 0.42f else slideW * 0.80f
                        val maxH = slideH * 0.68f
                        bitmaps.forEachIndexed { idx, bmp ->
                            val sc = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
                            val w = bmp.width * sc
                            val h = bmp.height * sc
                            val x = if (paragraphs.isNotEmpty()) slideW - w - 32f else (slideW - w) * 0.5f
                            val y = 70f + idx * 24f
                            canvas.drawBitmap(bmp, null, android.graphics.RectF(x, y, x + w, y + h), null)
                            bmp.recycle()
                        }
                    }

                    var curY = 40f
                    val textMaxW = (if (bitmaps.isNotEmpty()) slideW * 0.50f else slideW - 80f).toInt().coerceAtLeast(120)
                    paragraphs.forEachIndexed { idx, para ->
                        if (curY > slideH - 36f) return@forEachIndexed
                        val isHeading = idx == 0
                        val tp = if (isHeading) titlePaint else bodyPaint
                        val display = if (isHeading) para else "• $para"
                        val layout = android.text.StaticLayout.Builder
                            .obtain(display, 0, display.length, tp, textMaxW)
                            .setLineSpacing(4f, 1.15f)
                            .build()
                        if (curY + layout.height <= slideH - 28f || idx == 0) {
                            canvas.save()
                            canvas.translate(40f, curY)
                            layout.draw(canvas)
                            canvas.restore()
                            curY += layout.height
                            if (isHeading) {
                                canvas.drawLine(40f, curY + 6f, 40f + textMaxW, curY + 6f, dividerPaint)
                                curY += 18f
                            } else {
                                curY += 8f
                            }
                        }
                    }

                    canvas.drawText("${sIdx + 1} / ${slideKeys.size}", slideW - 56f, slideH - 16f, footerPaint)
                    pdfDoc.finishPage(pdfPage)

                    pages.add(
                        PageData(
                            widthPt = slideW.toFloat(),
                            heightPt = slideH.toFloat(),
                            template = PaperTemplate.BLANK,
                            backgroundColor = PaperBackgroundColor.WHITE,
                            pdfFileName = pdfFileName,
                            pdfPageIndex = sIdx,
                            recognizedText = paragraphs.joinToString("\n")
                        )
                    )
                }

                if (pages.isEmpty()) {
                    val pi = android.graphics.pdf.PdfDocument.PageInfo.Builder(slideW, slideH, 1).create()
                    val pg = pdfDoc.startPage(pi)
                    pg.canvas.drawColor(Color.WHITE)
                    pdfDoc.finishPage(pg)
                    pages.add(
                        PageData(
                            widthPt = slideW.toFloat(),
                            heightPt = slideH.toFloat(),
                            template = PaperTemplate.BLANK,
                            pdfFileName = pdfFileName,
                            pdfPageIndex = 0
                        )
                    )
                }
                FileOutputStream(destPdf).use { out -> pdfDoc.writeTo(out) }
            } finally {
                pdfDoc.close()
            }

            val title = displayName.substringBeforeLast('.').ifBlank { "スライドノート" }
            val nb = Notebook(
                id = notebookId,
                title = title,
                isPdfNotebook = true,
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
            val pdfFileName = "source.pdf"
            val destPdf = repository.pdfFile(notebookId, pdfFileName)
            val entries = readZipEntries(uri)
            val docBytes = entries["word/document.xml"] ?: return@withContext null
            val paragraphs = extractXmlParagraphs(docBytes, pTag = "p", tTag = "t")

            val pageW = 595
            val pageH = 842
            val marginX = 50f
            val marginTop = 54f
            val marginBottom = 54f
            val contentW = (pageW - marginX * 2f).toInt()

            val headingPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 17f
                isFakeBoldText = true
            }
            val bodyPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 11.5f
            }
            val footerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 9.5f
            }

            val pdfDoc = android.graphics.pdf.PdfDocument()
            val pages = mutableListOf<PageData>()
            var pageIdx = 0
            var curPdfPage = pdfDoc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            curPdfPage.canvas.drawColor(Color.WHITE)
            var curY = marginTop
            val curText = mutableListOf<String>()

            fun finishCurrentAndStartNext(startNext: Boolean) {
                curPdfPage.canvas.drawText("${pageIdx + 1}", pageW * 0.5f - 4f, pageH - 24f, footerPaint)
                pdfDoc.finishPage(curPdfPage)
                pages.add(
                    PageData(
                        widthPt = pageW.toFloat(),
                        heightPt = pageH.toFloat(),
                        template = PaperTemplate.BLANK,
                        backgroundColor = PaperBackgroundColor.WHITE,
                        pdfFileName = pdfFileName,
                        pdfPageIndex = pageIdx,
                        recognizedText = curText.joinToString("\n")
                    )
                )
                curText.clear()
                pageIdx++
                if (startNext) {
                    curPdfPage = pdfDoc.startPage(
                        android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create()
                    )
                    curPdfPage.canvas.drawColor(Color.WHITE)
                    curY = marginTop
                }
            }

            try {
                paragraphs.forEachIndexed { idx, para ->
                    val isHeading = idx == 0 && para.length < 60
                    val tp = if (isHeading) headingPaint else bodyPaint
                    val layout = android.text.StaticLayout.Builder
                        .obtain(para, 0, para.length, tp, contentW)
                        .setLineSpacing(3.5f, 1.25f)
                        .build()
                    val blockH = layout.height.toFloat() + if (isHeading) 14f else 8f
                    if (curY + layout.height > pageH - marginBottom && curY > marginTop + 5f) {
                        finishCurrentAndStartNext(true)
                    }
                    curPdfPage.canvas.save()
                    curPdfPage.canvas.translate(marginX, curY)
                    layout.draw(curPdfPage.canvas)
                    curPdfPage.canvas.restore()
                    curText.add(para)
                    curY += blockH
                }

                // Draw embedded images cleanly into the PDF pages
                val mediaKeys = entries.keys.filter {
                    Regex("^word/media/.+\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).matches(it)
                }.take(12)
                for (mk in mediaKeys) {
                    val bytes = entries[mk] ?: continue
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                    val sc = minOf(contentW.toFloat() / bmp.width.coerceAtLeast(1), 320f / bmp.height.coerceAtLeast(1))
                    val w = bmp.width * sc
                    val h = bmp.height * sc
                    if (curY + h > pageH - marginBottom && curY > marginTop + 5f) {
                        finishCurrentAndStartNext(true)
                    }
                    val left = (pageW - w) * 0.5f
                    curPdfPage.canvas.drawBitmap(bmp, null, android.graphics.RectF(left, curY, left + w, curY + h), null)
                    bmp.recycle()
                    curY += h + 18f
                }

                finishCurrentAndStartNext(false)
                FileOutputStream(destPdf).use { out -> pdfDoc.writeTo(out) }
            } finally {
                pdfDoc.close()
            }

            val title = displayName.substringBeforeLast('.').ifBlank { "ドキュメント" }
            val nb = Notebook(
                id = notebookId,
                title = title,
                isPdfNotebook = true,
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
