package com.usefulnote.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PastedImage
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.StrokePoint
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class LassoSelection(
    val strokeIds: Set<String> = emptySet(),
    val imageIds: Set<String> = emptySet(),
    val textBoxIds: Set<String> = emptySet(),
    val bounds: RectBounds? = null,
    val regionBounds: RectBounds? = null
) {
    val hasElements: Boolean get() = strokeIds.isNotEmpty() || imageIds.isNotEmpty() || textBoxIds.isNotEmpty()
    val isEmpty: Boolean get() = !hasElements && regionBounds == null
    val screenshotBounds: RectBounds?
        get() = when {
            regionBounds != null && bounds != null -> regionBounds.union(bounds)
            regionBounds != null -> regionBounds
            else -> bounds
        }
}

/**
 * Handles lasso polygon/rectangle hit-testing (including PDF/background-only regions and text boxes),
 * eraser hit-testing (whole stroke & partial split), and ultra-HD cropped screenshot capture.
 */
object LassoEngine {

    /**
     * Standard even-odd ray-casting point-in-polygon test.
     */
    fun isPointInPolygon(x: Float, y: Float, polygon: List<Pair<Float, Float>>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].first
            val yi = polygon[i].second
            val xj = polygon[j].first
            val yj = polygon[j].second
            val intersect = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun selectInPolygon(
        page: PageData,
        polygon: List<Pair<Float, Float>>
    ): LassoSelection {
        if (polygon.size < 3) return LassoSelection()

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for ((px, py) in polygon) {
            if (px < minX) minX = px
            if (py < minY) minY = py
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
        }
        val polyBounds = RectBounds(
            left = minX.coerceIn(0f, page.widthPt),
            top = minY.coerceIn(0f, page.heightPt),
            right = maxX.coerceIn(0f, page.widthPt),
            bottom = maxY.coerceIn(0f, page.heightPt)
        )
        val hasValidRegion = polyBounds.width >= 10f && polyBounds.height >= 10f

        val selectedStrokes = mutableSetOf<String>()
        val selectedImages = mutableSetOf<String>()
        val selectedTexts = mutableSetOf<String>()
        var combinedBounds: RectBounds? = null

        for (stroke in page.strokes) {
            if (stroke.points.isEmpty()) continue
            var insideCount = 0
            for (pt in stroke.points) {
                if (isPointInPolygon(pt.x, pt.y, polygon)) insideCount++
            }
            val ratio = insideCount.toFloat() / stroke.points.size.toFloat()
            val b = stroke.bounds()
            val centerInside = b != null && isPointInPolygon(b.centerX, b.centerY, polygon)
            if (ratio >= 0.35f || centerInside) {
                selectedStrokes.add(stroke.id)
                if (b != null) {
                    combinedBounds = combinedBounds?.union(b) ?: b
                }
            }
        }

        for (img in page.images) {
            val b = img.bounds()
            val testPoints = listOf(
                b.centerX to b.centerY,
                b.left to b.top,
                b.right to b.top,
                b.left to b.bottom,
                b.right to b.bottom
            )
            val hits = testPoints.count { (tx, ty) -> isPointInPolygon(tx, ty, polygon) }
            if (hits >= 1) {
                selectedImages.add(img.id)
                combinedBounds = combinedBounds?.union(b) ?: b
            }
        }

        for (tb in page.textBoxes) {
            val b = tb.bounds()
            val testPoints = listOf(b.centerX to b.centerY, b.left to b.top, b.right to b.bottom)
            if (testPoints.any { (tx, ty) -> isPointInPolygon(tx, ty, polygon) }) {
                selectedTexts.add(tb.id)
                combinedBounds = combinedBounds?.union(b) ?: b
            }
        }

        expandSelectionWithGroups(page, selectedStrokes, selectedImages, selectedTexts)
        val expandedBounds = computeSelectionBounds(page, selectedStrokes, selectedImages, selectedTexts)
        val finalBounds = expandedBounds ?: if (hasValidRegion) polyBounds else null
        return LassoSelection(
            strokeIds = selectedStrokes,
            imageIds = selectedImages,
            textBoxIds = selectedTexts,
            bounds = finalBounds,
            regionBounds = if (hasValidRegion) polyBounds else null
        )
    }

