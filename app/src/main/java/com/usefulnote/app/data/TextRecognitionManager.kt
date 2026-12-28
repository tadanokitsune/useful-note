package com.usefulnote.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.usefulnote.app.engine.LassoEngine
import com.usefulnote.app.engine.LassoSelection
import com.usefulnote.app.engine.StrokeRenderer
import com.usefulnote.app.engine.captureSelectionBitmap
import com.usefulnote.app.model.AppLanguage
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * On-device offline multilingual OCR engine powered by ML Kit
 * (Japanese, Chinese Simplified/Traditional, Korean, English & European Latin scripts).
 */
class TextRecognitionManager(
    @Suppress("UNUSED_PARAMETER") private val context: Context
) {
    @Volatile
    var currentLanguage: AppLanguage = AppLanguage.SYSTEM

    private val jpRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }
    private val zhRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val koRecognizer by lazy {
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    }

    private fun activeRecognizer() = when (currentLanguage) {
        AppLanguage.ZH_CN, AppLanguage.ZH_TW -> zhRecognizer
        AppLanguage.KO -> koRecognizer
        else -> jpRecognizer
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        suspendCancellableCoroutine { cont ->
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            activeRecognizer().process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (cont.isActive) {
                        cont.resume(visionText.text.trim())
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resume("")
                    }
                }
        }
    }

    /**
     * Renders a full page (PDF background + images + handwriting + text boxes) and extracts
     * searchable text via on-device OCR.
     */
    suspend fun recognizePage(
        notebookId: String,
        page: PageData,
        pdfImporter: PdfImporter,
        repository: NotebookRepository
    ): String = withContext(Dispatchers.IO) {
        val pdfFile = page.pdfFileName
        val pdfIdx = page.pdfPageIndex
        val hasPdf = pdfFile != null && pdfIdx != null && pdfIdx >= 0
        if (!hasPdf && page.strokes.isEmpty() && page.images.isEmpty()) {
            return@withContext ""
        }

        val pdfBg = if (pdfFile != null && pdfIdx != null && pdfIdx >= 0) {
            pdfImporter.renderPdfPage(
                notebookId = notebookId,
                pdfFileName = pdfFile,
                pageIndex = pdfIdx,
                scale = 2.0f
            )
        } else {
            null
        }

        val maxDim = 2200f
        val baseScale = 2.0f
        val fitScale = min(baseScale, maxDim / max(page.widthPt, page.heightPt).coerceAtLeast(1f))
        val bmpW = ceil(page.widthPt * fitScale).toInt().coerceIn(64, 2200)
        val bmpH = ceil(page.heightPt * fitScale).toInt().coerceIn(64, 2200)

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val loadedImages = mutableMapOf<String, Bitmap>()
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            canvas.scale(fitScale, fitScale)

            // Strip grid/ruled template lines for cleaner handwriting OCR on non-PDF pages
            val pageForOcr = if (hasPdf) page else page.copy(template = PaperTemplate.BLANK)
            StrokeRenderer.renderPage(
                canvas = canvas,
                page = pageForOcr,
                pdfBackground = pdfBg,
                imageProvider = { fileName ->
                    loadedImages.getOrPut(fileName) {
                        val f = repository.assetFile(notebookId, fileName)
                        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else return@renderPage null
                    }
                },
                includePaperBackground = true
            )
            recognizeBitmap(bmp)
        } finally {
            bmp.recycle()
            loadedImages.values.forEach { it.recycle() }
        }
    }

    /**
     * Recognizes text inside a Lasso selection (handwriting strokes and/or PDF content).
     */
    suspend fun recognizeLassoSelection(
        notebookId: String,
        page: PageData,
        selection: LassoSelection,
        pdfImporter: PdfImporter,
        repository: NotebookRepository
    ): String = withContext(Dispatchers.IO) {
        val pdfFile = page.pdfFileName
        val pdfIdx = page.pdfPageIndex
        val hasPdf = pdfFile != null && pdfIdx != null && pdfIdx >= 0
        val pdfBg = if (pdfFile != null && pdfIdx != null && pdfIdx >= 0) {
            pdfImporter.renderPdfPage(
                notebookId = notebookId,
                pdfFileName = pdfFile,
                pageIndex = pdfIdx,
                scale = 2.5f
            )
        } else {
            null
        }

        val loadedImages = mutableMapOf<String, Bitmap>()
        val pageForOcr = if (hasPdf) {
            page
        } else {
            // Remove ruled/grid lines so Japanese handwriting OCR is cleaner
            page.copy(template = PaperTemplate.BLANK)
        }

        val bitmap = LassoEngine.captureSelectionBitmap(
            page = pageForOcr,
            selection = selection,
            pdfBackground = pdfBg,
            imageProvider = { fileName ->
                loadedImages.getOrPut(fileName) {
                    val f = repository.assetFile(notebookId, fileName)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else return@captureSelectionBitmap null
                }
            },
            includePaperBackground = true,
            scaleFactor = 2.5f,
            pdfCropRenderer = if (pdfFile != null && pdfIdx != null && pdfIdx >= 0) {
                { rect, w, h ->
                    pdfImporter.renderPdfCropSync(
                        notebookId = notebookId,
                        pdfFileName = pdfFile,
                        pageIndex = pdfIdx,
                        cropRectPt = rect,
                        outWidthPx = w,
                        outHeightPx = h
                    )
                }
            } else {
                null
            }
        ) ?: return@withContext ""

        try {
            recognizeBitmap(bitmap)
        } finally {
            bitmap.recycle()
            loadedImages.values.forEach { it.recycle() }
        }
    }

    /**
     * Extracts text directly from a specific rectangular region on a PDF page at high DPI,
     * used for pen-mode PDF gesture annotation (highlight, underline, copy, dictionary lookup).
     */
    suspend fun recognizePdfRegion(
        notebookId: String,
        page: PageData,
        regionPt: com.usefulnote.app.model.RectBounds,
        pdfImporter: PdfImporter
    ): String = withContext(Dispatchers.IO) {
        val pdfFile = page.pdfFileName ?: return@withContext ""
        val pdfIdx = page.pdfPageIndex ?: return@withContext ""
        if (pdfIdx < 0) return@withContext ""

        val clamped = com.usefulnote.app.model.RectBounds(
            left = regionPt.left.coerceIn(0f, page.widthPt),
            top = regionPt.top.coerceIn(0f, page.heightPt),
            right = regionPt.right.coerceIn(0f, page.widthPt),
            bottom = regionPt.bottom.coerceIn(0f, page.heightPt)
        )
        if (clamped.width < 8f || clamped.height < 6f) return@withContext ""

        val scale = 3.5f
        val outW = ceil(clamped.width * scale).toInt().coerceIn(48, 2200)
        val outH = ceil(clamped.height * scale).toInt().coerceIn(32, 2200)
        val bmp = pdfImporter.renderPdfCropSync(
            notebookId = notebookId,
            pdfFileName = pdfFile,
            pageIndex = pdfIdx,
            cropRectPt = clamped,
            outWidthPx = outW,
            outHeightPx = outH
        ) ?: return@withContext ""
        try {
            recognizeBitmap(bmp)
        } finally {
            bmp.recycle()
        }
    }

    fun close() {
        runCatching { jpRecognizer.close() }
        runCatching { zhRecognizer.close() }
        runCatching { koRecognizer.close() }
    }
}
