package com.usefulnote.app.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.usefulnote.app.engine.RecognizedShape
import com.usefulnote.app.engine.ShapeRecognizer
import com.usefulnote.app.engine.StrokeRenderer
import com.usefulnote.app.engine.StrokeStabilizer
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.HighlighterSettings
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PenSettings
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.WritingGuideStyle
import kotlin.math.hypot
import kotlin.math.max

/**
 * Native magnified canvas rendered inside the docked ZoomWritingBox at the bottom of the screen.
 * Supports:
 * - High-magnification writing (4x..15x) with optional auto-advance zone
 * - 2-finger pinch zoom & 2-finger pan directly inside the zoom box
 * - Zoom-scaled live eraser circle cursor
 * - Respects user's writingGuideStyle (no unwanted automatic guide lines)
 */
class ZoomBoxCanvasView(context: Context) : View(context) {

    var page: PageData = PageData()
        set(value) {
            field = value
            invalidate()
        }
    var pdfBackground: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }
    var imageProvider: (String) -> Bitmap? = { null }
    var targetRect: RectBounds = RectBounds(24f, 48f, 116f, 94f)
        set(value) {
            field = value
            invalidate()
        }
    var activeTool: ActiveTool = ActiveTool.PEN
    var penSettings: PenSettings = PenSettings()
    var highlighterSettings: HighlighterSettings = HighlighterSettings()
    var eraserMode: EraserMode = EraserMode.STROKE
    var eraserRadiusPt: Float = 12f
    var inputMode: InputMode = InputMode.AUTO
    var stabilizationConfig: StabilizationConfig = StabilizationConfig()
    var holdToSnapEnabled: Boolean = true
    var holdToSnapDelayMs: Long = 450L
    var autoAdvanceEnabled: Boolean = true
    var writingGuideStyle: WritingGuideStyle = WritingGuideStyle.NONE
        set(value) {
            field = value
            invalidate()
        }

    var onStrokeCompleted: ((Stroke) -> Unit)? = null
    var onEraseAt: ((Float, Float, Float, EraserMode) -> Unit)? = null
    var onEraseFinished: (() -> Unit)? = null
    var onAutoAdvanceTriggered: (() -> Unit)? = null
    var onShapeSnappedFeedback: ((String) -> Unit)? = null
    var onTargetRectChanged: ((RectBounds) -> Unit)? = null

    private var stabilizer: StrokeStabilizer? = null
    private var activeStroke: Stroke? = null
    private var snappedShape: RecognizedShape? = null
    private var isDrawing = false
    private var isErasing = false
    private var eraserCursorX = 0f
    private var eraserCursorY = 0f

    // Two-finger pinch zoom & pan state inside the Zoom Box
    private var isTwoFingerGesture = false
    private var lastTwoFingerX = 0f
    private var lastTwoFingerY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                if (factor <= 0.01f) return false
                val minW = 28f
                val maxW = (page.widthPt * 0.65f).coerceAtLeast(100f)
                val newW = (targetRect.width / factor).coerceIn(minW, maxW)
                val aspect = if (width > 0 && height > 0) {
                    (height.toFloat() / width.toFloat()).coerceIn(0.32f, 0.95f)
                } else {
                    0.50f
                }
                val newH = (newW * aspect).coerceAtMost(page.heightPt)
                val cx = targetRect.centerX
                val cy = targetRect.centerY
                val left = (cx - newW * 0.5f).coerceIn(0f, max(0f, page.widthPt - newW))
                val top = (cy - newH * 0.5f).coerceIn(0f, max(0f, page.heightPt - newH))
                val updated = RectBounds(left, top, left + newW, top + newH)
                targetRect = updated
                onTargetRectChanged?.invoke(updated)
                return true
            }
        }
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var holdAnchorX = 0f
    private var holdAnchorY = 0f
    private val holdSnapRunnable = Runnable { triggerHoldSnap() }
    private val autoAdvanceRunnable = Runnable { onAutoAdvanceTriggered?.invoke() }

    private val autoAdvanceZonePaint = Paint().apply {
        color = 0x1A2563EB
        style = Paint.Style.FILL
    }
    private val autoAdvanceLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x662563EB
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val autoAdvanceHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x992563EB.toInt()
        textSize = 10.5f * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }

    private fun scaleX(): Float = if (targetRect.width > 0f) width / targetRect.width else 1f
    private fun scaleY(): Float = if (targetRect.height > 0f) height / targetRect.height else 1f
    private fun uniformScale(): Float = minOf(scaleX(), scaleY()).coerceAtLeast(0.5f)

    private fun effectiveEraserRadiusPt(): Float {
        return (eraserRadiusPt / uniformScale()).coerceIn(1.2f, 40f)
    }

    private fun viewToPage(vx: Float, vy: Float): Pair<Float, Float> {
        val s = uniformScale()
        return (targetRect.left + vx / s) to (targetRect.top + vy / s)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = uniformScale()

        canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.scale(s, s)
        canvas.translate(-targetRect.left, -targetRect.top)
        StrokeRenderer.renderPage(
            canvas = canvas,
            page = page,
            pdfBackground = pdfBackground,
            imageProvider = imageProvider,
            guideStyle = writingGuideStyle,
            activeStroke = activeStroke,
            includePaperBackground = true
        )

        // Live zoom-scaled eraser circle indicator inside Zoom Box
        if (isErasing) {
            val r = effectiveEraserRadiusPt()
            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x262563EB
                style = Paint.Style.FILL
            }
            val outerP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3.2f / s
            }
            val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xEE1E293B.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.6f / s
            }
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, fillP)
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, outerP)
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, ringP)
        }
        canvas.restore()

        // Draw subtle Auto-Advance zone on the right 28%
        if (autoAdvanceEnabled) {
            val zoneLeft = width * 0.72f
            canvas.drawRect(zoneLeft, 0f, width.toFloat(), height.toFloat(), autoAdvanceZonePaint)
            canvas.drawLine(zoneLeft, 0f, zoneLeft, height.toFloat(), autoAdvanceLinePaint)
            val labelX = zoneLeft + (width - zoneLeft) * 0.5f
            val labelY = 16f * resources.displayMetrics.density
            canvas.drawText("自動送り→", labelX, labelY, autoAdvanceHintPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Two-finger pinch zoom & pan directly inside the Zoom Box
        if (event.pointerCount >= 2) {
            if (isDrawing || isErasing) {
                cancelActiveStroke()
            }
            isTwoFingerGesture = true
            scaleDetector.onTouchEvent(event)
            val fx = (event.getX(0) + event.getX(1)) * 0.5f
            val fy = (event.getY(0) + event.getY(1)) * 0.5f
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    lastTwoFingerX = fx
                    lastTwoFingerY = fy
                }
                MotionEvent.ACTION_MOVE -> {
                    val s = uniformScale()
                    val dxPage = -(fx - lastTwoFingerX) / s
                    val dyPage = -(fy - lastTwoFingerY) / s
                    lastTwoFingerX = fx
                    lastTwoFingerY = fy
                    val newLeft = (targetRect.left + dxPage).coerceIn(0f, max(0f, page.widthPt - targetRect.width))
                    val newTop = (targetRect.top + dyPage).coerceIn(0f, max(0f, page.heightPt - targetRect.height))
                    val updated = RectBounds(newLeft, newTop, newLeft + targetRect.width, newTop + targetRect.height)
                    targetRect = updated
                    onTargetRectChanged?.invoke(updated)
                }
            }
            return true
        }

        if (isTwoFingerGesture) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                isTwoFingerGesture = false
            }
            return true
        }

        val isStylus = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        val (px, py) = viewToPage(event.x, event.y)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mainHandler.removeCallbacks(autoAdvanceRunnable)
                if (activeTool == ActiveTool.ERASER) {
                    isErasing = true
                    eraserCursorX = px
                    eraserCursorY = py
                    onEraseAt?.invoke(px, py, effectiveEraserRadiusPt(), eraserMode)
                } else {
                    isDrawing = true
                    snappedShape = null
                    val isHighlighter = activeTool == ActiveTool.HIGHLIGHTER
                    val penType = if (isHighlighter) PenType.HIGHLIGHTER else penSettings.penType
                    val color = if (isHighlighter) highlighterSettings.colorArgb else penSettings.colorArgb
                    val baseW = if (isHighlighter) highlighterSettings.widthPt else penSettings.widthPt
                    val alpha = if (isHighlighter) highlighterSettings.alpha else penSettings.alpha

                    stabilizer = StrokeStabilizer(
                        config = stabilizationConfig,
                        penType = penType,
                        baseWidth = baseW,
                        isStylusInput = isStylus && inputMode != InputMode.FINGER
                    )
                    val pts = stabilizer!!.addRawPoint(px, py, event.pressure, event.eventTime)
                    activeStroke = Stroke(
                        penType = penType,
                        colorArgb = color,
                        baseWidth = baseW,
                        alpha = alpha,
                        points = pts,
                        lineStyle = if (penType == PenType.HIGHLIGHTER) com.usefulnote.app.model.StrokeLineStyle.SOLID else penSettings.lineStyle
                    )
                    holdAnchorX = px
                    holdAnchorY = py
                }
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (isErasing) {
                    eraserCursorX = px
                    eraserCursorY = py
                    onEraseAt?.invoke(px, py, effectiveEraserRadiusPt(), eraserMode)
                    invalidate()
                } else if (isDrawing) {
                    val stab = stabilizer ?: return true
                    val stroke = activeStroke ?: return true
                    val snapped = snappedShape
                    if (snapped != null) {
                        val adj = ShapeRecognizer.adjustSnappedShape(snapped, px, py)
                        snappedShape = adj
                        activeStroke = stroke.copy(points = adj.points, isShapeSnapped = true, shapeLabel = adj.kind.labelJa)
                    } else {
                        var pts = stroke.points
                        for (h in 0 until event.historySize) {
                            val (hx, hy) = viewToPage(event.getHistoricalX(0, h), event.getHistoricalY(0, h))
                            pts = stab.addRawPoint(hx, hy, event.getHistoricalPressure(0, h), event.getHistoricalEventTime(h))
                        }
                        pts = stab.addRawPoint(px, py, event.pressure, event.eventTime)
                        activeStroke = stroke.copy(points = pts)

                        if (holdToSnapEnabled && hypot(px - holdAnchorX, py - holdAnchorY) > 4f) {
                            holdAnchorX = px
                            holdAnchorY = py
                            mainHandler.removeCallbacks(holdSnapRunnable)
                            mainHandler.postDelayed(holdSnapRunnable, holdToSnapDelayMs)
                        }
                    }
                    invalidate()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(holdSnapRunnable)
                if (isErasing) {
                    isErasing = false
                    onEraseFinished?.invoke()
                }
                if (isDrawing) {
                    isDrawing = false
                    val stroke = activeStroke
                    if (stroke != null) {
                        val finalStroke = if (snappedShape != null) {
                            stroke
                        } else {
                            stroke.copy(points = stabilizer?.finishStroke() ?: stroke.points)
                        }
                        activeStroke = null
                        stabilizer = null
                        snappedShape = null
                        if (finalStroke.points.isNotEmpty()) {
                            onStrokeCompleted?.invoke(finalStroke)
                            val endViewX = (finalStroke.points.last().x - targetRect.left) * uniformScale()
                            if (autoAdvanceEnabled && endViewX >= width * 0.72f) {
                                mainHandler.postDelayed(autoAdvanceRunnable, 340L)
                            }
                        }
                    }
                }
                invalidate()
            }
        }
        return true
    }

    private fun cancelActiveStroke() {
        mainHandler.removeCallbacks(holdSnapRunnable)
        isDrawing = false
        isErasing = false
        activeStroke = null
        stabilizer = null
        snappedShape = null
        invalidate()
    }

    private fun triggerHoldSnap() {
        if (!isDrawing || snappedShape != null) return
        val stroke = activeStroke ?: return
        val rec = ShapeRecognizer.recognize(stroke.points, stroke.baseWidth) ?: return
        snappedShape = rec
        activeStroke = stroke.copy(points = rec.points, isShapeSnapped = true, shapeLabel = rec.kind.labelJa)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onShapeSnappedFeedback?.invoke(rec.kind.labelJa)
        invalidate()
    }
}

