package com.usefulnote.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.PastedImage
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.WritingGuideStyle
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Shared high-precision renderer used by:
 * - Main interactive NoteCanvasView
 * - ZoomWritingBox magnified view
 * - Lasso cropped screenshots
 * - JPEG / PNG / PDF exports
 *
 * Ensures 100% visual parity between live drawing and exported files.
 */
object StrokeRenderer {

    fun renderPage(
        canvas: Canvas,
        page: PageData,
        pdfBackground: Bitmap?,
        imageProvider: (String) -> Bitmap?,
        guideStyle: WritingGuideStyle = WritingGuideStyle.NONE,
        activeStroke: Stroke? = null,
        selectedStrokeIds: Set<String> = emptySet(),
        selectedImageIds: Set<String> = emptySet(),
        selectedTextBoxIds: Set<String> = emptySet(),
        selectionOffsetX: Float = 0f,
        selectionOffsetY: Float = 0f,
        selectionScale: Float = 1f,
        selectionScaleX: Float = selectionScale,
        selectionScaleY: Float = selectionScale,
        selectionRotationDeg: Float = 0f,
        selectionPivotX: Float = 0f,
        selectionPivotY: Float = 0f,
        includePaperBackground: Boolean = true,
        hiddenTextBoxId: String? = null,
        pdfHdTile: Bitmap? = null,
        pdfHdTileRect: com.usefulnote.app.model.RectBounds? = null
    ) {
        // 1. Paper background & templates (or PDF background + crisp zoomed viewport HD tile)
        if (includePaperBackground) {
            drawPaperBackground(canvas, page, pdfBackground, pdfHdTile, pdfHdTileRect)
        }

        // 2. Writing guides (optional overlay, not rendered in exports when guideStyle == NONE)
        if (guideStyle != WritingGuideStyle.NONE) {
            drawWritingGuide(canvas, page.widthPt, page.heightPt, guideStyle, page.backgroundColor)
        }

        val hasSelectionTransform = selectionScaleX != 1f ||
            selectionScaleY != 1f ||
            selectionRotationDeg != 0f ||
            selectionOffsetX != 0f ||
            selectionOffsetY != 0f

        fun drawSingleImage(img: PastedImage) {
            val bmp = imageProvider(img.fileName) ?: return
            val isSel = img.id in selectedImageIds
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.save()
            if (isSel && hasSelectionTransform) {
                canvas.translate(selectionOffsetX, selectionOffsetY)
                canvas.rotate(selectionRotationDeg, selectionPivotX, selectionPivotY)
                canvas.scale(selectionScaleX, selectionScaleY, selectionPivotX, selectionPivotY)
            }
            if (img.rotationDeg != 0f) {
                canvas.rotate(img.rotationDeg, img.x + img.width * 0.5f, img.y + img.height * 0.5f)
            }
            canvas.drawBitmap(bmp, null, RectF(img.x, img.y, img.x + img.width, img.y + img.height), paint)
            canvas.restore()
        }

        fun drawSingleTextBox(tb: com.usefulnote.app.model.TextBoxItem) {
            if (tb.id == hiddenTextBoxId) return
            val isSel = tb.id in selectedTextBoxIds
            canvas.save()
            if (isSel && hasSelectionTransform) {
                canvas.translate(selectionOffsetX, selectionOffsetY)
                canvas.rotate(selectionRotationDeg, selectionPivotX, selectionPivotY)
                canvas.scale(selectionScaleX, selectionScaleY, selectionPivotX, selectionPivotY)
            }
            drawTextBox(canvas, tb)
            canvas.restore()
        }

        // 3a. Back layer (zIndex < 0): images & text boxes explicitly sent behind ink/default layer
        val backItems = buildList<Pair<Int, () -> Unit>> {
            page.images.filter { it.zIndex < 0 }.forEach { img -> add(img.zIndex to { drawSingleImage(img) }) }
            page.textBoxes.filter { it.zIndex < 0 }.forEach { tb -> add(tb.zIndex to { drawSingleTextBox(tb) }) }
        }.sortedBy { it.first }
        backItems.forEach { it.second() }

        // 3b. Default-layer pasted images (zIndex == 0, underneath handwriting ink)
        page.images.filter { it.zIndex == 0 }.forEach { drawSingleImage(it) }

        // Viewport clip-rect culling (makes direct zoomed vector rendering ultra fast)
        val clipRect = android.graphics.Rect()
        val hasClip = canvas.getClipBounds(clipRect)
        val cullLeft = clipRect.left - 24f
        val cullTop = clipRect.top - 24f
        val cullRight = clipRect.right + 24f
        val cullBottom = clipRect.bottom + 24f

        // 4. Highlighters first (so black ink stays crisp on top)
        for (stroke in page.strokes) {
            if (stroke.penType != PenType.HIGHLIGHTER) continue
            val isSel = stroke.id in selectedStrokeIds
            if (isSel && hasSelectionTransform) {
                canvas.save()
                canvas.translate(selectionOffsetX, selectionOffsetY)
                canvas.rotate(selectionRotationDeg, selectionPivotX, selectionPivotY)
                canvas.scale(selectionScaleX, selectionScaleY, selectionPivotX, selectionPivotY)
                drawStroke(canvas, stroke, 0f, 0f, isDarkPaper = page.backgroundColor == PaperBackgroundColor.DARK)
                canvas.restore()
            } else {
                if (hasClip) {
                    val b = stroke.bounds()
                    if (b != null && (b.right < cullLeft || b.left > cullRight || b.bottom < cullTop || b.top > cullBottom)) continue
                }
                drawStroke(canvas, stroke, 0f, 0f, isDarkPaper = page.backgroundColor == PaperBackgroundColor.DARK)
            }
        }

        // 5. All ink strokes
        for (stroke in page.strokes) {
            if (stroke.penType == PenType.HIGHLIGHTER) continue
            val isSel = stroke.id in selectedStrokeIds
            if (isSel && hasSelectionTransform) {
                canvas.save()
                canvas.translate(selectionOffsetX, selectionOffsetY)
                canvas.rotate(selectionRotationDeg, selectionPivotX, selectionPivotY)
                canvas.scale(selectionScaleX, selectionScaleY, selectionPivotX, selectionPivotY)
                drawStroke(canvas, stroke, 0f, 0f, isDarkPaper = page.backgroundColor == PaperBackgroundColor.DARK)
                canvas.restore()
            } else {
                if (hasClip) {
                    val b = stroke.bounds()
                    if (b != null && (b.right < cullLeft || b.left > cullRight || b.bottom < cullTop || b.top > cullBottom)) continue
                }
                drawStroke(canvas, stroke, 0f, 0f, isDarkPaper = page.backgroundColor == PaperBackgroundColor.DARK)
            }
        }

        // 6a. Default-layer text boxes (zIndex == 0, above handwriting ink)
        page.textBoxes.filter { it.zIndex == 0 }.forEach { drawSingleTextBox(it) }

        // 6b. Front layer (zIndex > 0): images & text boxes explicitly brought forward/to front
        val frontItems = buildList<Pair<Int, () -> Unit>> {
            page.images.filter { it.zIndex > 0 }.forEach { img -> add(img.zIndex to { drawSingleImage(img) }) }
            page.textBoxes.filter { it.zIndex > 0 }.forEach { tb -> add(tb.zIndex to { drawSingleTextBox(tb) }) }
        }.sortedBy { it.first }
        frontItems.forEach { it.second() }

        // 7. Study Masking Tapes (暗記テープ) rendered on top so they hide ink/text underneath
        for (tape in page.maskTapes) {
            drawMaskTape(canvas, tape)
        }

        // 8. Currently active (in-progress) stroke
        if (activeStroke != null) {
            drawStroke(canvas, activeStroke, 0f, 0f, isDarkPaper = page.backgroundColor == PaperBackgroundColor.DARK)
        }
    }

