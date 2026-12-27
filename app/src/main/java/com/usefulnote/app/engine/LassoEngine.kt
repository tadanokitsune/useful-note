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
    val bounds: RectBounds? = null
) {
    val isEmpty: Boolean get() = strokeIds.isEmpty() && imageIds.isEmpty()
}

/**
 * Handles lasso polygon hit-testing, eraser hit-testing (whole stroke & partial split),
 * and high-resolution cropped screenshot capture of the selected area.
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

        val selectedStrokes = mutableSetOf<String>()
        val selectedImages = mutableSetOf<String>()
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

        return LassoSelection(
            strokeIds = selectedStrokes,
            imageIds = selectedImages,
            bounds = combinedBounds?.expanded(6f)
        )
    }

    fun selectInRect(
        page: PageData,
        rect: RectBounds
    ): LassoSelection {
        if (rect.width < 2f && rect.height < 2f) return LassoSelection()

        val selectedStrokes = mutableSetOf<String>()
        val selectedImages = mutableSetOf<String>()
        var combinedBounds: RectBounds? = null

        for (stroke in page.strokes) {
            if (stroke.points.isEmpty()) continue
            var insideCount = 0
            for (pt in stroke.points) {
                if (rect.contains(pt.x, pt.y)) insideCount++
            }
            val ratio = insideCount.toFloat() / stroke.points.size.toFloat()
            val b = stroke.bounds()
            val centerInside = b != null && rect.contains(b.centerX, b.centerY)
            if (ratio >= 0.30f || centerInside) {
                selectedStrokes.add(stroke.id)
                if (b != null) {
                    combinedBounds = combinedBounds?.union(b) ?: b
                }
            }
        }

        for (img in page.images) {
            val b = img.bounds()
            val intersects = b.left <= rect.right && b.right >= rect.left &&
                b.top <= rect.bottom && b.bottom >= rect.top
            if (intersects) {
                selectedImages.add(img.id)
                combinedBounds = combinedBounds?.union(b) ?: b
            }
        }

        return LassoSelection(
            strokeIds = selectedStrokes,
            imageIds = selectedImages,
            bounds = combinedBounds?.expanded(6f)
        )
    }

    fun computeSelectionBounds(
        page: PageData,
        strokeIds: Set<String>,
        imageIds: Set<String>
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
     * Splits a stroke into remaining sub-strokes by removing points within eraserRadiusPt.
     */
    fun eraseStrokePartially(
        stroke: Stroke,
        eraserX: Float,
        eraserY: Float,
        eraserRadiusPt: Float
    ): List<Stroke> {
        val threshold = eraserRadiusPt + stroke.baseWidth * 0.35f
        val segments = mutableListOf<MutableList<StrokePoint>>()
        var current = mutableListOf<StrokePoint>()

        for (pt in stroke.points) {
            if (hypot(pt.x - eraserX, pt.y - eraserY) > threshold) {
                current.add(pt)
            } else {
                if (current.size >= 2) {
                    segments.add(current)
                }
                current = mutableListOf()
            }
        }
        if (current.size >= 2) {
            segments.add(current)
        }
        return segments.mapIndexed { idx, pts ->
            stroke.copy(
                id = if (idx == 0) stroke.id else "${stroke.id}_p$idx",
                points = pts
            )
        }
    }

    /**
     * Captures a high-resolution cropped screenshot of the lasso-selected area.
     */
    fun captureSelectionBitmap(
        page: PageData,
        selection: LassoSelection,
        pdfBackground: Bitmap?,
        imageProvider: (String) -> Bitmap?,
        includePaperBackground: Boolean = true,
        scaleFactor: Float = 3.0f
    ): Bitmap? {
        val bounds = selection.bounds ?: return null
        val cropLeft = max(0f, bounds.left - 8f)
        val cropTop = max(0f, bounds.top - 8f)
        val cropRight = min(page.widthPt, bounds.right + 8f)
        val cropBottom = min(page.heightPt, bounds.bottom + 8f)
        val cropW = (cropRight - cropLeft).coerceAtLeast(16f)
        val cropH = (cropBottom - cropTop).coerceAtLeast(16f)

        val bmpW = ceil(cropW * scaleFactor).toInt().coerceIn(32, 4096)
        val bmpH = ceil(cropH * scaleFactor).toInt().coerceIn(32, 4096)
        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (!includePaperBackground) {
            canvas.drawColor(Color.TRANSPARENT)
        }

        canvas.save()
        canvas.scale(scaleFactor, scaleFactor)
        canvas.translate(-cropLeft, -cropTop)

        val filteredPage = page.copy(
            strokes = page.strokes.filter { it.id in selection.strokeIds },
            images = page.images.filter { it.id in selection.imageIds }
        )

        StrokeRenderer.renderPage(
            canvas = canvas,
            page = filteredPage,
            pdfBackground = if (includePaperBackground) pdfBackground else null,
            imageProvider = imageProvider,
            includePaperBackground = includePaperBackground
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