@Composable
fun ZoomWritingBoxPanel(
    page: PageData,
    pdfBackground: Bitmap?,
    imageProvider: (String) -> Bitmap?,
    targetRect: RectBounds,
    activeTool: ActiveTool,
    penSettings: PenSettings,
    highlighterSettings: HighlighterSettings,
    eraserMode: EraserMode,
    eraserRadiusPt: Float,
    inputMode: InputMode,
    stabilizationConfig: StabilizationConfig,
    holdToSnapEnabled: Boolean,
    writingGuideStyle: WritingGuideStyle,
    autoAdvanceEnabled: Boolean,
    zoomLevelLabel: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleAutoAdvance: () -> Unit,
    onCycleZoomLevel: () -> Unit,
    onStepLeft: () -> Unit,
    onStepRight: () -> Unit,
    onNewLine: () -> Unit,
    onClose: () -> Unit,
    onTargetRectChanged: (RectBounds) -> Unit,
    onStrokeCompleted: (Stroke) -> Unit,
    onEraseAt: (Float, Float, Float, EraserMode) -> Unit,
    onEraseFinished: () -> Unit,
    onShapeSnappedFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Resizable panel height, width, AND horizontal left/right slide position
    var panelHeightDp by remember { mutableFloatStateOf(260f) }
    var panelWidthFraction by remember { mutableFloatStateOf(1.0f) }
    var panelHorizontalBias by remember { mutableFloatStateOf(0f) } // -1f = left, 0f = center, +1f = right
    var containerWidthPx by remember { mutableFloatStateOf(1080f) }
    val density = LocalDensity.current

    fun slideHorizontally(dragX: Float) {
        val freeSpace = containerWidthPx * (1f - panelWidthFraction)
        if (freeSpace > 4f) {
            val deltaBias = (dragX * 2f) / freeSpace
            panelHorizontalBias = (panelHorizontalBias + deltaBias).coerceIn(-1f, 1f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { containerWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .navigationBarsPadding(),
        contentAlignment = BiasAlignment(panelHorizontalBias, 1f)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(panelWidthFraction)
                .height(panelHeightDp.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.weight(1f)) {
                    // Draggable top handle bar: drag vertically for height, horizontally for left/right position!
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val deltaDp = with(density) { dragAmount.y.toDp().value }
                                    panelHeightDp = (panelHeightDp - deltaDp).coerceIn(160f, 460f)
                                    slideHorizontally(dragAmount.x)
                                }
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (panelWidthFraction < 0.98f) {
                                Text(
                                    text = "◀",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                            )
                            if (panelWidthFraction < 0.98f) {
                                Text(
                                    text = "▶",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }

                    // Compact Zoom Box control header with ↩ Undo / ↪ Redo + navigation (also horizontally draggable)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, dragAmount ->
                                    change.consume()
                                    slideHorizontally(dragAmount)
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = autoAdvanceEnabled,
                                onClick = onToggleAutoAdvance,
                                label = { Text("自動送り", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.height(28.dp)
                            )
                            FilterChip(
                                selected = false,
                                onClick = onCycleZoomLevel,
                                label = { Text(zoomLevelLabel, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.height(28.dp)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "1つ戻る", modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "1つ進む", modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = onStepLeft, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "左へ", modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = onStepRight, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "右へ", modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = onNewLine, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "改行", modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "閉じる", modifier = Modifier.size(17.dp))
                            }
                        }
                    }

                    // Magnified writing area (supports 2-finger pinch zoom & pan, strictly clipped to bounds)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                            .border(1.dp, Color(0x332563EB))
                    ) {
                        AndroidView(
                            factory = { ctx -> ZoomBoxCanvasView(ctx) },
                            update = { view ->
                                view.page = page
                                view.pdfBackground = pdfBackground
                                view.imageProvider = imageProvider
                                view.targetRect = targetRect
                                view.activeTool = activeTool
                                view.penSettings = penSettings
                                view.highlighterSettings = highlighterSettings
                                view.eraserMode = eraserMode
                                view.eraserRadiusPt = eraserRadiusPt
                                view.inputMode = inputMode
                                view.stabilizationConfig = stabilizationConfig
                                view.holdToSnapEnabled = holdToSnapEnabled
                                view.writingGuideStyle = writingGuideStyle
                                view.autoAdvanceEnabled = autoAdvanceEnabled
                                view.onTargetRectChanged = onTargetRectChanged
                                view.onStrokeCompleted = onStrokeCompleted
                                view.onEraseAt = onEraseAt
                                view.onEraseFinished = onEraseFinished
                                view.onAutoAdvanceTriggered = onStepRight
                                view.onShapeSnappedFeedback = onShapeSnappedFeedback
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Right-edge draggable width resize handle bar
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                val deltaFrac = dragAmount / containerWidthPx.coerceAtLeast(320f)
                                panelWidthFraction = (panelWidthFraction + deltaFrac).coerceIn(0.50f, 1.0f)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}
