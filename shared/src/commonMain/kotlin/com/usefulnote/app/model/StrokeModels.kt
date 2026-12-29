package com.usefulnote.app.model

import kotlinx.serialization.Serializable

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
enum class StrokeLineStyle(val labelJa: String) {
    SOLID("実線"),
    DASHED("破線"),
    DOTTED("点線")
}

@Serializable
data class Stroke(
    val id: String = platformRandomUuid(),
    val penType: PenType,
    val colorArgb: Int,
    val baseWidth: Float,
    val alpha: Float = 1f,
    val points: List<StrokePoint>,
    val isShapeSnapped: Boolean = false,
    val shapeLabel: String? = null,
    val groupId: String? = null,
    val lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    val fillAlpha: Float = 0f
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

    fun isRectangleStroke(): Boolean {
        if (shapeLabel == "四角形") return true
        // Also recognize clean closed 4-corner axis-aligned rectangles even without shapeLabel
        if (points.size < 4) return false
        val first = points.first()
        val last = points.last()
        val b = bounds() ?: return false
        val diag = kotlin.math.hypot(b.width, b.height)
        if (diag < 16f) return false
        val closedDist = kotlin.math.hypot(last.x - first.x, last.y - first.y)
        if (closedDist > diag * 0.12f) return false
        // Check if >= 90% of points lie close to the 4 edges of the bounding box
        val tol = (minOf(b.width, b.height) * 0.14f).coerceIn(3f, 16f)
        val onEdgeCount = points.count { p ->
            val nearX = kotlin.math.abs(p.x - b.left) <= tol || kotlin.math.abs(p.x - b.right) <= tol
            val nearY = kotlin.math.abs(p.y - b.top) <= tol || kotlin.math.abs(p.y - b.bottom) <= tol
            nearX || nearY
        }
        return onEdgeCount >= points.size * 0.90f
    }

    fun scaled(cx: Float, cy: Float, scale: Float, preserveWidth: Boolean = false): Stroke {
        return scaledXY(cx, cy, scale, scale, preserveWidth)
    }

    fun scaledXY(
        cx: Float,
        cy: Float,
        scaleX: Float,
        scaleY: Float,
        preserveWidth: Boolean = false
    ): Stroke {
        val avgScale = (scaleX + scaleY) * 0.5f
        return copy(
            baseWidth = if (preserveWidth) baseWidth else (baseWidth * avgScale).coerceIn(0.4f, 60f),
            points = points.map {
                it.copy(
                    x = cx + (it.x - cx) * scaleX,
                    y = cy + (it.y - cy) * scaleY,
                    width = if (preserveWidth) it.width else (it.width * avgScale).coerceIn(0.4f, 60f)
                )
            }
        )
    }

    fun rotated(cx: Float, cy: Float, angleDeg: Float): Stroke {
        val rad = degToRad(angleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        return copy(
            points = points.map { p ->
                val dx = p.x - cx
                val dy = p.y - cy
                p.copy(
                    x = cx + dx * cosA - dy * sinA,
                    y = cy + dx * sinA + dy * cosA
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
    val id: String = platformRandomUuid(),
    val fileName: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
    val groupId: String? = null,
    val zIndex: Int = 0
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

    fun rotated(cx: Float, cy: Float, angleDeg: Float): PastedImage {
        val rad = degToRad(angleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val icx = x + width * 0.5f
        val icy = y + height * 0.5f
        val dx = icx - cx
        val dy = icy - cy
        val newCx = cx + dx * cosA - dy * sinA
        val newCy = cy + dx * sinA + dy * cosA
        return copy(
            x = newCx - width * 0.5f,
            y = newCy - height * 0.5f,
            rotationDeg = (rotationDeg + angleDeg) % 360f
        )
    }
}

@Serializable
data class TextStyleSpan(
    val start: Int,
    val end: Int,
    val fontFamily: String? = null,
    val fontSizePt: Float? = null,
    val colorArgb: Int? = null,
    val isBold: Boolean? = null,
    val isItalic: Boolean? = null,
    val isUnderline: Boolean? = null
)

@Serializable
data class TextBoxItem(
    val id: String = platformRandomUuid(),
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float = 200f,
    val fontSizePt: Float = 14f,
    val colorArgb: Int = 0xFF1A1C20.toInt(),
    val rotationDeg: Float = 0f,
    val isVertical: Boolean = false,
    val fontFamily: String = "SYSTEM",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val textAlign: String = "LEFT",
    val listStyle: String = "NONE",
    val spans: List<TextStyleSpan> = emptyList(),
    val linkUrl: String? = null,
    val isLinkCard: Boolean = false,
    val linkSubtitle: String? = null,
    val groupId: String? = null,
    val zIndex: Int = 0
) {
    /**
     * Returns the explicit [linkUrl] if set, or the first http(s) URL embedded in [text].
     * Also supports internal page links in the form `page:<1-based page number>`.
     */
    fun resolvedLinkTarget(): String? {
        val explicit = linkUrl?.trim()
        if (!explicit.isNullOrEmpty()) return explicit
        val match = URL_REGEX.find(text)
        return match?.value
    }

    private fun verticalSize(): Pair<Float, Float> {
        val lines = text.split("\n").ifEmpty { listOf("") }
        val colStep = fontSizePt * 1.38f
        val charStep = fontSizePt * 1.12f
        val maxChars = (lines.maxOfOrNull { it.length } ?: 1).coerceAtLeast(1)
        val totalW = (lines.size * colStep + fontSizePt * 0.35f).coerceAtLeast(fontSizePt * 1.5f)
        val totalH = (maxChars * charStep + fontSizePt * 0.4f).coerceAtLeast(fontSizePt * 1.6f)
        return totalW to totalH
    }

    fun estimatedHeight(): Float {
        if (isLinkCard) return (fontSizePt * 3.1f + 16f).coerceAtLeast(48f)
        if (isVertical) return verticalSize().second
        val lines = text.split("\n").sumOf { line ->
            val charsPerLine = ((width / (fontSizePt * 0.85f)).toInt()).coerceAtLeast(4)
            ((line.length + charsPerLine - 1) / charsPerLine).coerceAtLeast(1)
        }.coerceAtLeast(1)
        return (lines * fontSizePt * 1.38f + 10f).coerceAtLeast(fontSizePt * 1.6f)
    }

    fun bounds(): RectBounds {
        if (isLinkCard) {
            return RectBounds(x, y, x + width.coerceAtLeast(140f), y + estimatedHeight())
        }
        if (isVertical) {
            val (vw, vh) = verticalSize()
            return RectBounds(x, y, x + vw, y + vh)
        }
        return RectBounds(x, y, x + width, y + estimatedHeight())
    }

    /**
     * Tight bounding box covering only the rendered characters (excluding trailing empty box space),
     * used for convenient tap-to-edit without accidentally intercepting nearby handwriting.
     */
    fun tightTextBounds(): RectBounds {
        if (isLinkCard || isVertical) {
            return bounds()
        }
        val lines = text.split("\n").ifEmpty { listOf("") }
        var maxLineW = 0f
        var visualLines = 0
        for (line in lines) {
            var lineW = 0f
            for (ch in line) {
                lineW += if (ch.code <= 0x007F) fontSizePt * 0.58f else fontSizePt * 1.02f
            }
            val wrapped = ((lineW / width.coerceAtLeast(24f)).toInt() + 1).coerceAtLeast(1)
            visualLines += wrapped
            val usedW = if (wrapped > 1) width else lineW
            if (usedW > maxLineW) maxLineW = usedW
        }
        val tightW = maxLineW.coerceIn(fontSizePt * 1.1f, width)
        val tightH = (visualLines * fontSizePt * 1.32f).coerceAtLeast(fontSizePt * 1.35f)
        return RectBounds(x, y, x + tightW, y + tightH)
    }

    fun translated(dx: Float, dy: Float): TextBoxItem = copy(x = x + dx, y = y + dy)

    fun scaled(cx: Float, cy: Float, scale: Float): TextBoxItem {
        return copy(
            x = cx + (x - cx) * scale,
            y = cy + (y - cy) * scale,
            width = (width * scale).coerceAtLeast(40f),
            fontSizePt = (fontSizePt * scale).coerceIn(7f, 64f)
        )
    }

    fun rotated(cx: Float, cy: Float, angleDeg: Float): TextBoxItem {
        val b = bounds()
        val rad = degToRad(angleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val dx = b.centerX - cx
        val dy = b.centerY - cy
        val newCx = cx + dx * cosA - dy * sinA
        val newCy = cy + dx * sinA + dy * cosA
        return copy(
            x = newCx - b.width * 0.5f,
            y = newCy - b.height * 0.5f,
            rotationDeg = (rotationDeg + angleDeg) % 360f
        )
    }

    companion object {
        private val URL_REGEX = Regex("""https?://[^\s\u3000]+""")
    }
}

@Serializable
data class MaskTapeItem(
    val id: String = platformRandomUuid(),
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val colorArgb: Int = 0xFFEF4444.toInt(),
    val isRevealed: Boolean = false
) {
    fun bounds(): RectBounds = RectBounds(x, y, x + width, y + height)
}

@Serializable
data class PageData(
    val id: String = platformRandomUuid(),
    val widthPt: Float = PaperSize.A4.widthPt,
    val heightPt: Float = PaperSize.A4.heightPt,
    val template: PaperTemplate = PaperTemplate.GRID_5MM,
    val backgroundColor: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    val pdfFileName: String? = null,
    val pdfPageIndex: Int? = null,
    val pdfOffsetX: Float = 0f,
    val pdfOffsetY: Float = 0f,
    val pdfWidthPt: Float = 0f,
    val pdfHeightPt: Float = 0f,
    val rotationDeg: Int = 0,
    val strokes: List<Stroke> = emptyList(),
    val images: List<PastedImage> = emptyList(),
    val textBoxes: List<TextBoxItem> = emptyList(),
    val maskTapes: List<MaskTapeItem> = emptyList(),
    val isBookmarked: Boolean = false,
    val bookmarkTitle: String = "",
    val recognizedText: String = ""
) {
    /**
     * Expands page margins by adding blank/template space around the top, bottom, left, and/or right.
     * Shifts all existing strokes, images, text boxes, mask tapes, and PDF placement so annotations
     * stay 100% aligned.
     */
    fun expandMargins(
        topPt: Float = 0f,
        bottomPt: Float = 0f,
        leftPt: Float = 0f,
        rightPt: Float = 0f
    ): PageData {
        val t = topPt.coerceAtLeast(0f)
        val b = bottomPt.coerceAtLeast(0f)
        val l = leftPt.coerceAtLeast(0f)
        val r = rightPt.coerceAtLeast(0f)
        if (t == 0f && b == 0f && l == 0f && r == 0f) return this

        val newPdfW = if (pdfFileName != null) (if (pdfWidthPt > 0f) pdfWidthPt else widthPt) else pdfWidthPt
        val newPdfH = if (pdfFileName != null) (if (pdfHeightPt > 0f) pdfHeightPt else heightPt) else pdfHeightPt
        val newPdfOffX = if (pdfFileName != null) pdfOffsetX + l else pdfOffsetX
        val newPdfOffY = if (pdfFileName != null) pdfOffsetY + t else pdfOffsetY

        return copy(
            widthPt = (widthPt + l + r).coerceAtMost(3200f),
            heightPt = (heightPt + t + b).coerceAtMost(4200f),
            pdfOffsetX = newPdfOffX,
            pdfOffsetY = newPdfOffY,
            pdfWidthPt = newPdfW,
            pdfHeightPt = newPdfH,
            strokes = if (l != 0f || t != 0f) strokes.map { it.translated(l, t) } else strokes,
            images = if (l != 0f || t != 0f) images.map { it.translated(l, t) } else images,
            textBoxes = if (l != 0f || t != 0f) textBoxes.map { it.translated(l, t) } else textBoxes,
            maskTapes = if (l != 0f || t != 0f) maskTapes.map { it.copy(x = it.x + l, y = it.y + t) } else maskTapes
        )
    }
    /**
     * Rotates the entire page 90° clockwise: swaps widthPt/heightPt and maps (x, y) -> (oldH - y, x).
     */
    fun rotated90Clockwise(): PageData {
        val oldH = heightPt
        val newW = heightPt
        val newH = widthPt

        val rotStrokes = strokes.map { s ->
            s.copy(points = s.points.map { p -> p.copy(x = oldH - p.y, y = p.x) })
        }
        val rotImages = images.map { img ->
            val cx = img.x + img.width * 0.5f
            val cy = img.y + img.height * 0.5f
            val newCx = oldH - cy
            val newCy = cx
            img.copy(
                x = newCx - img.width * 0.5f,
                y = newCy - img.height * 0.5f,
                rotationDeg = (img.rotationDeg + 90f) % 360f
            )
        }
        val rotTexts = textBoxes.map { tb ->
            val b = tb.bounds()
            val newCx = oldH - b.centerY
            val newCy = b.centerX
            tb.copy(
                x = newCx - tb.width * 0.5f,
                y = newCy - b.height * 0.5f,
                rotationDeg = (tb.rotationDeg + 90f) % 360f
            )
        }
        val rotTapes = maskTapes.map { tape ->
            val newX = oldH - (tape.y + tape.height)
            val newY = tape.x
            tape.copy(
                x = newX,
                y = newY,
                width = tape.height,
                height = tape.width
            )
        }

        return copy(
            widthPt = newW,
            heightPt = newH,
            rotationDeg = (rotationDeg + 90) % 360,
            strokes = rotStrokes,
            images = rotImages,
            textBoxes = rotTexts,
            maskTapes = rotTapes
        )
    }
}

@Serializable
data class Notebook(
    val id: String = platformRandomUuid(),
    val title: String,
    val createdAt: Long = platformCurrentTimeMillis(),
    val updatedAt: Long = platformCurrentTimeMillis(),
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val defaultTemplate: PaperTemplate = PaperTemplate.GRID_5MM,
    val defaultBackgroundColor: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    val isPdfNotebook: Boolean = false,
    val folderName: String = "",
    val isPinned: Boolean = false,
    val coverTemplate: String? = null,
    val coverImageFileName: String? = null,
    val pages: List<PageData> = listOf(PageData())
)

enum class LayerOrderAction(val labelJa: String) {
    BRING_TO_FRONT("最前面へ"),
    BRING_FORWARD("前面へ"),
    SEND_BACKWARD("背面へ"),
    SEND_TO_BACK("最背面へ")
}

@Serializable
data class StickerItem(
    val id: String = platformRandomUuid(),
    val name: String,
    val category: String = "マイステッカー",
    val widthPt: Float = 80f,
    val heightPt: Float = 40f,
    val strokes: List<Stroke> = emptyList(),
    val textBoxes: List<TextBoxItem> = emptyList(),
    val createdAt: Long = platformCurrentTimeMillis()
)

object DefaultStickers {
    fun presets(): List<StickerItem> {
        val starPts = listOf(
            30f to 4f, 37f to 22f, 56f to 22f, 41f to 33f, 47f to 52f,
            30f to 41f, 13f to 52f, 19f to 33f, 4f to 22f, 23f to 22f, 30f to 4f
        ).map { (x, y) -> StrokePoint(x = x, y = y, width = 2.6f) }

        val checkPts = listOf(
            6f to 28f, 20f to 44f, 52f to 10f
        ).map { (x, y) -> StrokePoint(x = x, y = y, width = 3.5f) }

        val arrowShaft = listOf(4f to 22f, 56f to 22f).map { (x, y) -> StrokePoint(x = x, y = y, width = 3.0f) }
        val arrowHead = listOf(42f to 10f, 56f to 22f, 42f to 34f).map { (x, y) -> StrokePoint(x = x, y = y, width = 3.0f) }

        val boxPts = listOf(
            4f to 4f, 116f to 4f, 116f to 44f, 4f to 44f, 4f to 4f
        ).map { (x, y) -> StrokePoint(x = x, y = y, width = 2.2f) }

        return listOf(
            StickerItem(
                id = "preset-important",
                name = "重要!",
                category = "プリセット",
                widthPt = 92f,
                heightPt = 32f,
                textBoxes = listOf(
                    TextBoxItem(
                        id = "preset-tb-1",
                        text = "★ 重要!",
                        x = 4f,
                        y = 4f,
                        width = 88f,
                        fontSizePt = 16f,
                        colorArgb = 0xFFDC2626.toInt()
                    )
                )
            ),
            StickerItem(
                id = "preset-exam",
                name = "テストに出る",
                category = "プリセット",
                widthPt = 120f,
                heightPt = 48f,
                strokes = listOf(
                    Stroke(
                        id = "preset-st-box",
                        penType = PenType.BALLPOINT,
                        colorArgb = 0xFFEF4444.toInt(),
                        baseWidth = 2.2f,
                        points = boxPts
                    )
                ),
                textBoxes = listOf(
                    TextBoxItem(
                        id = "preset-tb-2",
                        text = "テストに出る",
                        x = 14f,
                        y = 14f,
                        width = 100f,
                        fontSizePt = 14f,
                        colorArgb = 0xFFDC2626.toInt()
                    )
                )
            ),
            StickerItem(
                id = "preset-vertical-point",
                name = "縦書き「要点」",
                category = "プリセット",
                widthPt = 34f,
                heightPt = 48f,
                textBoxes = listOf(
                    TextBoxItem(
                        id = "preset-tb-3",
                        text = "要点",
                        x = 4f,
                        y = 4f,
                        width = 30f,
                        fontSizePt = 16f,
                        colorArgb = 0xFF2563EB.toInt(),
                        isVertical = true
                    )
                )
            ),
            StickerItem(
                id = "preset-star",
                name = "星マーク",
                category = "プリセット",
                widthPt = 60f,
                heightPt = 56f,
                strokes = listOf(
                    Stroke(
                        id = "preset-st-star",
                        penType = PenType.BALLPOINT,
                        colorArgb = 0xFFF59E0B.toInt(),
                        baseWidth = 2.6f,
                        points = starPts
                    )
                )
            ),
            StickerItem(
                id = "preset-check",
                name = "チェック",
                category = "プリセット",
                widthPt = 58f,
                heightPt = 52f,
                strokes = listOf(
                    Stroke(
                        id = "preset-st-check",
                        penType = PenType.BALLPOINT,
                        colorArgb = 0xFF16A34A.toInt(),
                        baseWidth = 3.5f,
                        points = checkPts
                    )
                )
            ),
            StickerItem(
                id = "preset-arrow",
                name = "右矢印",
                category = "プリセット",
                widthPt = 62f,
                heightPt = 44f,
                strokes = listOf(
                    Stroke(
                        id = "preset-st-a1",
                        penType = PenType.BALLPOINT,
                        colorArgb = 0xFF2563EB.toInt(),
                        baseWidth = 3.0f,
                        points = arrowShaft
                    ),
                    Stroke(
                        id = "preset-st-a2",
                        penType = PenType.BALLPOINT,
                        colorArgb = 0xFF2563EB.toInt(),
                        baseWidth = 3.0f,
                        points = arrowHead
                    )
                )
            )
        )
    }
}