    private fun drawTextBox(canvas: Canvas, tb: com.usefulnote.app.model.TextBoxItem) {
        if (tb.text.isBlank()) return
        val b = tb.bounds()
        val hasLink = tb.resolvedLinkTarget() != null
        val displayColor = if (hasLink && (tb.colorArgb == 0xFF1A1C20.toInt() || tb.colorArgb == 0xFF1E293B.toInt())) {
            0xFF2563EB.toInt()
        } else {
            tb.colorArgb
        }

        canvas.save()
        if (tb.rotationDeg != 0f) {
            canvas.rotate(tb.rotationDeg, b.centerX, b.centerY)
        }
        canvas.translate(tb.x, tb.y)

        if (tb.isLinkCard) {
            val cardRect = RectF(0f, 0f, b.width, b.height)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF8FAFC.toInt()
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFCBD5E1.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.0f
            }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2563EB.toInt()
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(cardRect, 7f, 7f, bgPaint)
            canvas.drawRoundRect(cardRect, 7f, 7f, borderPaint)
            canvas.drawRoundRect(RectF(0f, 0f, 4.5f, b.height), 4f, 4f, accentPaint)

            val titlePaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0F172A.toInt()
                textSize = tb.fontSizePt.coerceIn(10f, 18f)
                isFakeBoldText = true
            }
            val subPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2563EB.toInt()
                textSize = (tb.fontSizePt * 0.76f).coerceIn(8f, 13f)
            }
            val innerW = (b.width - 20f).toInt().coerceAtLeast(48)
            val titleLayout = android.text.StaticLayout.Builder
                .obtain(tb.text, 0, tb.text.length, titlePaint, innerW)
                .setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            canvas.save()
            canvas.translate(12f, 8f)
            titleLayout.draw(canvas)
            val subText = tb.linkSubtitle?.takeIf { it.isNotBlank() } ?: tb.linkUrl.orEmpty()
            if (subText.isNotBlank()) {
                val subY = (titleLayout.height + subPaint.textSize + 4f).coerceAtMost(b.height - 14f)
                canvas.drawText(
                    android.text.TextUtils.ellipsize(subText, subPaint, innerW.toFloat(), android.text.TextUtils.TruncateAt.END).toString(),
                    0f,
                    subY,
                    subPaint
                )
            }
            canvas.restore()
            canvas.restore()
            return
        }

        if (tb.isVertical) {
            val lines = tb.text.split("\n").ifEmpty { listOf("") }
            val colStep = tb.fontSizePt * 1.38f
            val charStep = tb.fontSizePt * 1.12f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = displayColor
                textSize = tb.fontSizePt
                textAlign = Paint.Align.CENTER
            }
            val underlinePaint = if (hasLink) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = displayColor
                    style = Paint.Style.STROKE
                    strokeWidth = (tb.fontSizePt * 0.065f).coerceAtLeast(0.8f)
                }
            } else {
                null
            }

            lines.forEachIndexed { colIdx, line ->
                val cx = b.width - (colIdx + 0.5f) * colStep
                line.forEachIndexed { charIdx, ch ->
                    val cy = (charIdx + 1) * charStep - tb.fontSizePt * 0.14f
                    val s = ch.toString()
                    when {
                        ch in VERTICAL_ROTATE_CHARS -> {
                            val pivotY = cy - tb.fontSizePt * 0.36f
                            canvas.save()
                            canvas.rotate(90f, cx, pivotY)
                            canvas.drawText(s, cx, cy, paint)
                            canvas.restore()
                        }
                        ch in VERTICAL_PUNCTUATION_CHARS -> {
                            canvas.drawText(
                                s,
                                cx + tb.fontSizePt * 0.52f,
                                cy - tb.fontSizePt * 0.45f,
                                paint
                            )
                        }
                        ch in VERTICAL_SMALL_KANA -> {
                            canvas.drawText(
                                s,
                                cx + tb.fontSizePt * 0.10f,
                                cy - tb.fontSizePt * 0.10f,
                                paint
                            )
                        }
                        else -> {
                            canvas.drawText(s, cx, cy, paint)
                        }
                    }
                }
                if (underlinePaint != null && line.isNotEmpty()) {
                    val lineX = cx + tb.fontSizePt * 0.58f
                    val topY = tb.fontSizePt * 0.18f
                    val botY = line.length * charStep
                    canvas.drawLine(lineX, topY, lineX, botY, underlinePaint)
                }
            }
        } else {
            val baseTypeface = when (tb.fontFamily) {
                "SERIF" -> android.graphics.Typeface.SERIF
                "MONOSPACE", "MONO" -> android.graphics.Typeface.MONOSPACE
                else -> android.graphics.Typeface.SANS_SERIF
            }
            val tfStyle = when {
                tb.isBold && tb.isItalic -> android.graphics.Typeface.BOLD_ITALIC
                tb.isBold -> android.graphics.Typeface.BOLD
                tb.isItalic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }
            val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = displayColor
                textSize = tb.fontSizePt
                typeface = android.graphics.Typeface.create(baseTypeface, tfStyle)
                isUnderlineText = hasLink || tb.isUnderline
            }
            val rawLines = tb.text.split("\n")
            val prefixByLine = rawLines.mapIndexed { idx, line ->
                val tr = line.trim()
                if (tr.isEmpty() || tb.listStyle == "NONE") ""
                else when (tb.listStyle) {
                    "BULLET" -> if (tr.startsWith("• ") || tr.startsWith("・")) "" else "• "
                    "NUMBERED" -> {
                        val pref = "${idx + 1}. "
                        if (tr.startsWith(pref)) "" else pref
                    }
                    "CHECKLIST" -> if (tr.startsWith("☐ ") || tr.startsWith("☑ ")) "" else "☐ "
                    else -> ""
                }
            }
            val displayText = rawLines.mapIndexed { idx, line -> prefixByLine[idx] + line }.joinToString("\n")

            // Map raw text UTF-16 index -> displayText UTF-16 index accounting for prepended list prefixes
            val rawToDisplay = IntArray(tb.text.length + 1)
            run {
                var rIdx = 0
                var dIdx = 0
                rawLines.forEachIndexed { lineIdx, line ->
                    dIdx += prefixByLine[lineIdx].length
                    for (c in 0 until line.length) {
                        rawToDisplay[rIdx] = dIdx
                        rIdx++
                        dIdx++
                    }
                    rawToDisplay[rIdx] = dIdx
                    if (lineIdx < rawLines.lastIndex) {
                        rIdx++ // '\n'
                        dIdx++
                    }
                }
            }

            val spannable = android.text.SpannableString(displayText)
            for (sp in tb.spans) {
                val rs = sp.start.coerceIn(0, tb.text.length)
                val re = sp.end.coerceIn(0, tb.text.length)
                if (re <= rs) continue
                val ds = rawToDisplay[rs].coerceIn(0, displayText.length)
                val de = rawToDisplay[re].coerceIn(0, displayText.length)
                if (de <= ds) continue
                val effBold = sp.isBold ?: tb.isBold
                val effItalic = sp.isItalic ?: tb.isItalic
                val effStyle = when {
                    effBold && effItalic -> android.graphics.Typeface.BOLD_ITALIC
                    effBold -> android.graphics.Typeface.BOLD
                    effItalic -> android.graphics.Typeface.ITALIC
                    else -> android.graphics.Typeface.NORMAL
                }
                if (sp.isBold != null || sp.isItalic != null) {
                    spannable.setSpan(
                        android.text.style.StyleSpan(effStyle),
                        ds, de,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                if (sp.fontFamily != null) {
                    val fam = when (sp.fontFamily) {
                        "SERIF" -> "serif"
                        "MONOSPACE", "MONO" -> "monospace"
                        else -> "sans-serif"
                    }
                    spannable.setSpan(
                        android.text.style.TypefaceSpan(fam),
                        ds, de,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                val spSize = sp.fontSizePt
                if (spSize != null) {
                    spannable.setSpan(
                        android.text.style.AbsoluteSizeSpan(spSize.toInt().coerceIn(6, 96), false),
                        ds, de,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                val spColor = sp.colorArgb
                if (spColor != null && !hasLink) {
                    spannable.setSpan(
                        android.text.style.ForegroundColorSpan(spColor),
                        ds, de,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                if (sp.isUnderline == true) {
                    spannable.setSpan(
                        android.text.style.UnderlineSpan(),
                        ds, de,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            val alignment = when (tb.textAlign) {
                "CENTER" -> android.text.Layout.Alignment.ALIGN_CENTER
                "RIGHT" -> android.text.Layout.Alignment.ALIGN_OPPOSITE
                else -> android.text.Layout.Alignment.ALIGN_NORMAL
            }
            val layoutWidth = tb.width.toInt().coerceAtLeast(32)
            val layout = android.text.StaticLayout.Builder
                .obtain(spannable, 0, spannable.length, textPaint, layoutWidth)
                .setAlignment(alignment)
                .setLineSpacing(0f, 1.25f)
                .build()
            layout.draw(canvas)
        }
        canvas.restore()
    }

    private val VERTICAL_ROTATE_CHARS = setOf(
        'ー', '－', '―', '…', '〜', '～', '-', '—',
        '(', ')', '（', '）', '「', '」', '『', '』',
        '[', ']', '【', '】', '〈', '〉', '《', '》',
        '{', '}', '｛', '｝', '=', '＝', ':', '：',
        '→', '←', '↑', '↓'
    )
    private val VERTICAL_PUNCTUATION_CHARS = setOf('、', '。', '，', '．')
    private val VERTICAL_SMALL_KANA = setOf(
        'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ', 'ゎ',
        'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ', 'ヮ', 'ヶ'
    )

    private fun drawMaskTape(canvas: Canvas, tape: com.usefulnote.app.model.MaskTapeItem) {
        val rect = RectF(tape.x, tape.y, tape.x + tape.width, tape.y + tape.height)
        val rgb = tape.colorArgb and 0x00FFFFFF
        if (tape.isRevealed) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (0x26 shl 24) or rgb
                style = Paint.Style.FILL
            }
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (0x99 shl 24) or rgb
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
                pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
            }
            canvas.drawRoundRect(rect, 3f, 3f, fill)
            canvas.drawRoundRect(rect, 3f, 3f, border)
        } else {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (0xFF shl 24) or rgb
                style = Paint.Style.FILL
            }
            val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x33FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
            }
            canvas.drawRoundRect(rect, 3f, 3f, fill)
            // Subtle masking tape diagonal stripes
            canvas.save()
            canvas.clipRect(rect)
            var sx = rect.left - rect.height()
            while (sx < rect.right + rect.height()) {
                canvas.drawLine(sx, rect.bottom, sx + rect.height(), rect.top, stripe)
                sx += 8f
            }
            canvas.restore()
        }
    }

    fun drawPaperBackground(
        canvas: Canvas,
        page: PageData,
        pdfBackground: Bitmap?,
        pdfHdTile: Bitmap? = null,
        pdfHdTileRect: com.usefulnote.app.model.RectBounds? = null
    ) {
        val bgPaint = Paint().apply {
            color = page.backgroundColor.argb
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, page.widthPt, page.heightPt, bgPaint)

        if (pdfBackground != null) {
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val rot = ((page.rotationDeg % 360) + 360) % 360
            val hasCustomBounds = page.pdfWidthPt > 0f && page.pdfHeightPt > 0f
            val dstLeft = if (hasCustomBounds) page.pdfOffsetX else 0f
            val dstTop = if (hasCustomBounds) page.pdfOffsetY else 0f
            val dstW = if (hasCustomBounds) page.pdfWidthPt else page.widthPt
            val dstH = if (hasCustomBounds) page.pdfHeightPt else page.heightPt

            if (rot == 0) {
                val dst = RectF(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)
                canvas.drawBitmap(pdfBackground, null, dst, bmpPaint)
                if (pdfHdTile != null && !pdfHdTile.isRecycled && pdfHdTileRect != null) {
                    val hdDst = RectF(pdfHdTileRect.left, pdfHdTileRect.top, pdfHdTileRect.right, pdfHdTileRect.bottom)
                    canvas.drawBitmap(pdfHdTile, null, hdDst, bmpPaint)
                }
            } else {
                canvas.save()
                canvas.translate(dstLeft + dstW * 0.5f, dstTop + dstH * 0.5f)
                canvas.rotate(rot.toFloat())
                val drawW = if (rot == 90 || rot == 270) dstH else dstW
                val drawH = if (rot == 90 || rot == 270) dstW else dstH
                val dst = RectF(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f)
                canvas.drawBitmap(pdfBackground, null, dst, bmpPaint)
                canvas.restore()
            }
            return
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = page.backgroundColor.lineColorArgb
            strokeWidth = 0.65f
            style = Paint.Style.STROKE
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = page.backgroundColor.accentLineColorArgb
            strokeWidth = 0.9f
            style = Paint.Style.STROKE
        }

        val w = page.widthPt
        val h = page.heightPt
        val margin = 24f

        when (page.template) {
            PaperTemplate.BLANK -> Unit

            PaperTemplate.GRID_5MM, PaperTemplate.GRID_10MM -> {
                val step = page.template.spacingPt
                val majorStep = step * 5f
                var x = margin
                var idx = 0
                while (x <= w - margin + 0.1f) {
                    linePaint.strokeWidth = if (idx % 5 == 0) 0.9f else 0.5f
                    canvas.drawLine(x, margin, x, h - margin, linePaint)
                    x += step
                    idx++
                }
                var y = margin
                idx = 0
                while (y <= h - margin + 0.1f) {
                    linePaint.strokeWidth = if (idx % 5 == 0) 0.9f else 0.5f
                    canvas.drawLine(margin, y, w - margin, y, linePaint)
                    y += step
                    idx++
                }
                // Subtle outer frame
                linePaint.strokeWidth = 0.8f
                canvas.drawRect(margin, margin, w - margin, h - margin, linePaint)
                val _unused = majorStep
            }

            PaperTemplate.RULED_6MM, PaperTemplate.RULED_7MM, PaperTemplate.RULED_8MM -> {
                val step = page.template.spacingPt
                val topMargin = 48f
                var y = topMargin
                while (y <= h - margin) {
                    canvas.drawLine(margin, y, w - margin, y, linePaint)
                    y += step
                }
                // Classic left margin line
                canvas.drawLine(margin + 32f, 0f, margin + 32f, h, accentPaint)
            }

            PaperTemplate.DOTTED_5MM -> {
                val step = page.template.spacingPt
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = page.backgroundColor.lineColorArgb
                    style = Paint.Style.FILL
                }
                var y = margin
                while (y <= h - margin) {
                    var x = margin
                    while (x <= w - margin) {
                        canvas.drawCircle(x, y, 0.9f, dotPaint)
                        x += step
                    }
                    y += step
                }
            }

            PaperTemplate.CORNELL -> {
                val step = page.template.spacingPt
                val headerY = 64f
                val footerY = h - 108f
                val cueX = w * 0.28f

                // Ruled lines in main notes area
                var y = headerY + step
                while (y < footerY) {
                    canvas.drawLine(cueX + 8f, y, w - margin, y, linePaint)
                    y += step
                }
                // Cornell dividers
                canvas.drawLine(margin, headerY, w - margin, headerY, accentPaint)
                canvas.drawLine(margin, footerY, w - margin, footerY, accentPaint)
                canvas.drawLine(cueX, headerY, cueX, footerY, accentPaint)
            }

            PaperTemplate.TODO_LIST -> {
                val step = page.template.spacingPt
                val topMargin = 52f
                val checkSize = 11f
                val checkX = margin + 8f
                val lineStartX = checkX + checkSize + 10f
                var y = topMargin
                // Header divider
                canvas.drawLine(margin, topMargin - 16f, w - margin, topMargin - 16f, accentPaint)
                while (y <= h - margin) {
                    val boxTop = y - checkSize - 2f
                    canvas.drawRoundRect(
                        RectF(checkX, boxTop, checkX + checkSize, boxTop + checkSize),
                        2.2f,
                        2.2f,
                        accentPaint
                    )
                    canvas.drawLine(lineStartX, y, w - margin, y, linePaint)
                    y += step
                }
            }

            PaperTemplate.MUSIC_STAFF -> {
                val lineGap = page.template.spacingPt
                val staffHeight = lineGap * 4f
                val groupGap = 32f
                var topY = 56f
                while (topY + staffHeight <= h - margin) {
                    for (i in 0 until 5) {
                        val ly = topY + i * lineGap
                        canvas.drawLine(margin, ly, w - margin, ly, linePaint)
                    }
                    // Left & right barlines
                    canvas.drawLine(margin, topY, margin, topY + staffHeight, accentPaint)
                    canvas.drawLine(w - margin, topY, w - margin, topY + staffHeight, accentPaint)
                    topY += staffHeight + groupGap
                }
            }

            PaperTemplate.GENKOU -> {
                // Classic Japanese vertical manuscript grid (原稿用紙)
                val cell = page.template.spacingPt
                val colGap = cell * 0.36f
                val cols = ((w - margin * 2f) / (cell + colGap)).toInt().coerceAtLeast(6)
                val rows = ((h - margin * 2f) / cell).toInt().coerceAtLeast(10)
                val gridW = cols * cell + (cols - 1) * colGap
                val gridH = rows * cell
                val startX = (w - gridW) * 0.5f
                val startY = (h - gridH) * 0.5f

                // Outer border
                canvas.drawRect(startX - 4f, startY - 4f, startX + gridW + 4f, startY + gridH + 4f, accentPaint)
                for (c in 0 until cols) {
                    val cx = startX + c * (cell + colGap)
                    canvas.drawRect(cx, startY, cx + cell, startY + gridH, linePaint)
                    for (r in 1 until rows) {
                        val ry = startY + r * cell
                        canvas.drawLine(cx, ry, cx + cell, ry, linePaint)
                    }
                }
            }
        }
    }

    fun drawWritingGuide(
        canvas: Canvas,
        widthPt: Float,
        heightPt: Float,
        style: WritingGuideStyle,
        bgColor: PaperBackgroundColor
    ) {
        val isDark = bgColor == PaperBackgroundColor.DARK
        val guideColor = if (isDark) 0x4460A5FA else 0x442563EB
        val subGuideColor = if (isDark) 0x2660A5FA else 0x242563EB

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = guideColor
            strokeWidth = 0.6f
            this.style = Paint.Style.STROKE
        }
        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = subGuideColor
            strokeWidth = 0.5f
            this.style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
        }

        val margin = 24f
        when (style) {
            WritingGuideStyle.NONE -> Unit
            WritingGuideStyle.BASELINE -> {
                val rowH = 22f
                var y = 44f
                while (y < heightPt - margin) {
                    canvas.drawLine(margin, y, widthPt - margin, y, paint)
                    canvas.drawLine(margin, y - rowH * 0.5f, widthPt - margin, y - rowH * 0.5f, dashedPaint)
                    y += rowH
                }
            }
            WritingGuideStyle.CHARACTER_BOX -> {
                // Genkō yōshi / character-proportion squares (22pt x 22pt) with center crosshairs
                val cell = 22f
                var y = 36f
                while (y + cell <= heightPt - margin) {
                    var x = margin
                    while (x + cell <= widthPt - margin) {
                        canvas.drawRect(x, y, x + cell, y + cell, paint)
                        canvas.drawLine(x + cell * 0.5f, y, x + cell * 0.5f, y + cell, dashedPaint)
                        canvas.drawLine(x, y + cell * 0.5f, x + cell, y + cell * 0.5f, dashedPaint)
                        x += cell
                    }
                    y += cell + 4f
                }
            }
            WritingGuideStyle.FINE_GRID -> {
                val step = 10f
                var x = margin
                while (x <= widthPt - margin) {
                    canvas.drawLine(x, margin, x, heightPt - margin, dashedPaint)
                    x += step
                }
                var y = margin
                while (y <= heightPt - margin) {
                    canvas.drawLine(margin, y, widthPt - margin, y, dashedPaint)
                    y += step
                }
            }
        }
    }

    fun drawStroke(
        canvas: Canvas,
        stroke: Stroke,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        isDarkPaper: Boolean = false
    ) {
        val pts = stroke.points
        if (pts.isEmpty()) return

        val alphaInt = (stroke.alpha.coerceIn(0.05f, 1f) * 255).toInt()
        val rgb = stroke.colorArgb and 0x00FFFFFF
        val finalColor = (alphaInt shl 24) or rgb

        if (pts.size == 1) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = finalColor
                style = Paint.Style.FILL
            }
            val r = max(0.5f, pts[0].width * 0.5f)
            canvas.drawCircle(pts[0].x + offsetX, pts[0].y + offsetY, r, dotPaint)
            return
        }

        if (stroke.fillAlpha > 0f && pts.size >= 3) {
            val fillA = (stroke.fillAlpha.coerceIn(0.05f, 0.85f) * 255).toInt()
            val fillColor = (fillA shl 24) or rgb
            val fillPath = Path().apply {
                moveTo(pts[0].x + offsetX, pts[0].y + offsetY)
                for (i in 1 until pts.size) {
                    lineTo(pts[i].x + offsetX, pts[i].y + offsetY)
                }
                close()
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            canvas.drawPath(fillPath, fillPaint)
        }

        if (stroke.penType != PenType.HIGHLIGHTER && stroke.lineStyle != com.usefulnote.app.model.StrokeLineStyle.SOLID) {
            drawStyledSmoothPath(canvas, stroke, finalColor, offsetX, offsetY)
            return
        }

        when (stroke.penType) {
            PenType.HIGHLIGHTER -> drawHighlighter(canvas, stroke, finalColor, offsetX, offsetY, isDarkPaper)
            PenType.BALLPOINT -> drawUniformSmoothPath(canvas, stroke, finalColor, offsetX, offsetY)
            PenType.FOUNTAIN, PenType.BRUSH -> drawVariableWidthRibbon(canvas, stroke, finalColor, offsetX, offsetY)
            PenType.PENCIL -> drawPencilStroke(canvas, stroke, finalColor, offsetX, offsetY)
        }
    }

    private fun drawStyledSmoothPath(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        dx: Float,
        dy: Float
    ) {
        val path = buildSmoothPath(stroke, dx, dy)
        val w = stroke.baseWidth.coerceAtLeast(0.6f)
        val intervals = when (stroke.lineStyle) {
            com.usefulnote.app.model.StrokeLineStyle.DASHED -> floatArrayOf(w * 3.8f, w * 2.4f)
            com.usefulnote.app.model.StrokeLineStyle.DOTTED -> floatArrayOf(0.1f, w * 2.3f)
            com.usefulnote.app.model.StrokeLineStyle.SOLID -> null
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = w
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (intervals != null) {
                pathEffect = DashPathEffect(intervals, 0f)
            }
        }
        canvas.drawPath(path, paint)
    }

    private fun drawHighlighter(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        dx: Float,
        dy: Float,
        isDarkPaper: Boolean
    ) {
        val path = buildSmoothPath(stroke, dx, dy)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke.baseWidth
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.ROUND
            if (!isDarkPaper) {
                // Blend color with white at full opacity (alpha=255) before MULTIPLY so Android's
                // hardware canvas produces pure bright yellow (not muddy green-brown) while keeping
                // dark PDF text underneath 100% sharp and readable.
                val a = stroke.alpha.coerceIn(0.15f, 0.75f)
                val r = (255f * (1f - a) + Color.red(stroke.colorArgb) * a).toInt().coerceIn(0, 255)
                val g = (255f * (1f - a) + Color.green(stroke.colorArgb) * a).toInt().coerceIn(0, 255)
                val b = (255f * (1f - a) + Color.blue(stroke.colorArgb) * a).toInt().coerceIn(0, 255)
                this.color = Color.argb(255, r, g, b)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
            } else {
                this.color = color
            }
        }
        canvas.drawPath(path, paint)
    }

    private fun drawUniformSmoothPath(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        dx: Float,
        dy: Float
    ) {
        val path = buildSmoothPath(stroke, dx, dy)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = stroke.baseWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, paint)
    }

    /**
     * Renders Fountain Pen & Brush Pen as a true variable-width filled polygon ribbon with smooth
     * round start/end caps. Crisp at any zoom level and exports cleanly to PDF vectors.
     */
    private fun drawVariableWidthRibbon(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        dx: Float,
        dy: Float
    ) {
        val pts = stroke.points
        val n = pts.size
        val leftX = FloatArray(n)
        val leftY = FloatArray(n)
        val rightX = FloatArray(n)
        val rightY = FloatArray(n)

        var lastNx = 0f
        var lastNy = 1f

        for (i in 0 until n) {
            val prevIdx = if (i == n - 1) max(0, n - 3) else max(0, i - 1)
            val nextIdx = if (i == 0) min(n - 1, 2) else min(n - 1, i + 1)
            val prev = pts[prevIdx]
            val next = pts[nextIdx]
            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val len = hypot(tx, ty)

            val nx: Float
            val ny: Float
            if (len > 1e-4f) {
                nx = -ty / len
                ny = tx / len
                lastNx = nx
                lastNy = ny
            } else {
                nx = lastNx
                ny = lastNy
            }

            val halfW = max(0.18f, pts[i].width * 0.5f)
            val px = pts[i].x + dx
            val py = pts[i].y + dy
            leftX[i] = px + nx * halfW
            leftY[i] = py + ny * halfW
            rightX[i] = px - nx * halfW
            rightY[i] = py - ny * halfW
        }

        val ribbon = Path()
        ribbon.moveTo(leftX[0], leftY[0])
        for (i in 1 until n - 1) {
            val midX = (leftX[i] + leftX[i + 1]) * 0.5f
            val midY = (leftY[i] + leftY[i + 1]) * 0.5f
            ribbon.quadTo(leftX[i], leftY[i], midX, midY)
        }
        ribbon.lineTo(leftX[n - 1], leftY[n - 1])
        ribbon.lineTo(rightX[n - 1], rightY[n - 1])

        for (i in n - 2 downTo 1) {
            val midX = (rightX[i] + rightX[i - 1]) * 0.5f
            val midY = (rightY[i] + rightY[i - 1]) * 0.5f
            ribbon.quadTo(rightX[i], rightY[i], midX, midY)
        }
        ribbon.lineTo(rightX[0], rightY[0])
        ribbon.close()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.drawPath(ribbon, fillPaint)

        // Smooth rounded caps at start and end
        val startR = max(0.18f, pts.first().width * 0.5f)
        val endR = max(0.18f, pts.last().width * 0.5f)
        canvas.drawCircle(pts.first().x + dx, pts.first().y + dy, startR, fillPaint)
        canvas.drawCircle(pts.last().x + dx, pts.last().y + dy, endR, fillPaint)
    }

    private fun drawPencilStroke(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        dx: Float,
        dy: Float
    ) {
        val path = buildSmoothPath(stroke, dx, dy)
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = stroke.baseWidth * 0.85f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, corePaint)

        // Subtle graphite grain halo
        val haloAlpha = (Color.alpha(color) * 0.32f).toInt().coerceIn(10, 120)
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = (haloAlpha shl 24) or (color and 0x00FFFFFF)
            style = Paint.Style.STROKE
            strokeWidth = stroke.baseWidth * 1.25f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            pathEffect = DashPathEffect(floatArrayOf(1.6f, 0.9f), 0f)
        }
        canvas.drawPath(path, haloPaint)
    }

    private fun buildSmoothPath(stroke: Stroke, dx: Float, dy: Float): Path {
        val pts = stroke.points
        val path = Path()
        path.moveTo(pts[0].x + dx, pts[0].y + dy)
        if (pts.size == 2) {
            path.lineTo(pts[1].x + dx, pts[1].y + dy)
            return path
        }
        for (i in 1 until pts.size - 1) {
            val midX = (pts[i].x + pts[i + 1].x) * 0.5f + dx
            val midY = (pts[i].y + pts[i + 1].y) * 0.5f + dy
            path.quadTo(pts[i].x + dx, pts[i].y + dy, midX, midY)
        }
        path.lineTo(pts.last().x + dx, pts.last().y + dy)
        return path
    }
}
