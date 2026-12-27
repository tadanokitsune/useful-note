package com.usefulnote.app.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class PenType(
    val labelJa: String,
    val defaultWidthPt: Float,
    val minWidthPt: Float,
    val maxWidthPt: Float,
    val defaultAlpha: Float,
    val usesPressureAndVelocity: Boolean
) {
    BALLPOINT("ボールペン", 2.0f, 0.5f, 12f, 1.0f, false),
    FOUNTAIN("万年筆", 2.0f, 0.5f, 14f, 1.0f, true),
    BRUSH("筆ペン", 4.5f, 1.0f, 24f, 1.0f, true),
    HIGHLIGHTER("蛍光マーカー", 14.0f, 6f, 36f, 0.36f, false),
    PENCIL("鉛筆", 2.2f, 0.6f, 10f, 0.82f, true)
}

@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val timestamp: Long = 0L,
    val tilt: Float = 0f,
    val width: Float = 2f
)

@Serializable
data class Stroke(
    val id: String = UUID.randomUUID().toString(),
    val penType: PenType,
    val colorArgb: Int,
    val baseWidth: Float,
    val alpha: Float = 1f,
    val points: List<StrokePoint>,
    val isShapeSnapped: Boolean = false,
    val shapeLabel: String? = null
) {
    fun bounds(): RectBounds? {
        if (points.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        val pad = baseWidth * 0.75f + 2f
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return RectBounds(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }

    fun translated(dx: Float, dy: Float): Stroke {
        return copy(points = points.map { it.copy(x = it.x + dx, y = it.y + dy) })
    }

    fun scaled(cx: Float, cy: Float, scale: Float): Stroke {
        return copy(
            baseWidth = (baseWidth * scale).coerceIn(0.4f, 60f),
            points = points.map {
                it.copy(
                    x = cx + (it.x - cx) * scale,
                    y = cy + (it.y - cy) * scale,
                    width = (it.width * scale).coerceIn(0.4f, 60f)
                )
            }
        )
    }
}

@Serializable
data class RectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    fun expanded(margin: Float): RectBounds =
        RectBounds(left - margin, top - margin, right + margin, bottom + margin)

    fun union(other: RectBounds): RectBounds = RectBounds(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom)
    )
}

@Serializable
data class PastedImage(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
) {
    fun bounds(): RectBounds = RectBounds(x, y, x + width, y + height)

    fun translated(dx: Float, dy: Float): PastedImage = copy(x = x + dx, y = y + dy)

    fun scaled(cx: Float, cy: Float, scale: Float): PastedImage {
        val newLeft = cx + (x - cx) * scale
        val newTop = cy + (y - cy) * scale
        return copy(
            x = newLeft,
            y = newTop,
            width = (width * scale).coerceAtLeast(20f),
            height = (height * scale).coerceAtLeast(20f)
        )
    }
}

@Serializable
data class PageData(
    val id: String = UUID.randomUUID().toString(),
    val widthPt: Float = PaperSize.A4.widthPt,
    val heightPt: Float = PaperSize.A4.heightPt,
    val template: PaperTemplate = PaperTemplate.GRID_5MM,
    val backgroundColor: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    val pdfFileName: String? = null,
    val pdfPageIndex: Int? = null,
    val strokes: List<Stroke> = emptyList(),
    val images: List<PastedImage> = emptyList()
)

@Serializable
data class Notebook(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val defaultTemplate: PaperTemplate = PaperTemplate.GRID_5MM,
    val defaultBackgroundColor: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    val isPdfNotebook: Boolean = false,
    val pages: List<PageData> = listOf(PageData())
)