    fun selectInRect(
        page: PageData,
        rect: RectBounds
    ): LassoSelection {
        val clamped = RectBounds(
            left = rect.left.coerceIn(0f, page.widthPt),
            top = rect.top.coerceIn(0f, page.heightPt),
            right = rect.right.coerceIn(0f, page.widthPt),
            bottom = rect.bottom.coerceIn(0f, page.heightPt)
        )
        if (clamped.width < 6f || clamped.height < 6f) return LassoSelection()

        val selectedStrokes = mutableSetOf<String>()
        val selectedImages = mutableSetOf<String>()
        val selectedTexts = mutableSetOf<String>()

        for (stroke in page.strokes) {
            if (stroke.points.isEmpty()) continue
            var insideCount = 0
            for (pt in stroke.points) {
                if (clamped.contains(pt.x, pt.y)) insideCount++
            }
            val ratio = insideCount.toFloat() / stroke.points.size.toFloat()
            val b = stroke.bounds()
            val centerInside = b != null && clamped.contains(b.centerX, b.centerY)
            if (ratio >= 0.30f || centerInside) {
                selectedStrokes.add(stroke.id)
            }
        }

        for (img in page.images) {
            val b = img.bounds()
            val intersects = b.left <= clamped.right && b.right >= clamped.left &&
                b.top <= clamped.bottom && b.bottom >= clamped.top
            if (intersects) {
                selectedImages.add(img.id)
            }
        }

        for (tb in page.textBoxes) {
            val b = tb.bounds()
            val intersects = b.left <= clamped.right && b.right >= clamped.left &&
                b.top <= clamped.bottom && b.bottom >= clamped.top
            if (intersects) {
                selectedTexts.add(tb.id)
            }
        }

        expandSelectionWithGroups(page, selectedStrokes, selectedImages, selectedTexts)
        val expandedBounds = computeSelectionBounds(page, selectedStrokes, selectedImages, selectedTexts)

        return LassoSelection(
            strokeIds = selectedStrokes,
            imageIds = selectedImages,
            textBoxIds = selectedTexts,
            bounds = expandedBounds ?: clamped,
            regionBounds = clamped
        )
    }

    private fun expandSelectionWithGroups(
        page: PageData,
        selectedStrokes: MutableSet<String>,
        selectedImages: MutableSet<String>,
        selectedTexts: MutableSet<String>
    ) {
        val groupIds = mutableSetOf<String>()
        page.strokes.forEach { if (it.id in selectedStrokes && it.groupId != null) groupIds.add(it.groupId) }
        page.images.forEach { if (it.id in selectedImages && it.groupId != null) groupIds.add(it.groupId) }
        page.textBoxes.forEach { if (it.id in selectedTexts && it.groupId != null) groupIds.add(it.groupId) }
        if (groupIds.isEmpty()) return

        page.strokes.forEach { if (it.groupId != null && it.groupId in groupIds) selectedStrokes.add(it.id) }
        page.images.forEach { if (it.groupId != null && it.groupId in groupIds) selectedImages.add(it.id) }
        page.textBoxes.forEach { if (it.groupId != null && it.groupId in groupIds) selectedTexts.add(it.id) }
    }

    fun computeSelectionBounds(
        page: PageData,
        strokeIds: Set<String>,
        imageIds: Set<String>,
        textBoxIds: Set<String> = emptySet()
    ): RectBounds? {
        var combined: RectBounds? = null
        for (s in page.strokes) {
            if (s.id in strokeIds) {
                val b = s.bounds() ?: continue
                combined = combined?.union(b) ?: b
            }
        }
        for (img in page.images) {
            if (img.id in imageIds) {
                val b = img.bounds()
                combined = combined?.union(b) ?: b
            }
        }
        for (tb in page.textBoxes) {
            if (tb.id in textBoxIds) {
                val b = tb.bounds()
                combined = combined?.union(b) ?: b
            }
        }
        return combined?.expanded(6f)
    }

    fun doesEraserHitStroke(
        stroke: Stroke,
        eraserX: Float,
        eraserY: Float,
        eraserRadiusPt: Float
    ): Boolean {
        val b = stroke.bounds() ?: return false
        if (!b.expanded(eraserRadiusPt).contains(eraserX, eraserY)) return false

        val pts = stroke.points
        if (pts.size == 1) {
            return hypot(pts[0].x - eraserX, pts[0].y - eraserY) <= eraserRadiusPt + stroke.baseWidth * 0.5f
        }
        val threshold = eraserRadiusPt + stroke.baseWidth * 0.5f
        for (i in 0 until pts.size - 1) {
            if (distancePointToSegment(eraserX, eraserY, pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y) <= threshold) {
                return true
            }
        }
        return false
    }

