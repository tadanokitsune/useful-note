package com.usefulnote.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.RectBounds
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Android Bitmap screenshot renderer for LassoEngine (separated so LassoEngine itself is 100% KMP).
 */
fun LassoEngine.captureSelectionBitmap(
    page: PageData,
    selection: LassoSelection,
    pdfBackground: Bitmap?,
    imageProvider: (String) -> Bitmap?,
    includePaperBackground: Boolean = true,
    scaleFactor: Float? = null,
    pdfCropRenderer: ((RectBounds, Int, Int) -> Bitmap?)? = null
): Bitmap? {
    val bounds = selection.screenshotBounds ?: return null
    val pad = if (selection.regionBounds != null) 2f else 8f
    val cropLeft = max(0f, bounds.left - pad)
    val cropTop = max(0f, bounds.top - pad)
    val cropRight = min(page.widthPt, bounds.right + pad)
    val cropBottom = min(page.heightPt, bounds.bottom + pad)
    val cropW = (cropRight - cropLeft).coerceAtLeast(16f)
    val cropH = (cropBottom - cropTop).coerceAtLeast(16f)

    // Adaptive ultra-HD scale: targets ~2600px on the longer side (4x..8x, i.e. 288..576 DPI)
    val chosenScale = scaleFactor ?: (2600f / max(cropW, cropH)).coerceIn(4.0f, 8.0f)
    val rawW = ceil(cropW * chosenScale).toInt()
    val rawH = ceil(cropH * chosenScale).toInt()
    val maxDim = 4096f
    val fitFactor = min(1f, maxDim / max(rawW, rawH).coerceAtLeast(1).toFloat())
    val finalScale = chosenScale * fitFactor
    val bmpW = ceil(cropW * finalScale).toInt().coerceIn(32, 4096)
    val bmpH = ceil(cropH * finalScale).toInt().coerceIn(32, 4096)

    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    if (!includePaperBackground) {
        canvas.drawColor(Color.TRANSPARENT)
    }

    val cropRect = RectBounds(cropLeft, cropTop, cropRight, cropBottom)
    val directPdfCrop = if (includePaperBackground && pdfCropRenderer != null) {
        pdfCropRenderer(cropRect, bmpW, bmpH)
    } else {
        null
    }

    if (directPdfCrop != null) {
        canvas.drawBitmap(directPdfCrop, 0f, 0f, null)
        directPdfCrop.recycle()
    }

    canvas.save()
    canvas.scale(finalScale, finalScale)
    canvas.translate(-cropLeft, -cropTop)

    val pageToRender = if (includePaperBackground) {
        page
    } else {
        page.copy(
            strokes = page.strokes.filter { it.id in selection.strokeIds },
            images = page.images.filter { it.id in selection.imageIds },
            textBoxes = page.textBoxes.filter { it.id in selection.textBoxIds },
            maskTapes = emptyList()
        )
    }

    StrokeRenderer.renderPage(
        canvas = canvas,
        page = pageToRender,
        pdfBackground = if (includePaperBackground && directPdfCrop == null) pdfBackground else null,
        imageProvider = imageProvider,
        includePaperBackground = includePaperBackground && directPdfCrop == null
    )
    canvas.restore()
    return bitmap
}