    /**
     * Splits a stroke around the eraser circle:
     * - exactInsideOnly = true: computes exact geometric circle-segment intersections so ONLY
     *   the portion strictly inside eraserRadiusPt is removed.
     * - exactInsideOnly = false: expands slightly beyond the circle (+ half stroke width) and
     *   softly tapers/rounds the newly cut endpoints.
     */
    fun eraseStrokePartially(
        stroke: Stroke,
        eraserX: Float,
        eraserY: Float,
        eraserRadiusPt: Float,
        exactInsideOnly: Boolean = true
    ): List<Stroke> {
        val pts = stroke.points
        if (pts.size < 2) return emptyList()

        val effectiveR = if (exactInsideOnly) {
            eraserRadiusPt.coerceAtLeast(0.5f)
        } else {
            (eraserRadiusPt + stroke.baseWidth * 0.55f + 1.2f).coerceAtLeast(1.0f)
        }

        val segments = mutableListOf<MutableList<StrokePoint>>()
        var current = mutableListOf<StrokePoint>()

        fun isInside(p: StrokePoint): Boolean = hypot(p.x - eraserX, p.y - eraserY) < effectiveR

        if (!isInside(pts[0])) {
            current.add(pts[0])
        }

        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val aIn = isInside(a)
            val bIn = isInside(b)

            when {
                !aIn && !bIn -> {
                    // Check if segment passes through the circle even though both endpoints are outside
                    val hits = segmentCircleIntersections(a, b, eraserX, eraserY, effectiveR)
                    if (hits.size == 2) {
                        current.add(hits[0])
                        if (current.size >= 2) segments.add(current)
                        current = mutableListOf(hits[1], b)
                    } else {
                        current.add(b)
                    }
                }
                !aIn && bIn -> {
                    val hits = segmentCircleIntersections(a, b, eraserX, eraserY, effectiveR)
                    if (hits.isNotEmpty()) {
                        current.add(hits.first())
                    }
                    if (current.size >= 2) segments.add(current)
                    current = mutableListOf()
                }
                aIn && !bIn -> {
                    val hits = segmentCircleIntersections(a, b, eraserX, eraserY, effectiveR)
                    current = mutableListOf()
                    if (hits.isNotEmpty()) {
                        current.add(hits.last())
                    }
                    current.add(b)
                }
                else -> {
                    // Both inside: skip
                }
            }
        }
        if (current.size >= 2) {
            segments.add(current)
        }

        return segments.mapIndexed { idx, segPts ->
            val finalPts = if (!exactInsideOnly && segPts.size >= 3) {
                // Softly round/taper cut endpoints for PARTIAL_ROUNDED mode
                segPts.mapIndexed { pi, pt ->
                    val wScale = when {
                        pi == 0 || pi == segPts.lastIndex -> 0.55f
                        pi == 1 || pi == segPts.lastIndex - 1 -> 0.82f
                        else -> 1.0f
                    }
                    pt.copy(width = (pt.width * wScale).coerceAtLeast(0.4f))
                }
            } else {
                segPts
            }
            stroke.copy(
                id = if (idx == 0) stroke.id else "${stroke.id}_p$idx",
                points = finalPts
            )
        }
    }

    /**
     * Returns sorted intersection points (0, 1, or 2) of line segment a->b with circle (cx, cy, r).
     */
    private fun segmentCircleIntersections(
        a: StrokePoint,
        b: StrokePoint,
        cx: Float,
        cy: Float,
        r: Float
    ): List<StrokePoint> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val fx = a.x - cx
        val fy = a.y - cy
        val qa = dx * dx + dy * dy
        if (qa < 1e-6f) return emptyList()
        val qb = 2f * (fx * dx + fy * dy)
        val qc = fx * fx + fy * fy - r * r
        val disc = qb * qb - 4f * qa * qc
        if (disc < 0f) return emptyList()
        val sqrtDisc = kotlin.math.sqrt(disc)
        val t1 = (-qb - sqrtDisc) / (2f * qa)
        val t2 = (-qb + sqrtDisc) / (2f * qa)
        val result = mutableListOf<StrokePoint>()
        for (t in listOf(t1, t2)) {
            if (t in 0.001f..0.999f) {
                result.add(
                    StrokePoint(
                        x = a.x + dx * t,
                        y = a.y + dy * t,
                        pressure = a.pressure + (b.pressure - a.pressure) * t,
                        timestamp = a.timestamp + ((b.timestamp - a.timestamp) * t).toLong(),
                        tilt = a.tilt,
                        width = a.width + (b.width - a.width) * t
                    )
                )
            }
        }
        return result
    }

    /**
     * Captures an ultra-high-resolution cropped screenshot of the lasso-selected area.
     * Supports capturing original PDF content, paper templates, pasted images, and handwriting
     * at adaptive 4x..8x DPI (up to 4096px).
     */
    fun captureSelectionBitmap(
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

        // When including background/PDF, capture everything visible in the cropped region
        // (PDF content + all strokes + all images). When transparent, capture only selected items.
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

    private fun distancePointToSegment(
        px: Float,
        py: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = x1 + t * dx
        val projY = y1 + t * dy
        return hypot(px - projX, py - projY)
    }
}
