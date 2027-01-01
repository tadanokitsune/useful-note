package com.usefulnote.app.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.usefulnote.app.engine.LassoSelection
import com.usefulnote.app.engine.RecognizedShape
import com.usefulnote.app.engine.ShapeRecognizer
import com.usefulnote.app.engine.StrokeRenderer
import com.usefulnote.app.engine.StrokeStabilizer
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.HighlighterSettings
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.LassoMode
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PenSettings
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.WritingGuideStyle
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

interface NoteCanvasCallbacks {
    fun onStrokeCompleted(stroke: Stroke)
    fun onStrokeCompletedWithScale(stroke: Stroke, visualScale: Float) {
        onStrokeCompleted(stroke)
    }
    fun onStrokeUpdated(stroke: Stroke) {}
    fun onEraseAt(pageX: Float, pageY: Float, radiusPt: Float, mode: EraserMode)
    fun onEraseGestureFinished()
    fun onLassoCompleted(polygon: List<Pair<Float, Float>>)
    fun onLassoRectCompleted(rect: RectBounds)
    fun onSelectionMoved(dx: Float, dy: Float)
    fun onSelectionScaled(pivotX: Float, pivotY: Float, scale: Float)
    fun onSelectionScaledXY(pivotX: Float, pivotY: Float, scaleX: Float, scaleY: Float, preserveStrokeWidth: Boolean)
    fun onSelectionRotated(pivotX: Float, pivotY: Float, angleDeg: Float)
    fun onSelectionCleared()
    fun onSelectionViewRectChanged(leftPx: Float, topPx: Float, rightPx: Float, bottomPx: Float) {}
    fun onShapeSnappedFeedback(labelJa: String)
    fun onZoomTargetMoved(newRect: RectBounds)
    fun onTextBoxTap(pageX: Float, pageY: Float)
    fun onTextBoxTapWithView(pageX: Float, pageY: Float, viewX: Float, viewY: Float) {
        onTextBoxTap(pageX, pageY)
    }
    fun onEmptyAreaLongPress(viewX: Float, viewY: Float, pageX: Float, pageY: Float) {}
    fun onTextBoxSelected(textBox: com.usefulnote.app.model.TextBoxItem)
    fun onImageTapped(imageId: String) {}
    fun onHyperlinkTapped(linkTarget: String) {}
    fun onStylusSideButtonClicked(isDoubleTap: Boolean) {}
    fun onPdfTextRegionSelected(region: RectBounds) {}
    fun onMaskTapeCreated(rect: RectBounds)
    fun onMaskTapeToggle(tapeId: String)
    fun onTwoFingerTapUndo()
    fun onThreeFingerTapRedo()
    fun onThreeFingerSwipeLeft() {}
    fun onThreeFingerSwipeRight() {}
}

/**
 * Hardware-accelerated native Android Canvas View with:
 * - Full MotionEvent historical point capture (120Hz/240Hz)
 * - Stylus vs Finger toolType detection & palm rejection
 * - 1-finger draw / 2-finger pinch zoom & pan
 * - Real-time StrokeStabilizer (up to MAX finger stabilization)
 * - Hold-to-snap geometric shapes (line, smooth curve, circle, ellipse, rectangle) with haptic feedback
 * - Interactive Lasso selection polygon + drag-to-move
 * - Movable ZoomWritingBox target frame indicator
 */
class NoteCanvasView(context: Context) : View(context) {

    var allPages: List<PageData> = emptyList()
    var currentPageIndex: Int = 0
    var pageScrollDirection: com.usefulnote.app.model.PageScrollDirection = com.usefulnote.app.model.PageScrollDirection.VERTICAL
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var onSelectPage: ((Int) -> Unit)? = null
    private var suppressNextPageFitReset: Boolean = false
    private val continuousPageGapPt: Float = 24f

    var page: PageData = PageData()
        set(value) {
            val sizeChanged = field.widthPt != value.widthPt || field.heightPt != value.heightPt
            val pageIdChanged = field.id != value.id
            field = value
            val ps = postSnapStroke
            if (ps != null && value.strokes.none { it.id == ps.id }) {
                postSnapStroke = null
                postSnapKind = null
                postSnapVertices = emptyList()
                draggingPostSnapVertexIdx = -1
            }
            if (pageIdChanged) {
                clearHdPdfTile()
            }
            if (suppressNextPageFitReset) {
                suppressNextPageFitReset = false
            } else if (sizeChanged && width > 0 && height > 0) {
                fitPageToView()
            }
            invalidate()
        }

    var pdfBackground: Bitmap? = null
        set(value) {
            field = value
            invalidate()
            scheduleHdPdfTileRender()
        }

    var pdfCropLoader: ((RectBounds, Int, Int) -> Bitmap?)? = null

    private var hdPdfTile: Bitmap? = null
    private var hdPdfTileRect: RectBounds? = null
    private var hdPdfTileScale: Float = 0f
    private var hdPdfTilePageId: String = ""
    private var hdPdfRenderGen: Int = 0
    private val pdfHdExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val hdPdfDebounceRunnable = Runnable { launchHdPdfTileRender() }

    private fun clearHdPdfTile() {
        removeCallbacks(hdPdfDebounceRunnable)
        hdPdfRenderGen++
        hdPdfTile = null
        hdPdfTileRect = null
        hdPdfTileScale = 0f
        hdPdfTilePageId = ""
    }

    private fun scheduleHdPdfTileRender() {
        removeCallbacks(hdPdfDebounceRunnable)
        if (pdfBackground == null || pdfCropLoader == null || page.pdfFileName == null || ((page.rotationDeg % 360) + 360) % 360 != 0) {
            if (hdPdfTile != null) {
                hdPdfTile = null
                hdPdfTileRect = null
            }
            return
        }
        if (zoomScale <= 2.6f) {
            // Base 2.5x PDF bitmap is already 1:1 sharp at this zoom level
            if (hdPdfTile != null) {
                hdPdfTile = null
                hdPdfTileRect = null
            }
            return
        }
        postDelayed(hdPdfDebounceRunnable, 130L)
    }

    private fun launchHdPdfTileRender() {
        val loader = pdfCropLoader ?: return
        val curPage = page
        if (pdfBackground == null || curPage.pdfFileName == null || width <= 16 || height <= 16) return
        if (((curPage.rotationDeg % 360) + 360) % 360 != 0) return
        if (zoomScale <= 2.6f || isTwoFingerGesture || isMomentumActive) return

        val hasCustomBounds = curPage.pdfWidthPt > 0f && curPage.pdfHeightPt > 0f
        val pdfLeft = if (hasCustomBounds) curPage.pdfOffsetX else 0f
        val pdfTop = if (hasCustomBounds) curPage.pdfOffsetY else 0f
        val pdfW = if (hasCustomBounds) curPage.pdfWidthPt else curPage.widthPt
        val pdfH = if (hasCustomBounds) curPage.pdfHeightPt else curPage.heightPt

        // Visible page rect in page-pt coordinates
        val visLeft = ((-panX) / zoomScale).coerceIn(pdfLeft, pdfLeft + pdfW)
        val visTop = ((-panY) / zoomScale).coerceIn(pdfTop, pdfTop + pdfH)
        val visRight = ((width - panX) / zoomScale).coerceIn(pdfLeft, pdfLeft + pdfW)
        val visBottom = ((height - panY) / zoomScale).coerceIn(pdfTop, pdfTop + pdfH)
        if (visRight - visLeft < 8f || visBottom - visTop < 8f) return

        // Skip if existing HD tile already covers visible rect at sufficient resolution
        val existingRect = hdPdfTileRect
        if (hdPdfTile != null && hdPdfTilePageId == curPage.id && existingRect != null &&
            existingRect.left <= visLeft + 1f && existingRect.top <= visTop + 1f &&
            existingRect.right >= visRight - 1f && existingRect.bottom >= visBottom - 1f &&
            hdPdfTileScale >= zoomScale * 0.85f && hdPdfTileScale <= zoomScale * 1.35f
        ) {
            return
        }

        // Add 14% padding around visible rect so small pans stay crisp without re-rendering
        val padX = (visRight - visLeft) * 0.14f
        val padY = (visBottom - visTop) * 0.14f
        val pageCropRect = RectBounds(
            left = (visLeft - padX).coerceIn(pdfLeft, pdfLeft + pdfW),
            top = (visTop - padY).coerceIn(pdfTop, pdfTop + pdfH),
            right = (visRight + padX).coerceIn(pdfLeft, pdfLeft + pdfW),
            bottom = (visBottom + padY).coerceIn(pdfTop, pdfTop + pdfH)
        )
        // Convert to PDF-local coordinates (0..pdfW, 0..pdfH)
        val pdfLocalCrop = RectBounds(
            left = (pageCropRect.left - pdfLeft).coerceAtLeast(0f),
            top = (pageCropRect.top - pdfTop).coerceAtLeast(0f),
            right = (pageCropRect.right - pdfLeft).coerceAtMost(pdfW),
            bottom = (pageCropRect.bottom - pdfTop).coerceAtMost(pdfH)
        )
        val desiredScale = zoomScale
        val rawW = (pageCropRect.width * desiredScale).toInt().coerceAtLeast(64)
        val rawH = (pageCropRect.height * desiredScale).toInt().coerceAtLeast(64)
        val maxSide = 1800
        val clamp = if (max(rawW, rawH) > maxSide) maxSide.toFloat() / max(rawW, rawH).toFloat() else 1f
        val outW = (rawW * clamp).toInt().coerceIn(64, maxSide)
        val outH = (rawH * clamp).toInt().coerceIn(64, maxSide)

        val gen = ++hdPdfRenderGen
        val targetPageId = curPage.id
        pdfHdExecutor.execute {
            val bmp = loader(pdfLocalCrop, outW, outH) ?: return@execute
            post {
                if (gen == hdPdfRenderGen && page.id == targetPageId) {
                    hdPdfTile = bmp
                    hdPdfTileRect = pageCropRect
                    hdPdfTileScale = desiredScale * clamp
                    hdPdfTilePageId = targetPageId
                    invalidate()
                }
            }
        }
    }

    var imageProvider: (String) -> Bitmap? = { null }

    var activeTool: ActiveTool = ActiveTool.PEN
    var shapeToolMode: com.usefulnote.app.model.ShapeToolMode = com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW
    var shapeArrowMode: com.usefulnote.app.model.ShapeArrowMode = com.usefulnote.app.model.ShapeArrowMode.NONE
    var shapeCurvePreset: com.usefulnote.app.model.MathCurvePreset = com.usefulnote.app.model.MathCurvePreset.PARABOLA
    var lassoMode: LassoMode = LassoMode.FREEHAND
    var penSettings: PenSettings = PenSettings()
    var highlighterSettings: HighlighterSettings = HighlighterSettings()
    var eraserMode: EraserMode = EraserMode.STROKE
    var eraserRadiusPt: Float = 12f
    var inputMode: InputMode = InputMode.AUTO
    var stabilizationConfig: StabilizationConfig = StabilizationConfig()
    var holdToSnapEnabled: Boolean = true
    var holdToSnapDelayMs: Long = 450L
    var writingGuideStyle: WritingGuideStyle = WritingGuideStyle.NONE
    var callbacks: NoteCanvasCallbacks? = null
    var hiddenTextBoxId: String? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var onViewportTransformChanged: ((Float, Float, Float) -> Unit)? = null
    private var lastReportedPanX: Float = Float.NaN
    private var lastReportedPanY: Float = Float.NaN
    private var lastReportedZoom: Float = Float.NaN

    var lassoSelection: LassoSelection = LassoSelection()
        set(value) {
            field = value
            selectionDragOffsetX = 0f
            selectionDragOffsetY = 0f
            selectionScale = 1f
            selectionScaleX = 1f
            selectionScaleY = 1f
            activeResizeAxis = ResizeAxis.NONE
            selectionRotationDeg = 0f
            isResizingSelection = false
            isRotatingSelection = false
            invalidate()
        }

    var zoomBoxTargetRect: RectBounds? = null
        set(value) {
            field = value
            invalidate()
        }

    var rulerVisible: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value && rulerCenterX == 0f && rulerCenterY == 0f) {
                    rulerCenterX = page.widthPt * 0.5f
                    rulerCenterY = page.heightPt * 0.45f
                }
                invalidate()
            }
        }

    var fitToScreenVersion: Int = 0
        set(value) {
            if (field != value) {
                field = value
                fitPageToView()
            }
        }

    var isDarkTheme: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isReadOnlyMode: Boolean = false
    var isEyedropperMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (!value) {
                    isEyedropperDragging = false
                    eyedropperSnapshot?.recycle()
                    eyedropperSnapshot = null
                }
                invalidate()
            }
        }
    var onEyedropperColorPicked: ((Int) -> Unit)? = null
    var onSwipePageDelta: ((Int) -> Unit)? = null
    var onZoomScaleChanged: ((Int) -> Unit)? = null

    private var isEyedropperDragging = false
    private var eyedropperViewX = 0f
    private var eyedropperViewY = 0f
    private var eyedropperPreviewColor = 0xFF1A1C20.toInt()
    private var eyedropperSnapshot: Bitmap? = null

    private var readOnlyDownX = 0f
    private var readOnlyDownY = 0f
    private var readOnlyDownTimeMs = 0L

    private val eyedropperFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eyedropperBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val eyedropperOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x990F172A.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private data class LaserPoint(val x: Float, val y: Float, val timeMs: Long)
    private val laserTrail = ArrayList<LaserPoint>()
    private var isLaserActive = false

    // Viewport transform: page coordinates -> view coordinates
    private var zoomScale: Float = 1f
    private var panX: Float = 0f
    private var panY: Float = 0f
    private var hasInitializedFit = false

    // Active drawing state
    private var stabilizer: StrokeStabilizer? = null
    private var activeStroke: Stroke? = null
    private var isDrawing = false
    private var isErasing = false
    private var eraserCursorX = 0f
    private var eraserCursorY = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var straightLineStartX = 0f
    private var straightLineStartY = 0f

    // Ruler state (in page pt)
    private var rulerCenterX = 0f
    private var rulerCenterY = 0f
    private var rulerAngleDeg = 0f
    private val rulerHalfLen = 150f
    private val rulerHalfThickness = 18f
    private var isDraggingRuler = false
    private var isRotatingRuler = false
    private var rulerDragLastX = 0f
    private var rulerDragLastY = 0f
    private var isSnappingToRulerEdge = false

    // Study mask tape drag state
    private var isDraggingTape = false
    private var tapeStartX = 0f
    private var tapeStartY = 0f
    private var tapeEndX = 0f
    private var tapeEndY = 0f

    // Hold-to-snap state
    private val mainHandler = Handler(Looper.getMainLooper())
    private var snappedShape: RecognizedShape? = null
    private var lastMoveTimeMs = 0L
    private var holdAnchorX = 0f
    private var holdAnchorY = 0f
    private val holdSnapRunnable = Runnable { triggerHoldToSnap() }

    // Pen-mode PDF text gesture annotation state
    private var isPdfTextSelecting = false
    private var pdfSelectStartX = 0f
    private var pdfSelectStartY = 0f
    private var pdfSelectEndX = 0f
    private var pdfSelectEndY = 0f

    // Stylus hardware side-button & double-tap state
    var hasStylusDoubleTapAction: Boolean = true
    var hasThreeFingerSwipeAction: Boolean = true
    var fingerRole: com.usefulnote.app.model.FingerRole = com.usefulnote.app.model.FingerRole.SCROLL_ONLY
    var autoFillClosedShapes: Boolean = false
    var isZoomLocked: Boolean = false
        set(value) {
            val changed = field != value
            field = value
            if (value && (changed || width > 0)) {
                lockZoomToWidth()
            }
        }
    private var wasStylusButtonPressed = false
    private var lastStylusButtonClickMs = 0L
    private val stylusSingleClickRunnable = Runnable {
        callbacks?.onStylusSideButtonClicked(isDoubleTap = false)
    }

    // Enhanced Palm Rejection state
    private var lastStylusUpMs = 0L
    private var ignoreRemainingFingersUntilAllUp = false

    // Finger long-press PDF text selection timer (for FingerRole.SCROLL_AND_LONG_PRESS_TEXT)
    private var fingerHoldX = 0f
    private var fingerHoldY = 0f
    private val fingerPdfHoldRunnable = Runnable {
        if (page.pdfFileName != null && !isPdfTextSelecting && !isTwoFingerGesture) {
            isPdfTextSelecting = true
            pdfSelectStartX = fingerHoldX
            pdfSelectStartY = fingerHoldY
            pdfSelectEndX = fingerHoldX
            pdfSelectEndY = fingerHoldY
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    // Empty-area long-press context menu (Paste / Insert Text / Insert Image)
    private var emptyLongPressViewX = 0f
    private var emptyLongPressViewY = 0f
    private var emptyLongPressPageX = 0f
    private var emptyLongPressPageY = 0f
    private var emptyLongPressFired = false
    private val emptyLongPressRunnable = Runnable {
        if (!isTwoFingerGesture && !isDrawing && !isErasing && !isPdfTextSelecting) {
            emptyLongPressFired = true
            isDraggingLassoPolygon = false
            isDraggingLassoRect = false
            lassoPolygon.clear()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            callbacks?.onEmptyAreaLongPress(
                emptyLongPressViewX,
                emptyLongPressViewY,
                emptyLongPressPageX,
                emptyLongPressPageY
            )
            invalidate()
        }
    }

    private fun isPointOnEmptyCanvas(px: Float, py: Float): Boolean {
        val hitText = page.textBoxes.any { it.tightTextBounds().expanded(8f).contains(px, py) }
        if (hitText) return false
        val hitImg = page.images.any { it.bounds().expanded(6f).contains(px, py) }
        if (hitImg) return false
        val hitTape = page.maskTapes.any { it.bounds().expanded(6f).contains(px, py) }
        if (hitTape) return false
        return true
    }

    // Post-snap shape vertex fine-tuning state
    private var postSnapStroke: Stroke? = null
    private var postSnapKind: com.usefulnote.app.engine.RecognizedShapeKind? = null
    private var postSnapVertices: List<Pair<Float, Float>> = emptyList()
    private var draggingPostSnapVertexIdx: Int = -1

    private fun lockZoomToWidth() {
        if (width <= 0 || page.widthPt <= 0f) return
        val pad = 12f
        val fitW = ((width - pad * 2f) / page.widthPt).coerceIn(0.3f, 8.0f)
        zoomScale = fitW
        panX = (width - page.widthPt * zoomScale) * 0.5f
        onZoomScaleChanged?.invoke((zoomScale * 100f).toInt())
        invalidate()
    }

    // Lasso state
    private val lassoPolygon = mutableListOf<Pair<Float, Float>>()
    private var isDraggingLassoPolygon = false
    private var isDraggingLassoRect = false
    private var lassoRectStartX = 0f
    private var lassoRectStartY = 0f
    private var lassoRectEndX = 0f
    private var lassoRectEndY = 0f
    private var isDraggingSelection = false
    private var isResizingSelection = false
    private var isRotatingSelection = false
    private var selectionDragStartX = 0f
    private var selectionDragStartY = 0f
    private var selectionDragOffsetX = 0f
    private var selectionDragOffsetY = 0f

    private data class AlignmentGuideLine(
        val isVertical: Boolean,
        val pos: Float,
        val start: Float,
        val end: Float
    )
    private var activeAlignmentGuides: List<AlignmentGuideLine> = emptyList()
    private val alignmentGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEF4444.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    private fun computeAlignmentSnap(
        movingRect: RectBounds,
        excludeImageIds: Set<String>,
        excludeTextBoxIds: Set<String>
    ): Triple<Float, Float, List<AlignmentGuideLine>> {
        val density = resources.displayMetrics.density
        val threshold = (6.5f * density / zoomScale.coerceAtLeast(0.25f)).coerceIn(2.5f, 10f)
        val xTargets = mutableListOf(Triple(page.widthPt * 0.5f, 0f, page.heightPt))
        val yTargets = mutableListOf(Triple(page.heightPt * 0.5f, 0f, page.widthPt))

        for (img in page.images) {
            if (img.id in excludeImageIds) continue
            val r = img.bounds()
            val cx = (r.left + r.right) * 0.5f
            val cy = (r.top + r.bottom) * 0.5f
            xTargets.add(Triple(r.left, r.top, r.bottom))
            xTargets.add(Triple(cx, r.top, r.bottom))
            xTargets.add(Triple(r.right, r.top, r.bottom))
            yTargets.add(Triple(r.top, r.left, r.right))
            yTargets.add(Triple(cy, r.left, r.right))
            yTargets.add(Triple(r.bottom, r.left, r.right))
        }
        for (tb in page.textBoxes) {
            if (tb.id in excludeTextBoxIds) continue
            val r = tb.bounds()
            val cx = (r.left + r.right) * 0.5f
            val cy = (r.top + r.bottom) * 0.5f
            xTargets.add(Triple(r.left, r.top, r.bottom))
            xTargets.add(Triple(cx, r.top, r.bottom))
            xTargets.add(Triple(r.right, r.top, r.bottom))
            yTargets.add(Triple(r.top, r.left, r.right))
            yTargets.add(Triple(cy, r.left, r.right))
            yTargets.add(Triple(r.bottom, r.left, r.right))
        }

        val mXs = floatArrayOf(movingRect.left, (movingRect.left + movingRect.right) * 0.5f, movingRect.right)
        val mYs = floatArrayOf(movingRect.top, (movingRect.top + movingRect.bottom) * 0.5f, movingRect.bottom)

        var bestDx = 0f
        var bestDistX = threshold + 0.001f
        var bestXLine: AlignmentGuideLine? = null
        for (mx in mXs) {
            for ((pos, y1, y2) in xTargets) {
                val d = kotlin.math.abs(pos - mx)
                if (d < bestDistX) {
                    bestDistX = d
                    bestDx = pos - mx
                    bestXLine = AlignmentGuideLine(
                        isVertical = true,
                        pos = pos,
                        start = max(0f, min(movingRect.top, y1) - 12f),
                        end = min(page.heightPt, max(movingRect.bottom, y2) + 12f)
                    )
                }
            }
        }

        var bestDy = 0f
        var bestDistY = threshold + 0.001f
        var bestYLine: AlignmentGuideLine? = null
        for (my in mYs) {
            for ((pos, x1, x2) in yTargets) {
                val d = kotlin.math.abs(pos - my)
                if (d < bestDistY) {
                    bestDistY = d
                    bestDy = pos - my
                    bestYLine = AlignmentGuideLine(
                        isVertical = false,
                        pos = pos,
                        start = max(0f, min(movingRect.left, x1) - 12f),
                        end = min(page.widthPt, max(movingRect.right, x2) + 12f)
                    )
                }
            }
        }

        val guides = mutableListOf<AlignmentGuideLine>()
        bestXLine?.let { guides.add(it) }
        bestYLine?.let { guides.add(it) }
        return Triple(bestDx, bestDy, guides)
    }

    private var lastReportedSelL = -9999f
    private var lastReportedSelT = -9999f
    private var lastReportedSelR = -9999f
    private var lastReportedSelB = -9999f
    private enum class ResizeAxis { NONE, UNIFORM, LEFT, RIGHT, TOP, BOTTOM }

    private var selectionScale = 1f
    private var selectionScaleX = 1f
    private var selectionScaleY = 1f
    private var activeResizeAxis = ResizeAxis.NONE
    private var resizeOrigWidth = 1f
    private var resizeOrigHeight = 1f
    private var selectionRotationDeg = 0f
    private var rotateStartAngleDeg = 0f
    private var selectionPivotX = 0f
    private var selectionPivotY = 0f
    private var resizeStartDist = 1f

    // Tap-on-text-characters candidate when using non-TEXT tools (PEN, HIGHLIGHTER, HAND)
    private var tapCandidateTextBox: com.usefulnote.app.model.TextBoxItem? = null
    private var tapDownViewX = 0f
    private var tapDownViewY = 0f
    private var tapDownTimeMs = 0L

    private fun isRectangleOnlySelection(): Boolean {
        if (lassoSelection.isEmpty) return false
        if (lassoSelection.imageIds.isNotEmpty() || lassoSelection.textBoxIds.isNotEmpty()) return false
        if (lassoSelection.strokeIds.isEmpty()) return false
        val selectedStrokes = page.strokes.filter { it.id in lassoSelection.strokeIds }
        return selectedStrokes.isNotEmpty() && selectedStrokes.all { it.isRectangleStroke() }
    }

    // Zoom target box drag & width resize state
    private var isDraggingZoomTarget = false
    private var isResizingZoomTargetWidth = false
    private var isResizingZoomTargetCorner = false
    private var zoomDragLastX = 0f
    private var zoomDragLastY = 0f

    // Two/three-finger pan/zoom & tap/swipe gesture state
    private var isTwoFingerGesture = false
    private var multiTouchStartMs = 0L
    private var multiTouchMaxPointers = 0
    private var multiTouchMovedDist = 0f
    private var didPinchInMultiTouch = false
    private var multiTouchStartFocusX = 0f
    private var multiTouchStartFocusY = 0f
    private var multiTouchStartPanX = 0f
    private var multiTouchStartPanY = 0f
    private var multiTouchStartZoom = 1f
    private var lockedPanForThreeFinger = false
    private var lastPanFocusX = 0f
    private var lastPanFocusY = 0f
    private var stylusSeenRecently = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                if (kotlin.math.abs(factor - 1f) > 0.015f) {
                    didPinchInMultiTouch = true
                    multiTouchMovedDist += 40f
                }
                val newScale = (zoomScale * factor).coerceIn(minZoomScale(), maxZoomScale())
                val ratio = newScale / zoomScale
                val fx = detector.focusX
                val fy = detector.focusY
                panX = fx - (fx - panX) * ratio
                panY = fy - (fy - panY) * ratio
                zoomScale = newScale
                clampPan()
                notifyZoomPercent()
                invalidate()
                return true
            }
        }
    )

    private var fitBaselineScale: Float = 1f

    private fun notifyZoomPercent() {
        val base = fitBaselineScale.coerceAtLeast(0.1f)
        val pct = ((zoomScale / base) * 100f).toInt().coerceIn(25, 1600)
        onZoomScaleChanged?.invoke(pct)
    }

    private val pageShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22000000
        style = Paint.Style.FILL
    }
    private val pageBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    }
    private val lassoFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1A2563EB
        style = Paint.Style.FILL
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private val handleAccentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.FILL
    }
    private val scaleBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDD1E293B.toInt()
        style = Paint.Style.FILL
    }
    private val scaleBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
    }
    private val zoomTargetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
    }
    private val zoomTargetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x162563EB
        style = Paint.Style.FILL
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!hasInitializedFit && w > 0 && h > 0) {
            fitPageToView()
            hasInitializedFit = true
        }
    }

    private class PageTileEntry(
        val bitmap: Bitmap,
        val contentKey: Int,
        val renderScale: Float,
        var lastUsedMs: Long
    )

    private val pageTileCache = mutableMapOf<String, PageTileEntry>()
    private val pageTilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pageTileDstRect = RectF()

    private fun computePageTileKey(
        pData: PageData,
        isCurrent: Boolean,
        pdfBgHash: Int,
        guide: WritingGuideStyle
    ): Int {
        var h = pData.id.hashCode()
        h = 31 * h + pData.widthPt.toBits()
        h = 31 * h + pData.heightPt.toBits()
        h = 31 * h + pData.template.ordinal
        h = 31 * h + pData.backgroundColor.ordinal
        h = 31 * h + pdfBgHash
        h = 31 * h + guide.ordinal
        h = 31 * h + pData.strokes.size
        for (s in pData.strokes) {
            h = 31 * h + s.id.hashCode()
            h = 31 * h + s.colorArgb
            h = 31 * h + s.baseWidth.toBits()
            h = 31 * h + s.points.size
            s.points.firstOrNull()?.let { f -> h = 31 * h + (f.x * 10f).toInt() + (f.y * 10f).toInt() }
            s.points.lastOrNull()?.let { l -> h = 31 * h + (l.x * 10f).toInt() + (l.y * 10f).toInt() }
        }
        h = 31 * h + pData.images.size
        for (img in pData.images) {
            h = 31 * h + img.id.hashCode()
            h = 31 * h + (img.x * 10f).toInt() + (img.y * 10f).toInt() + (img.width * 10f).toInt()
        }
        h = 31 * h + pData.textBoxes.size
        for (tb in pData.textBoxes) {
            h = 31 * h + tb.id.hashCode()
            h = 31 * h + tb.text.hashCode()
            h = 31 * h + (tb.x * 10f).toInt() + (tb.y * 10f).toInt() + (tb.width * 10f).toInt()
            h = 31 * h + tb.colorArgb + tb.spans.size
        }
        h = 31 * h + pData.maskTapes.size
        for (mt in pData.maskTapes) {
            h = 31 * h + mt.id.hashCode() + (if (mt.isRevealed) 1 else 0)
        }
        if (isCurrent) {
            h = 31 * h + lassoSelection.strokeIds.size + lassoSelection.imageIds.size * 7 + lassoSelection.textBoxIds.size * 13
            h = 31 * h + (hiddenTextBoxId?.hashCode() ?: 0)
        }
        return h
    }

    // Inertial momentum scrolling state
    private var momentumVx = 0f
    private var momentumVy = 0f
    private var lastMomentumFrameNs = 0L
    private var panVelX = 0f
    private var panVelY = 0f
    private var lastPanTimeNs = 0L
    private var isMomentumActive = false

    /**
     * Preserves generous overscroll so edge-writing is comfortable,
     * while guaranteeing the page (or continuous multi-page strip) can never completely leave the screen.
     */
    private fun clampPan() {
        if (width <= 20 || height <= 20) return
        val layouts = computeContinuousPageLayouts()
        var minPageX = 0f
        var minPageY = 0f
        var maxPageX = page.widthPt
        var maxPageY = page.heightPt
        if (layouts.isNotEmpty()) {
            minPageX = layouts.minOf { it.dx }
            minPageY = layouts.minOf { it.dy }
            maxPageX = layouts.maxOf { it.dx + it.pageData.widthPt }
            maxPageY = layouts.maxOf { it.dy + it.pageData.heightPt }
        }
        val density = resources.displayMetrics.density
        val contentW = (maxPageX - minPageX) * zoomScale
        val contentH = (maxPageY - minPageY) * zoomScale
        val minVisibleX = min(120f * density, min(contentW, width.toFloat()) * 0.25f)
        val minVisibleY = min(120f * density, min(contentH, height.toFloat()) * 0.25f)

        val minPanX = minVisibleX - maxPageX * zoomScale
        val maxPanX = width - minVisibleX - minPageX * zoomScale
        val minPanY = minVisibleY - maxPageY * zoomScale
        val maxPanY = height - minVisibleY - minPageY * zoomScale

        val clampedX = panX.coerceIn(minPanX, maxPanX)
        val clampedY = panY.coerceIn(minPanY, maxPanY)
        if (clampedX != panX) {
            panX = clampedX
            momentumVx = 0f
        }
        if (clampedY != panY) {
            panY = clampedY
            momentumVy = 0f
        }
    }

    private val momentumRunnable = object : Runnable {
        override fun run() {
            if (!isMomentumActive) return
            val now = System.nanoTime()
            val dt = ((now - lastMomentumFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastMomentumFrameNs = now
            if (!isZoomLocked) {
                panX += momentumVx * dt
            }
            panY += momentumVy * dt
            clampPan()
            val decay = Math.pow(0.92, (dt * 60f).toDouble()).toFloat()
            momentumVx *= decay
            momentumVy *= decay
            checkContinuousScrollPageSwitch()
            invalidate()
            if (hypot(momentumVx, momentumVy) < 22f) {
                stopMomentumScroll()
            } else {
                postOnAnimation(this)
            }
        }
    }

    private fun stopMomentumScroll() {
        val wasActive = isMomentumActive
        isMomentumActive = false
        momentumVx = 0f
        momentumVy = 0f
        removeCallbacks(momentumRunnable)
        if (wasActive) scheduleHdPdfTileRender()
    }

    private fun startMomentumScroll(vx: Float, vy: Float) {
        val speed = hypot(vx, vy)
        if (speed < 110f) {
            stopMomentumScroll()
            scheduleHdPdfTileRender()
            return
        }
        val maxSpeed = 5200f
        val scale = if (speed > maxSpeed) maxSpeed / speed else 1f
        momentumVx = vx * scale
        momentumVy = vy * scale
        lastMomentumFrameNs = System.nanoTime()
        if (!isMomentumActive) {
            isMomentumActive = true
            postOnAnimation(momentumRunnable)
        }
    }

    override fun onDetachedFromWindow() {
        stopMomentumScroll()
        clearHdPdfTile()
        pageTileCache.values.forEach { it.bitmap.recycle() }
        pageTileCache.clear()
        super.onDetachedFromWindow()
    }

    fun fitPageToView() {
        stopMomentumScroll()
        if (width <= 0 || height <= 0) return
        val pad = 28f
        val scaleX = (width - pad * 2f) / page.widthPt
        val scaleY = (height - pad * 2f) / page.heightPt
        zoomScale = min(scaleX, scaleY).coerceIn(0.25f, 4.0f)
        fitBaselineScale = zoomScale
        panX = (width - page.widthPt * zoomScale) * 0.5f
        panY = (height - page.heightPt * zoomScale) * 0.5f
        notifyZoomPercent()
        invalidate()
    }

    private fun minZoomScale(): Float {
        if (width <= 0 || height <= 0) return 0.3f
        val fit = min((width - 40f) / page.widthPt, (height - 40f) / page.heightPt)
        return (fit * 0.7f).coerceAtLeast(0.2f)
    }

    private fun maxZoomScale(): Float {
        return max(fitBaselineScale * 6.0f, 12.0f)
    }

    private fun viewToPage(vx: Float, vy: Float): Pair<Float, Float> {
        return ((vx - panX) / zoomScale) to ((vy - panY) / zoomScale)
    }

    private data class ContinuousPageLayout(
        val index: Int,
        val pageData: PageData,
        val dx: Float,
        val dy: Float
    )

    private val pageBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF64748B.toInt()
        textSize = 11f
    }

    private fun computeContinuousPageLayouts(): List<ContinuousPageLayout> {
        val pages = allPages
        val activeIdx = currentPageIndex
        if (pageScrollDirection == com.usefulnote.app.model.PageScrollDirection.SINGLE ||
            pages.size <= 1 || activeIdx !in pages.indices
        ) {
            return listOf(ContinuousPageLayout(activeIdx.coerceAtLeast(0), page, 0f, 0f))
        }
        val active = pages[activeIdx]
        val arr = arrayOfNulls<ContinuousPageLayout>(pages.size)
        arr[activeIdx] = ContinuousPageLayout(activeIdx, page, 0f, 0f)
        if (pageScrollDirection == com.usefulnote.app.model.PageScrollDirection.VERTICAL) {
            var curY = 0f
            for (i in activeIdx - 1 downTo 0) {
                val p = pages[i]
                curY -= continuousPageGapPt + p.heightPt
                val dx = (active.widthPt - p.widthPt) * 0.5f
                arr[i] = ContinuousPageLayout(i, p, dx, curY)
            }
            curY = active.heightPt
            for (i in activeIdx + 1 until pages.size) {
                val p = pages[i]
                curY += continuousPageGapPt
                val dx = (active.widthPt - p.widthPt) * 0.5f
                arr[i] = ContinuousPageLayout(i, p, dx, curY)
                curY += p.heightPt
            }
        } else {
            var curX = 0f
            for (i in activeIdx - 1 downTo 0) {
                val p = pages[i]
                curX -= continuousPageGapPt + p.widthPt
                val dy = (active.heightPt - p.heightPt) * 0.5f
                arr[i] = ContinuousPageLayout(i, p, curX, dy)
            }
            curX = active.widthPt
            for (i in activeIdx + 1 until pages.size) {
                val p = pages[i]
                curX += continuousPageGapPt
                val dy = (active.heightPt - p.heightPt) * 0.5f
                arr[i] = ContinuousPageLayout(i, p, curX, dy)
                curX += p.widthPt
            }
        }
        return arr.filterNotNull()
    }

    private fun switchToContinuousPage(targetIndex: Int, dx: Float, dy: Float) {
        if (targetIndex == currentPageIndex || targetIndex !in allPages.indices) return
        suppressNextPageFitReset = true
        panX += dx * zoomScale
        panY += dy * zoomScale
        currentPageIndex = targetIndex
        page = allPages[targetIndex]
        onSelectPage?.invoke(targetIndex)
    }

    private fun checkContinuousScrollPageSwitch() {
        if (pageScrollDirection == com.usefulnote.app.model.PageScrollDirection.SINGLE || allPages.size <= 1) return
        val layouts = computeContinuousPageLayouts()
        val (cx, cy) = viewToPage(width * 0.5f, height * 0.5f)
        val halfGap = continuousPageGapPt * 0.5f
        val hit = layouts.firstOrNull { item ->
            if (pageScrollDirection == com.usefulnote.app.model.PageScrollDirection.VERTICAL) {
                cy >= item.dy - halfGap && cy <= item.dy + item.pageData.heightPt + halfGap
            } else {
                cx >= item.dx - halfGap && cx <= item.dx + item.pageData.widthPt + halfGap
            }
        }
        if (hit != null && hit.index != currentPageIndex) {
            switchToContinuousPage(hit.index, hit.dx, hit.dy)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(if (isDarkTheme) 0xFF0F172A.toInt() else 0xFFE8ECF2.toInt())

        canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(zoomScale, zoomScale)

        val shadowOff = 4f / zoomScale
        pageBorderPaint.strokeWidth = 1f / zoomScale
        val layouts = computeContinuousPageLayouts()
        val visLeft = -40f
        val visTop = -40f
        val visRight = width + 40f
        val visBottom = height + 40f

        val isInteractiveSelMutation =
            selectionDragOffsetX != 0f || selectionDragOffsetY != 0f ||
                selectionScale != 1f || selectionScaleX != 1f || selectionScaleY != 1f ||
                selectionRotationDeg != 0f

        for (item in layouts) {
            val pData = item.pageData
            val sl = panX + item.dx * zoomScale
            val st = panY + item.dy * zoomScale
            val sr = sl + pData.widthPt * zoomScale
            val sb = st + pData.heightPt * zoomScale
            if (sr < visLeft || sl > visRight || sb < visTop || st > visBottom) continue

            val isCurrent = item.index == currentPageIndex || layouts.size == 1
            canvas.save()
            canvas.translate(item.dx, item.dy)

            canvas.drawRect(
                shadowOff,
                shadowOff,
                pData.widthPt + shadowOff,
                pData.heightPt + shadowOff,
                pageShadowPaint
            )

            canvas.save()
            canvas.clipRect(0f, 0f, pData.widthPt, pData.heightPt)
            val maxDim = max(pData.widthPt, pData.heightPt).coerceAtLeast(1f)
            val desiredScale = zoomScale.coerceAtLeast(0.5f)
            val desiredPx = maxDim * desiredScale
            val canUseNativeTile = desiredPx <= 2560f
            val curPdfBg = if (isCurrent) pdfBackground else null
            val contentKey = computePageTileKey(
                pData = pData,
                isCurrent = isCurrent,
                pdfBgHash = curPdfBg?.hashCode() ?: 0,
                guide = if (isCurrent) writingGuideStyle else WritingGuideStyle.NONE
            )

            // Evict stale or recycled tile immediately if page contents changed (prevents erased strokes ghosting or recycled bitmap crash!)
            val rawExisting = pageTileCache[pData.id]
            val existingTile = if (rawExisting != null && !rawExisting.bitmap.isRecycled && rawExisting.contentKey == contentKey) {
                rawExisting
            } else {
                if (rawExisting != null && !rawExisting.bitmap.isRecycled) rawExisting.bitmap.recycle()
                pageTileCache.remove(pData.id)
                null
            }

            // Never stretch a low-res tile >1.35x during zoom — fall back to crisp culled vector rendering!
            val isTileSharpEnoughForGesture = existingTile != null && desiredScale <= existingTile.renderScale * 1.35f
            val useGestureFastTile = (isTwoFingerGesture || isMomentumActive) && isTileSharpEnoughForGesture
            val useTileCache = !(isCurrent && isInteractiveSelMutation) && width > 16 && height > 16 && (canUseNativeTile || useGestureFastTile)
            if (useTileCache) {
                val targetScale = desiredScale.coerceAtMost(2560f / maxDim)
                val tileBmp: Bitmap = if (useGestureFastTile && existingTile != null) {
                    existingTile.lastUsedMs = android.os.SystemClock.uptimeMillis()
                    existingTile.bitmap
                } else if (existingTile != null &&
                    kotlin.math.abs(existingTile.renderScale - targetScale) / existingTile.renderScale.coerceAtLeast(0.1f) <= 0.10f
                ) {
                    existingTile.lastUsedMs = android.os.SystemClock.uptimeMillis()
                    existingTile.bitmap
                } else {
                    val bw = (pData.widthPt * targetScale).toInt().coerceIn(32, 2560)
                    val bh = (pData.heightPt * targetScale).toInt().coerceIn(32, 2560)
                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val bCanvas = Canvas(bmp)
                    bCanvas.scale(bw / pData.widthPt.coerceAtLeast(1f), bh / pData.heightPt.coerceAtLeast(1f))
                    StrokeRenderer.renderPage(
                        canvas = bCanvas,
                        page = pData,
                        pdfBackground = curPdfBg,
                        imageProvider = imageProvider,
                        guideStyle = if (isCurrent) writingGuideStyle else WritingGuideStyle.NONE,
                        activeStroke = null,
                        selectedStrokeIds = if (isCurrent) lassoSelection.strokeIds else emptySet(),
                        selectedImageIds = if (isCurrent) lassoSelection.imageIds else emptySet(),
                        selectedTextBoxIds = if (isCurrent) lassoSelection.textBoxIds else emptySet(),
                        includePaperBackground = true,
                        hiddenTextBoxId = if (isCurrent) hiddenTextBoxId else null
                    )
                    existingTile?.bitmap?.recycle()
                    pageTileCache[pData.id] = PageTileEntry(bmp, contentKey, targetScale, android.os.SystemClock.uptimeMillis())
                    if (pageTileCache.size > 3) {
                        val oldest = pageTileCache.entries.minByOrNull { it.value.lastUsedMs }
                        if (oldest != null && oldest.key != pData.id) {
                            oldest.value.bitmap.recycle()
                            pageTileCache.remove(oldest.key)
                        }
                    }
                    bmp
                }
                pageTileDstRect.set(0f, 0f, pData.widthPt, pData.heightPt)
                canvas.drawBitmap(tileBmp, null, pageTileDstRect, pageTilePaint)
                if (isCurrent) {
                    activeStroke?.let { StrokeRenderer.drawStroke(canvas, it) }
                }
            } else {
                if (isCurrent && isInteractiveSelMutation) {
                    pageTileCache.remove(pData.id)?.bitmap?.recycle()
                }
                val curHdTile = if (isCurrent && hdPdfTilePageId == pData.id) hdPdfTile else null
                val curHdRect = if (curHdTile != null) hdPdfTileRect else null
                if (isCurrent && pdfBackground != null && zoomScale > 2.6f && !isTwoFingerGesture && !isMomentumActive) {
                    scheduleHdPdfTileRender()
                }
                StrokeRenderer.renderPage(
                    canvas = canvas,
                    page = pData,
                    pdfBackground = if (isCurrent) pdfBackground else null,
                    imageProvider = imageProvider,
                    guideStyle = if (isCurrent) writingGuideStyle else WritingGuideStyle.NONE,
                    activeStroke = if (isCurrent) activeStroke else null,
                    selectedStrokeIds = if (isCurrent) lassoSelection.strokeIds else emptySet(),
                    selectedImageIds = if (isCurrent) lassoSelection.imageIds else emptySet(),
                    selectedTextBoxIds = if (isCurrent) lassoSelection.textBoxIds else emptySet(),
                    selectionOffsetX = if (isCurrent) selectionDragOffsetX else 0f,
                    selectionOffsetY = if (isCurrent) selectionDragOffsetY else 0f,
                    selectionScale = if (isCurrent) selectionScale else 1f,
                    selectionScaleX = if (isCurrent) selectionScaleX else 1f,
                    selectionScaleY = if (isCurrent) selectionScaleY else 1f,
                    selectionRotationDeg = if (isCurrent) selectionRotationDeg else 0f,
                    selectionPivotX = if (isCurrent) selectionPivotX else 0f,
                    selectionPivotY = if (isCurrent) selectionPivotY else 0f,
                    includePaperBackground = true,
                    hiddenTextBoxId = if (isCurrent) hiddenTextBoxId else null,
                    pdfHdTile = curHdTile,
                    pdfHdTileRect = curHdRect
                )
            }
            canvas.restore()

            canvas.drawRect(0f, 0f, pData.widthPt, pData.heightPt, pageBorderPaint)
            if (!isCurrent && pageScrollDirection != com.usefulnote.app.model.PageScrollDirection.SINGLE) {
                pageBadgePaint.textSize = (11f / zoomScale.coerceAtLeast(0.5f)).coerceIn(9f, 18f)
                canvas.drawText("P.${item.index + 1}", 10f, 16f, pageBadgePaint)
            }
            canvas.restore()
        }

        if (lastReportedPanX != panX || lastReportedPanY != panY || lastReportedZoom != zoomScale) {
            lastReportedPanX = panX
            lastReportedPanY = panY
            lastReportedZoom = zoomScale
            onViewportTransformChanged?.invoke(panX, panY, zoomScale)
        }

        // Live mask tape drag preview
        if (isDraggingTape) {
            val l = min(tapeStartX, tapeEndX)
            val r = max(tapeStartX, tapeEndX)
            val midY = (tapeStartY + tapeEndY) * 0.5f
            val h = max(18f, kotlin.math.abs(tapeEndY - tapeStartY))
            val previewRect = RectF(l, midY - h * 0.5f, r, midY + h * 0.5f)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAAEF4444.toInt()
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(previewRect, 3f, 3f, tp)
        }

        // Live PDF text gesture selection highlight
        if (isPdfTextSelecting) {
            val l = min(pdfSelectStartX, pdfSelectEndX)
            val r = max(pdfSelectStartX, pdfSelectEndX)
            val t = min(pdfSelectStartY, pdfSelectEndY) - 8f
            val b = max(pdfSelectStartY, pdfSelectEndY) + 8f
            val selRect = RectF(l, t, max(r, l + 16f), max(b, t + 16f))
            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x443B82F6
                style = Paint.Style.FILL
            }
            val borderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCC2563EB.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.6f / zoomScale
            }
            canvas.drawRoundRect(selRect, 4f, 4f, fillP)
            canvas.drawRoundRect(selRect, 4f, 4f, borderP)
        }

        // Post-snap shape vertex fine-tuning handles
        if (postSnapStroke != null && postSnapVertices.isNotEmpty()) {
            val rOuter = 8.5f / zoomScale
            val rInner = 5.5f / zoomScale
            val outerP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                style = Paint.Style.FILL
            }
            val innerP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2563EB.toInt()
                style = Paint.Style.FILL
            }
            val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2563EB.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.6f / zoomScale
            }
            postSnapVertices.forEach { (vx, vy) ->
                canvas.drawCircle(vx, vy, rOuter, outerP)
                canvas.drawCircle(vx, vy, rOuter, ringP)
                canvas.drawCircle(vx, vy, rInner, innerP)
            }
        }

        // Active lasso polygon or rectangle preview
        if (lassoPolygon.size >= 2) {
            val lp = Path()
            lp.moveTo(lassoPolygon[0].first, lassoPolygon[0].second)
            for (i in 1 until lassoPolygon.size) {
                lp.lineTo(lassoPolygon[i].first, lassoPolygon[i].second)
            }
            lassoPaint.strokeWidth = 2f / zoomScale
            canvas.drawPath(lp, lassoFillPaint)
            canvas.drawPath(lp, lassoPaint)
        } else if (isDraggingLassoRect) {
            val r = RectF(
                min(lassoRectStartX, lassoRectEndX),
                min(lassoRectStartY, lassoRectEndY),
                max(lassoRectStartX, lassoRectEndX),
                max(lassoRectStartY, lassoRectEndY)
            )
            lassoPaint.strokeWidth = 2f / zoomScale
            canvas.drawRect(r, lassoFillPaint)
            canvas.drawRect(r, lassoPaint)
        }

        // Current lasso selection bounding box + 4 corner resize handles (+ 4 edge handles for rectangle-only) + top rotation handle
        lassoSelection.bounds?.let { b ->
            val rect = if (isResizingSelection) {
                RectF(
                    selectionPivotX + (b.left - selectionPivotX) * selectionScaleX,
                    selectionPivotY + (b.top - selectionPivotY) * selectionScaleY,
                    selectionPivotX + (b.right - selectionPivotX) * selectionScaleX,
                    selectionPivotY + (b.bottom - selectionPivotY) * selectionScaleY
                )
            } else {
                RectF(
                    b.left + selectionDragOffsetX,
                    b.top + selectionDragOffsetY,
                    b.right + selectionDragOffsetX,
                    b.bottom + selectionDragOffsetY
                )
            }
            val vl = rect.left * zoomScale + panX
            val vt = rect.top * zoomScale + panY
            val vr = rect.right * zoomScale + panX
            val vb = rect.bottom * zoomScale + panY
            if (kotlin.math.abs(vl - lastReportedSelL) > 2f ||
                kotlin.math.abs(vt - lastReportedSelT) > 2f ||
                kotlin.math.abs(vr - lastReportedSelR) > 2f ||
                kotlin.math.abs(vb - lastReportedSelB) > 2f
            ) {
                lastReportedSelL = vl
                lastReportedSelT = vt
                lastReportedSelR = vr
                lastReportedSelB = vb
                post { callbacks?.onSelectionViewRectChanged(vl, vt, vr, vb) }
            }
            if (activeAlignmentGuides.isNotEmpty()) {
                val density = resources.displayMetrics.density
                alignmentGuidePaint.strokeWidth = (1.3f * density / zoomScale.coerceAtLeast(0.25f))
                alignmentGuidePaint.pathEffect = DashPathEffect(
                    floatArrayOf(5f * density / zoomScale, 3f * density / zoomScale),
                    0f
                )
                for (g in activeAlignmentGuides) {
                    if (g.isVertical) {
                        canvas.drawLine(g.pos, g.start, g.pos, g.end, alignmentGuidePaint)
                    } else {
                        canvas.drawLine(g.start, g.pos, g.end, g.pos, alignmentGuidePaint)
                    }
                }
            }
            canvas.save()
            if (isRotatingSelection) {
                canvas.rotate(selectionRotationDeg, selectionPivotX, selectionPivotY)
            }
            lassoPaint.strokeWidth = 1.8f / zoomScale
            canvas.drawRect(rect, lassoFillPaint)
            canvas.drawRect(rect, lassoPaint)

            val handleR = (8.5f / zoomScale).coerceIn(3f, 16f)
            handleStrokePaint.strokeWidth = 2f / zoomScale
            val corners = listOf(
                rect.left to rect.top,
                rect.right to rect.top,
                rect.left to rect.bottom,
                rect.right to rect.bottom
            )
            corners.forEachIndexed { idx, (cx, cy) ->
                if (idx == 3) {
                    canvas.drawCircle(cx, cy, handleR * 1.15f, handleAccentFillPaint)
                    canvas.drawCircle(cx, cy, handleR * 0.52f, handleFillPaint)
                } else {
                    canvas.drawCircle(cx, cy, handleR, handleFillPaint)
                    canvas.drawCircle(cx, cy, handleR, handleStrokePaint)
                }
            }

            // 4 edge midpoint pill handles ONLY when selection consists exclusively of rectangle(s) (incl. double-rect)
            if (isRectangleOnlySelection()) {
                val pillLong = (16f / zoomScale).coerceIn(6f, 28f)
                val pillShort = (6.5f / zoomScale).coerceIn(2.5f, 11f)
                val edgeRects = listOf(
                    RectF(rect.centerX() - pillLong * 0.5f, rect.top - pillShort * 0.5f, rect.centerX() + pillLong * 0.5f, rect.top + pillShort * 0.5f),
                    RectF(rect.centerX() - pillLong * 0.5f, rect.bottom - pillShort * 0.5f, rect.centerX() + pillLong * 0.5f, rect.bottom + pillShort * 0.5f),
                    RectF(rect.left - pillShort * 0.5f, rect.centerY() - pillLong * 0.5f, rect.left + pillShort * 0.5f, rect.centerY() + pillLong * 0.5f),
                    RectF(rect.right - pillShort * 0.5f, rect.centerY() - pillLong * 0.5f, rect.right + pillShort * 0.5f, rect.centerY() + pillLong * 0.5f)
                )
                edgeRects.forEach { er ->
                    canvas.drawRoundRect(er, pillShort * 0.5f, pillShort * 0.5f, handleAccentFillPaint)
                    canvas.drawRoundRect(er, pillShort * 0.5f, pillShort * 0.5f, handleStrokePaint)
                }
            }

            // Rotation handle above top-center (only when elements are selected)
            if (lassoSelection.hasElements) {
                val stemLen = (24f / zoomScale).coerceIn(10f, 38f)
                val rotX = rect.centerX()
                val rotY = rect.top - stemLen
                canvas.drawLine(rotX, rect.top, rotX, rotY, handleStrokePaint)
                canvas.drawCircle(rotX, rotY, handleR * 1.05f, handleFillPaint)
                canvas.drawCircle(rotX, rotY, handleR * 1.05f, handleStrokePaint)
            }
            canvas.restore()

            if (isResizingSelection || isRotatingSelection) {
                val label = when {
                    isRotatingSelection -> "${selectionRotationDeg.toInt()}°"
                    activeResizeAxis == ResizeAxis.LEFT || activeResizeAxis == ResizeAxis.RIGHT ->
                        "横 ${(selectionScaleX * 100).toInt()}%"
                    activeResizeAxis == ResizeAxis.TOP || activeResizeAxis == ResizeAxis.BOTTOM ->
                        "縦 ${(selectionScaleY * 100).toInt()}%"
                    else -> "${(selectionScaleX * 100).toInt()}%"
                }
                scaleBadgeTextPaint.textSize = (13f / zoomScale).coerceIn(6f, 22f)
                val bw = (52f / zoomScale)
                val bh = (22f / zoomScale)
                val bx = rect.centerX()
                val by = rect.top - (38f / zoomScale)
                canvas.drawRoundRect(
                    RectF(bx - bw * 0.5f, by - bh * 0.5f, bx + bw * 0.5f, by + bh * 0.5f),
                    bh * 0.4f,
                    bh * 0.4f,
                    scaleBadgeBgPaint
                )
                canvas.drawText(label, bx, by + scaleBadgeTextPaint.textSize * 0.35f, scaleBadgeTextPaint)
            }
        }

        // Zoom Writing Box target frame indicator + bottom drag pill + right-edge width resize knob
        zoomBoxTargetRect?.let { zr ->
            val rect = RectF(zr.left, zr.top, zr.right, zr.bottom)
            zoomTargetPaint.strokeWidth = 2f / zoomScale
            canvas.drawRect(rect, zoomTargetFillPaint)
            canvas.drawRect(rect, zoomTargetPaint)

            val pillW = (28f / zoomScale).coerceIn(10f, 44f)
            val pillH = (10f / zoomScale).coerceIn(4f, 16f)
            val cx = rect.centerX()
            val cy = rect.bottom + pillH * 0.65f
            canvas.drawRoundRect(
                RectF(cx - pillW * 0.5f, cy - pillH * 0.5f, cx + pillW * 0.5f, cy + pillH * 0.5f),
                pillH * 0.5f,
                pillH * 0.5f,
                handleAccentFillPaint
            )

            // Right-edge width resize handle
            val knobR = (7.5f / zoomScale).coerceIn(3f, 14f)
            canvas.drawCircle(rect.right, rect.centerY(), knobR, handleFillPaint)
            handleStrokePaint.strokeWidth = 2f / zoomScale
            canvas.drawCircle(rect.right, rect.centerY(), knobR, handleStrokePaint)

            // Bottom-right diagonal resize handle (blue accent dot with white center)
            val cornerR = (8.5f / zoomScale).coerceIn(3.5f, 15f)
            canvas.drawCircle(rect.right, rect.bottom, cornerR, handleAccentFillPaint)
            canvas.drawCircle(rect.right, rect.bottom, cornerR * 0.45f, handleFillPaint)
        }

        // Translucent graduated Ruler overlay with angle readout and right-end rotation knob
        if (rulerVisible) {
            drawRulerOverlay(canvas)
        }

        // Live zoom-scaled eraser circle indicator
        if (isErasing) {
            val r = effectiveEraserRadiusPt()
            eraserOuterPaint.strokeWidth = 3.2f / zoomScale
            eraserRingPaint.strokeWidth = 1.6f / zoomScale
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserFillPaint)
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserOuterPaint)
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserRingPaint)
        }

        // Fading Laser Pointer trail (presentation / review mode)
        if (laserTrail.isNotEmpty()) {
            val now = android.os.SystemClock.uptimeMillis()
            val lifetimeMs = 1400f
            laserTrail.removeAll { (now - it.timeMs) > lifetimeMs }
            if (laserTrail.isNotEmpty()) {
                for (i in 1 until laserTrail.size) {
                    val p0 = laserTrail[i - 1]
                    val p1 = laserTrail[i]
                    val age = (now - p1.timeMs).toFloat().coerceAtLeast(0f)
                    val frac = (1f - age / lifetimeMs).coerceIn(0f, 1f)
                    laserGlowPaint.color = ((frac * 115f).toInt().coerceIn(0, 255) shl 24) or 0xFF1744
                    laserGlowPaint.strokeWidth = (10f / zoomScale) * (0.35f + 0.65f * frac)
                    canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserGlowPaint)

                    laserCorePaint.color = ((frac * 245f).toInt().coerceIn(0, 255) shl 24) or 0xFFFFD6E0.toInt()
                    laserCorePaint.strokeWidth = (3.4f / zoomScale) * (0.35f + 0.65f * frac)
                    canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserCorePaint)
                }
                val tip = laserTrail.last()
                val tipFrac = (1f - (now - tip.timeMs) / lifetimeMs).coerceIn(0f, 1f)
                laserDotOuterPaint.color = ((tipFrac * 150f).toInt().coerceIn(0, 255) shl 24) or 0xFF1744
                laserDotInnerPaint.color = ((tipFrac * 255f).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
                canvas.drawCircle(tip.x, tip.y, (8.5f / zoomScale) * (0.5f + 0.5f * tipFrac), laserDotOuterPaint)
                canvas.drawCircle(tip.x, tip.y, (3.2f / zoomScale) * (0.5f + 0.5f * tipFrac), laserDotInnerPaint)
                postInvalidateOnAnimation()
            }
        }

        canvas.restore()

        // Floating Eyedropper color preview loupe (screen-space, positioned cleanly above finger)
        if (isEyedropperMode && isEyedropperDragging) {
            val d = resources.displayMetrics.density
            val r = 26f * d
            val cx = eyedropperViewX.coerceIn(r + 8f, (width - r - 8f).coerceAtLeast(r + 8f))
            val cy = (eyedropperViewY - 58f * d).coerceAtLeast(r + 12f)
            eyedropperFillPaint.color = eyedropperPreviewColor
            canvas.drawCircle(cx, cy, r, eyedropperFillPaint)
            canvas.drawCircle(cx, cy, r, eyedropperBorderPaint)
            canvas.drawCircle(cx, cy, r + 3f, eyedropperOutlinePaint)
            // Small target dot at exact sample point
            canvas.drawCircle(eyedropperViewX, eyedropperViewY, 4f * d, eyedropperBorderPaint)
            canvas.drawCircle(eyedropperViewX, eyedropperViewY, 4f * d, eyedropperOutlinePaint)
        }
    }

    private val eraserFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x262563EB
        style = Paint.Style.FILL
    }
    private val eraserOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt()
        style = Paint.Style.STROKE
    }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xEE1E293B.toInt()
        style = Paint.Style.STROKE
    }
    private val laserGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val laserDotOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val laserDotInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rulerBodyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xD8F8FAFC.toInt()
        style = Paint.Style.FILL
    }
    private val rulerBodyBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.STROKE
    }
    private val rulerTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF334155.toInt()
        style = Paint.Style.STROKE
    }
    private val rulerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1E3A8A.toInt()
        textSize = 11f
        textAlign = Paint.Align.CENTER
    }

    private fun drawRulerOverlay(canvas: Canvas) {
        canvas.save()
        canvas.translate(rulerCenterX, rulerCenterY)
        canvas.rotate(rulerAngleDeg)

        val bodyRect = RectF(-rulerHalfLen, -rulerHalfThickness, rulerHalfLen, rulerHalfThickness)
        rulerBodyBorderPaint.strokeWidth = 1.6f / zoomScale
        rulerTickPaint.strokeWidth = 1.0f / zoomScale
        canvas.drawRoundRect(bodyRect, 4f, 4f, rulerBodyFillPaint)
        canvas.drawRoundRect(bodyRect, 4f, 4f, rulerBodyBorderPaint)

        // Millimeter / 5mm ticks along top edge (1 mm ≈ 2.835 pt)
        val step = 5.67f
        var x = -rulerHalfLen + 10f
        var idx = 0
        while (x <= rulerHalfLen - 10f) {
            val tickH = if (idx % 5 == 0) 9f else 5f
            canvas.drawLine(x, -rulerHalfThickness, x, -rulerHalfThickness + tickH, rulerTickPaint)
            x += step
            idx++
        }

        // Angle readout in center
        val degText = "${((rulerAngleDeg % 360f + 360f) % 360f).toInt()}°"
        canvas.drawText(degText, 0f, 6f, rulerTextPaint)

        // Right-end circular rotation knob
        val knobX = rulerHalfLen - 12f
        val knobR = (7.5f / zoomScale).coerceIn(4f, 12f)
        canvas.drawCircle(knobX, 2f, knobR, handleAccentFillPaint)
        canvas.drawCircle(knobX, 2f, knobR * 0.45f, handleFillPaint)

        canvas.restore()
    }

    private fun pageToRulerLocal(px: Float, py: Float): Pair<Float, Float> {
        val dx = px - rulerCenterX
        val dy = py - rulerCenterY
        val rad = Math.toRadians(-rulerAngleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        return (dx * cosA - dy * sinA) to (dx * sinA + dy * cosA)
    }

    private fun rulerLocalToPage(lx: Float, ly: Float): Pair<Float, Float> {
        val rad = Math.toRadians(rulerAngleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        return (rulerCenterX + lx * cosA - ly * sinA) to (rulerCenterY + lx * sinA + ly * cosA)
    }

    private fun effectiveEraserRadiusPt(): Float {
        return (eraserRadiusPt / zoomScale.coerceAtLeast(0.35f)).coerceIn(1.5f, 80f)
    }

    private fun isNearZoomTargetRightEdge(px: Float, py: Float, zr: RectBounds): Boolean {
        val hit = (20f / zoomScale).coerceIn(10f, 32f)
        return hypot(px - zr.right, py - zr.centerY) <= hit
    }

    private fun isNearZoomTargetBox(px: Float, py: Float, zr: RectBounds): Boolean {
        val margin = (22f / zoomScale).coerceIn(12f, 40f)
        return zr.expanded(margin).contains(px, py)
    }

    private fun isNearRotationHandle(px: Float, py: Float, b: RectBounds): Boolean {
        if (!lassoSelection.hasElements) return false
        val stemLen = (24f / zoomScale).coerceIn(10f, 38f)
        val rotX = b.centerX
        val rotY = b.top - stemLen
        val hitRadius = (24f / zoomScale).coerceIn(10f, 36f)
        return hypot(px - rotX, py - rotY) <= hitRadius
    }

    private fun isNearAnyCornerHandle(px: Float, py: Float, b: RectBounds): Boolean {
        val hitRadius = (24f / zoomScale).coerceIn(10f, 36f)
        val corners = listOf(
            b.left to b.top,
            b.right to b.top,
            b.left to b.bottom,
            b.right to b.bottom
        )
        return corners.any { (cx, cy) -> hypot(px - cx, py - cy) <= hitRadius }
    }

    private fun handleStylusButtonPress(eventTimeMs: Long) {
        val delta = eventTimeMs - lastStylusButtonClickMs
        if (hasStylusDoubleTapAction && delta in 1L..360L) {
            mainHandler.removeCallbacks(stylusSingleClickRunnable)
            lastStylusButtonClickMs = 0L
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            callbacks?.onStylusSideButtonClicked(isDoubleTap = true)
        } else {
            lastStylusButtonClickMs = eventTimeMs
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (hasStylusDoubleTapAction) {
                mainHandler.removeCallbacks(stylusSingleClickRunnable)
                mainHandler.postDelayed(stylusSingleClickRunnable, 270L)
            } else {
                callbacks?.onStylusSideButtonClicked(isDoubleTap = false)
            }
        }
    }

    private fun checkStylusButtonState(event: MotionEvent) {
        val pressed = (event.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0
        if (pressed && !wasStylusButtonPressed) {
            handleStylusButtonPress(event.eventTime)
        }
        wasStylusButtonPressed = pressed
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val toolType = if (event.pointerCount > 0) event.getToolType(0) else MotionEvent.TOOL_TYPE_UNKNOWN
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER) {
            stylusSeenRecently = true
            checkStylusButtonState(event)
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == 311 || keyCode == 312 || keyCode == 313 || keyCode == 314) {
            // Android 14+ KEYCODE_STYLUS_BUTTON_PRIMARY/SECONDARY/TERTIARY/TAIL
            if (event.repeatCount == 0) {
                handleStylusButtonPress(event.eventTime)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun findStylusPointerIndex(event: MotionEvent): Int {
        for (i in 0 until event.pointerCount) {
            val tt = event.getToolType(i)
            if (tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER) {
                return i
            }
        }
        return -1
    }

    private fun isLikelyPalmPointer(event: MotionEvent, index: Int): Boolean {
        if (event.getToolType(index) != MotionEvent.TOOL_TYPE_FINGER) return false
        val palmPx = 44f * resources.displayMetrics.density
        return event.getTouchMajor(index) >= palmPx || event.getSize(index) >= 0.45f
    }

    private fun hasAnyPalmPointer(event: MotionEvent): Boolean {
        for (i in 0 until event.pointerCount) {
            if (isLikelyPalmPointer(event, i)) return true
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val stylusIdx = findStylusPointerIndex(event)
        val isStylus = stylusIdx >= 0
        var activeIdx = 0
        var effectiveAction = event.actionMasked

        if (isStylus) {
            stylusSeenRecently = true
            checkStylusButtonState(event)
            activeIdx = stylusIdx
            // If palm was resting on screen first and stylus lands, abort any accidental gesture cleanly
            if (isTwoFingerGesture) {
                isTwoFingerGesture = false
                multiTouchMaxPointers = 0
                multiTouchMovedDist = 0f
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.actionIndex == stylusIdx) {
                        // Palm was already resting, stylus just touched down -> start writing!
                        effectiveAction = MotionEvent.ACTION_DOWN
                    } else {
                        // Palm/finger landed while writing with stylus -> ignore completely!
                        return true
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.actionIndex == stylusIdx) {
                        // Stylus lifted while palm is still resting -> finish stroke & lock out remaining palm!
                        lastStylusUpMs = event.eventTime
                        ignoreRemainingFingersUntilAllUp = true
                        effectiveAction = MotionEvent.ACTION_UP
                    } else {
                        // Palm lifted while still writing with stylus -> ignore!
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lastStylusUpMs = event.eventTime
                }
            }
        } else {
            // No stylus pointer present: guard against leftover palm or post-stylus palm touches
            if (ignoreRemainingFingersUntilAllUp) {
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    ignoreRemainingFingersUntilAllUp = false
                }
                return true
            }
            // Brief cooldown right after lifting stylus so resting palm doesn't scroll/zoom the page
            if (stylusSeenRecently && (event.eventTime - lastStylusUpMs) in 0L..320L) {
                return true
            }
            // Reject large-area palm touches before they trigger strokes or accidental zoom/pan
            if (hasAnyPalmPointer(event)) {
                if (isDrawing || isErasing || isDraggingLassoPolygon || isDraggingLassoRect || isDraggingTape || isPdfTextSelecting) {
                    cancelActiveToolStroke()
                }
                if (isTwoFingerGesture && (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)) {
                    isTwoFingerGesture = false
                    multiTouchMaxPointers = 0
                    multiTouchMovedDist = 0f
                }
                return true
            }

            // Handle 2+ finger zoom/pan, 2/3-finger tap & 3-finger swipe
            if (event.pointerCount >= 2) {
                if (isDrawing || isErasing || isDraggingLassoPolygon || isDraggingLassoRect || isDraggingTape || isPdfTextSelecting) {
                    cancelActiveToolStroke()
                }
                val fx = (event.getX(0) + event.getX(1)) * 0.5f
                val fy = (event.getY(0) + event.getY(1)) * 0.5f
                if (!isTwoFingerGesture) {
                    isTwoFingerGesture = true
                    multiTouchStartMs = event.eventTime
                    multiTouchMaxPointers = event.pointerCount
                    multiTouchMovedDist = 0f
                    didPinchInMultiTouch = false
                    multiTouchStartFocusX = fx
                    multiTouchStartFocusY = fy
                    multiTouchStartPanX = panX
                    multiTouchStartPanY = panY
                    multiTouchStartZoom = zoomScale
                    lockedPanForThreeFinger = hasThreeFingerSwipeAction && event.pointerCount >= 3
                } else {
                    multiTouchMaxPointers = max(multiTouchMaxPointers, event.pointerCount)
                    if (hasThreeFingerSwipeAction && event.pointerCount >= 3 && !lockedPanForThreeFinger) {
                        // 3rd finger landed -> revert any tiny 2-finger drift and lock page position for 3-finger swipe
                        lockedPanForThreeFinger = true
                        didPinchInMultiTouch = false
                        panX = multiTouchStartPanX
                        panY = multiTouchStartPanY
                        zoomScale = multiTouchStartZoom
                        multiTouchStartFocusX = fx
                        multiTouchStartFocusY = fy
                        lastPanFocusX = fx
                        lastPanFocusY = fy
                        panVelX = 0f
                        panVelY = 0f
                        invalidate()
                    }
                }
                if (!isZoomLocked && !lockedPanForThreeFinger) {
                    scaleDetector.onTouchEvent(event)
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        stopMomentumScroll()
                        lastPanFocusX = fx
                        lastPanFocusY = fy
                        panVelX = 0f
                        panVelY = 0f
                        lastPanTimeNs = System.nanoTime()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = fx - lastPanFocusX
                        val dy = fy - lastPanFocusY
                        val now = System.nanoTime()
                        val dt = ((now - lastPanTimeNs) / 1_000_000_000f).coerceAtLeast(0.004f)
                        panVelX = panVelX * 0.4f + (dx / dt) * 0.6f
                        panVelY = panVelY * 0.4f + (dy / dt) * 0.6f
                        lastPanTimeNs = now
                        multiTouchMovedDist += hypot(dx, dy)
                        if (!lockedPanForThreeFinger) {
                            if (!isZoomLocked) {
                                panX += dx
                            }
                            panY += dy
                            clampPan()
                            checkContinuousScrollPageSwitch()
                            invalidate()
                        }
                        lastPanFocusX = fx
                        lastPanFocusY = fy
                    }
                }
                return true
            }

            if (isTwoFingerGesture) {
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    val duration = event.eventTime - multiTouchStartMs
                    val density = resources.displayMetrics.density
                    val swipeDx = lastPanFocusX - multiTouchStartFocusX
                    val swipeDy = lastPanFocusY - multiTouchStartFocusY
                    val isThreeFingerHorizontalSwipe = event.actionMasked == MotionEvent.ACTION_UP &&
                        hasThreeFingerSwipeAction &&
                        multiTouchMaxPointers >= 3 &&
                        !didPinchInMultiTouch &&
                        duration <= 500L &&
                        kotlin.math.abs(swipeDx) >= 48f * density &&
                        kotlin.math.abs(swipeDx) > kotlin.math.abs(swipeDy) * 1.4f

                    if (isThreeFingerHorizontalSwipe) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        if (swipeDx < 0f) {
                            callbacks?.onThreeFingerSwipeLeft()
                        } else {
                            callbacks?.onThreeFingerSwipeRight()
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP &&
                        !didPinchInMultiTouch &&
                        duration <= 240L &&
                        multiTouchMovedDist < 18f * density
                    ) {
                        if (multiTouchMaxPointers == 2) {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            callbacks?.onTwoFingerTapUndo()
                        } else if (multiTouchMaxPointers >= 3) {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            callbacks?.onThreeFingerTapRedo()
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && !lockedPanForThreeFinger && multiTouchMovedDist >= 24f) {
                        startMomentumScroll(panVelX, panVelY)
                    }
                    panVelX = 0f
                    panVelY = 0f
                    isTwoFingerGesture = false
                    multiTouchMaxPointers = 0
                    multiTouchMovedDist = 0f
                    didPinchInMultiTouch = false
                    lockedPanForThreeFinger = false
                }
                return true
            }
        }

        // One-shot Eyedropper Mode: drag to preview exact pixel color, release to apply & return to pen
        if (isEyedropperMode) {
            val (epx, epy) = viewToPage(event.x, event.y)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isEyedropperDragging = true
                    eyedropperViewX = event.x
                    eyedropperViewY = event.y
                    eyedropperSnapshot?.recycle()
                    val bmpW = page.widthPt.toInt().coerceIn(64, 1600)
                    val bmpH = page.heightPt.toInt().coerceIn(64, 1600)
                    val snap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(snap)
                    c.scale(bmpW / page.widthPt.coerceAtLeast(1f), bmpH / page.heightPt.coerceAtLeast(1f))
                    StrokeRenderer.renderPage(
                        canvas = c,
                        page = page,
                        pdfBackground = pdfBackground,
                        imageProvider = imageProvider,
                        guideStyle = WritingGuideStyle.NONE,
                        includePaperBackground = true
                    )
                    eyedropperSnapshot = snap
                    sampleEyedropperPixel(epx, epy)
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    eyedropperViewX = event.x
                    eyedropperViewY = event.y
                    sampleEyedropperPixel(epx, epy)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isEyedropperDragging = false
                    eyedropperSnapshot?.recycle()
                    eyedropperSnapshot = null
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onEyedropperColorPicked?.invoke(eyedropperPreviewColor)
                    }
                }
            }
            return true
        }

        // Read-Only Mode: tap Study Mask Tapes, horizontal swipe flips pages at fit zoom, otherwise 1-finger pan
        if (isReadOnlyMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    readOnlyDownX = event.x
                    readOnlyDownY = event.y
                    readOnlyDownTimeMs = event.eventTime
                    val (tx, ty) = viewToPage(event.x, event.y)
                    val hitTape = page.maskTapes.lastOrNull { it.bounds().expanded(6f).contains(tx, ty) }
                    if (hitTape != null) {
                        callbacks?.onMaskTapeToggle(hitTape.id)
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - readOnlyDownX
                    val dy = event.y - readOnlyDownY
                    val dur = event.eventTime - readOnlyDownTimeMs
                    val isAtFitZoom = zoomScale <= fitBaselineScale * 1.12f
                    if (isAtFitZoom && dur < 420L && kotlin.math.abs(dx) > 95f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f) {
                        onSwipePageDelta?.invoke(if (dx < 0f) 1 else -1)
                        return true
                    }
                    if (dur < 320L && hypot(dx, dy) < 22f) {
                        val (tpx, tpy) = viewToPage(event.x, event.y)
                        val hitLink = page.textBoxes.lastOrNull {
                            it.resolvedLinkTarget() != null && it.tightTextBounds().expanded(5f).contains(tpx, tpy)
                        }?.resolvedLinkTarget()
                        if (hitLink != null) {
                            callbacks?.onHyperlinkTapped(hitLink)
                            return true
                        }
                    }
                }
            }
            handleSingleFingerPan(event)
            return true
        }

        // Determine if 1-finger should pan/act differently from stylus (HAND tool or Stylus palm rejection + FingerRole)
        val isStylusPalmRejectionActive = (!isStylus && inputMode == InputMode.STYLUS) ||
            (!isStylus && inputMode == InputMode.AUTO && stylusSeenRecently)
        val fingerUsesLasso = isStylusPalmRejectionActive && fingerRole == com.usefulnote.app.model.FingerRole.LASSO_SELECT
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            pageScrollDirection != com.usefulnote.app.model.PageScrollDirection.SINGLE &&
            allPages.size > 1
        ) {
            val (tpx, tpy) = viewToPage(event.x, event.y)
            if (tpx < 0f || tpx > page.widthPt || tpy < 0f || tpy > page.heightPt) {
                val hit = computeContinuousPageLayouts().firstOrNull { item ->
                    item.index != currentPageIndex &&
                        tpx >= item.dx && tpx <= item.dx + item.pageData.widthPt &&
                        tpy >= item.dy && tpy <= item.dy + item.pageData.heightPt
                }
                if (hit != null) {
                    switchToContinuousPage(hit.index, hit.dx, hit.dy)
                }
            }
        }

        val fingerShouldPan = activeTool == ActiveTool.HAND ||
            (isStylusPalmRejectionActive && (fingerRole == com.usefulnote.app.model.FingerRole.SCROLL_ONLY ||
                fingerRole == com.usefulnote.app.model.FingerRole.SCROLL_AND_LONG_PRESS_TEXT))

        if (fingerShouldPan) {
            val (fpx, fpy) = viewToPage(event.x, event.y)
            if (isPdfTextSelecting) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        pdfSelectEndX = fpx
                        pdfSelectEndY = fpy
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isPdfTextSelecting = false
                        val draggedDist = hypot(pdfSelectEndX - pdfSelectStartX, pdfSelectEndY - pdfSelectStartY)
                        val region = if (draggedDist < 14f) {
                            RectBounds(
                                left = (pdfSelectStartX - 46f).coerceIn(0f, page.widthPt),
                                top = (pdfSelectStartY - 12f).coerceIn(0f, page.heightPt),
                                right = (pdfSelectStartX + 46f).coerceIn(0f, page.widthPt),
                                bottom = (pdfSelectStartY + 12f).coerceIn(0f, page.heightPt)
                            )
                        } else {
                            RectBounds(
                                left = min(pdfSelectStartX, pdfSelectEndX).coerceIn(0f, page.widthPt),
                                top = (min(pdfSelectStartY, pdfSelectEndY) - 8f).coerceIn(0f, page.heightPt),
                                right = max(pdfSelectStartX, pdfSelectEndX).coerceIn(0f, page.widthPt),
                                bottom = (max(pdfSelectStartY, pdfSelectEndY) + 8f).coerceIn(0f, page.heightPt)
                            )
                        }
                        callbacks?.onPdfTextRegionSelected(region)
                        invalidate()
                        return true
                    }
                }
            }
            if (isStylusPalmRejectionActive && fingerRole == com.usefulnote.app.model.FingerRole.SCROLL_AND_LONG_PRESS_TEXT) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        fingerHoldX = fpx
                        fingerHoldY = fpy
                        mainHandler.removeCallbacks(fingerPdfHoldRunnable)
                        mainHandler.postDelayed(fingerPdfHoldRunnable, 450L)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (hypot(fpx - fingerHoldX, fpy - fingerHoldY) > 10f) {
                            mainHandler.removeCallbacks(fingerPdfHoldRunnable)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(fingerPdfHoldRunnable)
                    }
                }
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    readOnlyDownX = event.x
                    readOnlyDownY = event.y
                    readOnlyDownTimeMs = event.eventTime
                    emptyLongPressFired = false
                    mainHandler.removeCallbacks(emptyLongPressRunnable)
                    if (!isTwoFingerGesture && isPointOnEmptyCanvas(fpx, fpy)) {
                        emptyLongPressViewX = event.x
                        emptyLongPressViewY = event.y
                        emptyLongPressPageX = fpx
                        emptyLongPressPageY = fpy
                        mainHandler.postDelayed(emptyLongPressRunnable, 520L)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (hypot(event.x - readOnlyDownX, event.y - readOnlyDownY) > 14f) {
                        mainHandler.removeCallbacks(emptyLongPressRunnable)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(emptyLongPressRunnable)
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(emptyLongPressRunnable)
                    if (emptyLongPressFired) {
                        emptyLongPressFired = false
                        return true
                    }
                    val dx = event.x - readOnlyDownX
                    val dy = event.y - readOnlyDownY
                    val dur = event.eventTime - readOnlyDownTimeMs
                    if (dur < 320L && hypot(dx, dy) < 22f) {
                        val (tpx, tpy) = viewToPage(event.x, event.y)
                        // 1. If tapping outside current lasso selection with finger (not scroll!) -> clear selection!
                        if (!lassoSelection.isEmpty) {
                            val hitSel = lassoSelection.bounds?.expanded(12f)?.contains(tpx, tpy) == true
                            if (!hitSel) {
                                callbacks?.onSelectionCleared()
                                invalidate()
                                return true
                            }
                        }
                        // 2. Tap on TextBox -> select with frame (or open editor on 2nd tap)
                        val hitText = page.textBoxes.sortedBy { it.zIndex }.lastOrNull {
                            it.tightTextBounds().expanded(5f).contains(tpx, tpy)
                        }
                        if (hitText != null) {
                            if (activeTool == ActiveTool.HAND && hitText.resolvedLinkTarget() != null) {
                                callbacks?.onHyperlinkTapped(hitText.resolvedLinkTarget()!!)
                            } else {
                                callbacks?.onTextBoxSelected(hitText)
                            }
                            return true
                        }
                    }
                }
            }
            handleSingleFingerPan(event)
            return true
        }

        val pointerX = event.getX(activeIdx)
        val pointerY = event.getY(activeIdx)
        val (px, py) = viewToPage(pointerX, pointerY)

        when (effectiveAction) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(activeIdx)

                // Check post-snap shape vertex handles first so user can fine-tune right after drawing!
                if (postSnapStroke != null && postSnapVertices.isNotEmpty()) {
                    val vHitR = (22f / zoomScale).coerceIn(10f, 34f)
                    val hitIdx = postSnapVertices.indexOfFirst { (vx, vy) -> hypot(px - vx, py - vy) <= vHitR }
                    if (hitIdx >= 0) {
                        draggingPostSnapVertexIdx = hitIdx
                        return true
                    } else {
                        // Touched outside handles -> dismiss handles and proceed normally
                        postSnapStroke = null
                        postSnapKind = null
                        postSnapVertices = emptyList()
                        invalidate()
                    }
                }

                // Allow directly dragging a selected TextBox from ANY tool (without switching to Lasso!)
                if (!lassoSelection.isEmpty &&
                    lassoSelection.textBoxIds.isNotEmpty() &&
                    lassoSelection.strokeIds.isEmpty() &&
                    lassoSelection.imageIds.isEmpty() &&
                    activeTool != ActiveTool.LASSO
                ) {
                    val tbBounds = lassoSelection.bounds
                    if (tbBounds != null && tbBounds.expanded(10f).contains(px, py)) {
                        isDraggingSelection = true
                        selectionDragStartX = px
                        selectionDragStartY = py
                        selectionDragOffsetX = 0f
                        selectionDragOffsetY = 0f
                        invalidate()
                        return true
                    } else if (activeTool != ActiveTool.TEXT) {
                        callbacks?.onSelectionCleared()
                    }
                }

                // If FingerRole.LASSO_SELECT is active for finger while using stylus, run lasso directly!
                if (fingerUsesLasso) {
                    isDraggingLassoPolygon = true
                    lassoPolygon.clear()
                    lassoPolygon.add(px to py)
                    invalidate()
                    return true
                }

                // Check Ruler interaction first when ruler is visible
                if (rulerVisible) {
                    val (lx, ly) = pageToRulerLocal(px, py)
                    val knobHit = (20f / zoomScale).coerceIn(10f, 30f)
                    if (hypot(lx - (rulerHalfLen - 12f), ly - 2f) <= knobHit) {
                        isRotatingRuler = true
                        return true
                    }
                    // Inside ruler body (below the top drawing edge) drags the ruler
                    if (lx in -rulerHalfLen..rulerHalfLen && ly in (-rulerHalfThickness + 5f)..rulerHalfThickness) {
                        isDraggingRuler = true
                        rulerDragLastX = px
                        rulerDragLastY = py
                        return true
                    }
                }

                // Always allow diagonal bottom-right resize, right-edge width resize, or dragging the Zoom Box target frame
                zoomBoxTargetRect?.let { zr ->
                    val cornerHitR = (22f * resources.displayMetrics.density / zoomScale.coerceAtLeast(0.25f)).coerceIn(12f, 28f)
                    if (hypot(px - zr.right, py - zr.bottom) <= cornerHitR) {
                        isResizingZoomTargetCorner = true
                        zoomDragLastX = px
                        zoomDragLastY = py
                        return true
                    }
                    if (isNearZoomTargetRightEdge(px, py, zr)) {
                        isResizingZoomTargetWidth = true
                        zoomDragLastX = px
                        return true
                    }
                    if (isNearZoomTargetBox(px, py, zr)) {
                        isDraggingZoomTarget = true
                        zoomDragLastX = px
                        zoomDragLastY = py
                        return true
                    }
                }

                when (activeTool) {
                    ActiveTool.PEN, ActiveTool.HIGHLIGHTER, ActiveTool.SHAPE -> {
                        val hitText = if (activeTool == ActiveTool.SHAPE) null else page.textBoxes.lastOrNull { it.tightTextBounds().expanded(3f).contains(px, py) }
                        tapCandidateTextBox = hitText
                        tapDownViewX = pointerX
                        tapDownViewY = pointerY
                        tapDownTimeMs = event.eventTime
                        startDrawing(event, isStylus, activeIdx)
                    }
                    ActiveTool.LASER -> {
                        isLaserActive = true
                        laserTrail.clear()
                        laserTrail.add(LaserPoint(px, py, android.os.SystemClock.uptimeMillis()))
                        invalidate()
                    }
                    ActiveTool.ERASER -> {
                        isErasing = true
                        eraserCursorX = px
                        eraserCursorY = py
                        callbacks?.onEraseAt(px, py, effectiveEraserRadiusPt(), eraserMode)
                        invalidate()
                    }
                    ActiveTool.TEXT -> {
                        val hitText = page.textBoxes.lastOrNull { it.tightTextBounds().expanded(4f).contains(px, py) }
                        if (hitText != null) {
                            callbacks?.onTextBoxSelected(hitText)
                        } else {
                            callbacks?.onTextBoxTapWithView(px, py, pointerX, pointerY)
                        }
                    }
                    ActiveTool.TAPE -> {
                        // Tap on existing mask tape toggles reveal/hide; otherwise drag to create a new tape strip
                        val hitTape = page.maskTapes.lastOrNull { it.bounds().expanded(6f).contains(px, py) }
                        if (hitTape != null) {
                            callbacks?.onMaskTapeToggle(hitTape.id)
                        } else {
                            isDraggingTape = true
                            tapeStartX = px
                            tapeStartY = py
                            tapeEndX = px
                            tapeEndY = py
                            invalidate()
                        }
                    }
                    ActiveTool.LASSO -> {
                        val bounds = lassoSelection.bounds
                        val edgeHit = if (!lassoSelection.isEmpty && bounds != null && isRectangleOnlySelection()) {
                            hitRectEdgeHandle(px, py, bounds)
                        } else {
                            ResizeAxis.NONE
                        }
                        if (!lassoSelection.isEmpty && bounds != null && isNearRotationHandle(px, py, bounds)) {
                            isRotatingSelection = true
                            selectionPivotX = bounds.centerX
                            selectionPivotY = bounds.centerY
                            rotateStartAngleDeg = Math.toDegrees(
                                kotlin.math.atan2((py - selectionPivotY).toDouble(), (px - selectionPivotX).toDouble())
                            ).toFloat()
                            selectionRotationDeg = 0f
                        } else if (!lassoSelection.isEmpty && bounds != null && isNearAnyCornerHandle(px, py, bounds)) {
                            isResizingSelection = true
                            activeResizeAxis = ResizeAxis.UNIFORM
                            selectionPivotX = bounds.centerX
                            selectionPivotY = bounds.centerY
                            resizeStartDist = hypot(px - selectionPivotX, py - selectionPivotY).coerceAtLeast(8f)
                            selectionScale = 1f
                            selectionScaleX = 1f
                            selectionScaleY = 1f
                        } else if (edgeHit != ResizeAxis.NONE && bounds != null) {
                            isResizingSelection = true
                            activeResizeAxis = edgeHit
                            resizeOrigWidth = bounds.width.coerceAtLeast(8f)
                            resizeOrigHeight = bounds.height.coerceAtLeast(8f)
                            selectionPivotX = when (edgeHit) {
                                ResizeAxis.LEFT -> bounds.right
                                ResizeAxis.RIGHT -> bounds.left
                                else -> bounds.centerX
                            }
                            selectionPivotY = when (edgeHit) {
                                ResizeAxis.TOP -> bounds.bottom
                                ResizeAxis.BOTTOM -> bounds.top
                                else -> bounds.centerY
                            }
                            selectionScale = 1f
                            selectionScaleX = 1f
                            selectionScaleY = 1f
                        } else if (!lassoSelection.isEmpty && bounds != null && bounds.contains(px, py)) {
                            isDraggingSelection = true
                            selectionDragStartX = px
                            selectionDragStartY = py
                            selectionDragOffsetX = 0f
                            selectionDragOffsetY = 0f
                        } else {
                            callbacks?.onSelectionCleared()
                            lassoPolygon.clear()
                            emptyLongPressFired = false
                            mainHandler.removeCallbacks(emptyLongPressRunnable)
                            if (isPointOnEmptyCanvas(px, py)) {
                                emptyLongPressViewX = pointerX
                                emptyLongPressViewY = pointerY
                                emptyLongPressPageX = px
                                emptyLongPressPageY = py
                                mainHandler.postDelayed(emptyLongPressRunnable, 520L)
                            }
                            if (lassoMode == LassoMode.RECTANGLE) {
                                isDraggingLassoRect = true
                                lassoRectStartX = px
                                lassoRectStartY = py
                                lassoRectEndX = px
                                lassoRectEndY = py
                            } else {
                                lassoPolygon.add(px to py)
                                isDraggingLassoPolygon = true
                            }
                        }
                        invalidate()
                    }
                    ActiveTool.HAND -> Unit
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(pointerX - emptyLongPressViewX, pointerY - emptyLongPressViewY) > 14f) {
                    mainHandler.removeCallbacks(emptyLongPressRunnable)
                }
                if (isRotatingRuler) {
                    var deg = Math.toDegrees(
                        kotlin.math.atan2((py - rulerCenterY).toDouble(), (px - rulerCenterX).toDouble())
                    ).toFloat()
                    val nearest15 = kotlin.math.round(deg / 15f) * 15f
                    if (kotlin.math.abs(deg - nearest15) <= 3.5f) deg = nearest15
                    rulerAngleDeg = deg
                    invalidate()
                    return true
                }
                if (isDraggingRuler) {
                    rulerCenterX = (rulerCenterX + (px - rulerDragLastX)).coerceIn(0f, page.widthPt)
                    rulerCenterY = (rulerCenterY + (py - rulerDragLastY)).coerceIn(0f, page.heightPt)
                    rulerDragLastX = px
                    rulerDragLastY = py
                    invalidate()
                    return true
                }
                if (isResizingZoomTargetCorner) {
                    zoomBoxTargetRect?.let { zr ->
                        val newRight = px.coerceIn(zr.left + 32f, page.widthPt)
                        val newBottom = py.coerceIn(zr.top + 24f, page.heightPt)
                        callbacks?.onZoomTargetMoved(RectBounds(zr.left, zr.top, newRight, newBottom))
                    }
                    return true
                }
                if (isResizingZoomTargetWidth) {
                    val dx = px - zoomDragLastX
                    zoomDragLastX = px
                    zoomBoxTargetRect?.let { zr ->
                        val newW = (zr.width + dx).coerceIn(32f, (page.widthPt - zr.left).coerceAtLeast(36f))
                        callbacks?.onZoomTargetMoved(RectBounds(zr.left, zr.top, zr.left + newW, zr.bottom))
                    }
                    return true
                }
                if (isDraggingZoomTarget) {
                    val dx = px - zoomDragLastX
                    val dy = py - zoomDragLastY
                    zoomDragLastX = px
                    zoomDragLastY = py
                    zoomBoxTargetRect?.let { zr ->
                        val newLeft = (zr.left + dx).coerceIn(0f, max(0f, page.widthPt - zr.width))
                        val newTop = (zr.top + dy).coerceIn(0f, max(0f, page.heightPt - zr.height))
                        callbacks?.onZoomTargetMoved(
                            RectBounds(newLeft, newTop, newLeft + zr.width, newTop + zr.height)
                        )
                    }
                    return true
                }

                when {
                    isDrawing -> continueDrawing(event, activeIdx)
                    isLaserActive -> {
                        val now = android.os.SystemClock.uptimeMillis()
                        for (h in 0 until event.historySize) {
                            val (hx, hy) = viewToPage(event.getHistoricalX(activeIdx, h), event.getHistoricalY(activeIdx, h))
                            laserTrail.add(LaserPoint(hx, hy, now))
                        }
                        laserTrail.add(LaserPoint(px, py, now))
                        if (laserTrail.size > 180) {
                            laserTrail.subList(0, laserTrail.size - 180).clear()
                        }
                        invalidate()
                    }
                    isErasing -> {
                        val r = effectiveEraserRadiusPt()
                        for (h in 0 until event.historySize) {
                            val (hx, hy) = viewToPage(event.getHistoricalX(activeIdx, h), event.getHistoricalY(activeIdx, h))
                            callbacks?.onEraseAt(hx, hy, r, eraserMode)
                        }
                        eraserCursorX = px
                        eraserCursorY = py
                        callbacks?.onEraseAt(px, py, r, eraserMode)
                        invalidate()
                    }
                    isDraggingTape -> {
                        tapeEndX = px
                        tapeEndY = py
                        invalidate()
                    }
                    isPdfTextSelecting -> {
                        pdfSelectEndX = px
                        pdfSelectEndY = py
                        invalidate()
                    }
                    draggingPostSnapVertexIdx >= 0 -> {
                        val st = postSnapStroke
                        val kind = postSnapKind
                        if (st != null && kind != null) {
                            val (newVerts, newPts) = ShapeRecognizer.rebuildShapeFromVertexDrag(
                                kind = kind,
                                vertices = postSnapVertices,
                                draggedIdx = draggingPostSnapVertexIdx,
                                newX = px,
                                newY = py,
                                baseWidth = st.baseWidth
                            )
                            if (newPts.size >= 2) {
                                postSnapVertices = newVerts
                                val updated = st.copy(points = newPts)
                                postSnapStroke = updated
                                callbacks?.onStrokeUpdated(updated)
                                invalidate()
                            }
                        }
                    }
                    isRotatingSelection -> {
                        val curAngle = Math.toDegrees(
                            kotlin.math.atan2((py - selectionPivotY).toDouble(), (px - selectionPivotX).toDouble())
                        ).toFloat()
                        var delta = curAngle - rotateStartAngleDeg
                        // Snap cleanly near 0°, ±90°, ±180°
                        val nearest90 = kotlin.math.round(delta / 90f) * 90f
                        if (kotlin.math.abs(delta - nearest90) <= 4f) delta = nearest90
                        selectionRotationDeg = delta
                        invalidate()
                    }
                    isResizingSelection -> {
                        when (activeResizeAxis) {
                            ResizeAxis.LEFT -> {
                                val newW = (selectionPivotX - px).coerceAtLeast(10f)
                                selectionScaleX = (newW / resizeOrigWidth).coerceIn(0.15f, 6.0f)
                                selectionScaleY = 1f
                            }
                            ResizeAxis.RIGHT -> {
                                val newW = (px - selectionPivotX).coerceAtLeast(10f)
                                selectionScaleX = (newW / resizeOrigWidth).coerceIn(0.15f, 6.0f)
                                selectionScaleY = 1f
                            }
                            ResizeAxis.TOP -> {
                                val newH = (selectionPivotY - py).coerceAtLeast(10f)
                                selectionScaleX = 1f
                                selectionScaleY = (newH / resizeOrigHeight).coerceIn(0.15f, 6.0f)
                            }
                            ResizeAxis.BOTTOM -> {
                                val newH = (py - selectionPivotY).coerceAtLeast(10f)
                                selectionScaleX = 1f
                                selectionScaleY = (newH / resizeOrigHeight).coerceIn(0.15f, 6.0f)
                            }
                            else -> {
                                val curDist = hypot(px - selectionPivotX, py - selectionPivotY).coerceAtLeast(4f)
                                val s = (curDist / resizeStartDist).coerceIn(0.25f, 4.0f)
                                selectionScale = s
                                selectionScaleX = s
                                selectionScaleY = s
                            }
                        }
                        invalidate()
                    }
                    isDraggingSelection -> {
                        val rawDx = px - selectionDragStartX
                        val rawDy = py - selectionDragStartY
                        val sb = lassoSelection.bounds
                        if (sb != null) {
                            val cand = RectBounds(sb.left + rawDx, sb.top + rawDy, sb.right + rawDx, sb.bottom + rawDy)
                            val (snapDx, snapDy, guides) = computeAlignmentSnap(
                                movingRect = cand,
                                excludeImageIds = lassoSelection.imageIds,
                                excludeTextBoxIds = lassoSelection.textBoxIds
                            )
                            selectionDragOffsetX = rawDx + snapDx
                            selectionDragOffsetY = rawDy + snapDy
                            activeAlignmentGuides = guides
                        } else {
                            selectionDragOffsetX = rawDx
                            selectionDragOffsetY = rawDy
                            activeAlignmentGuides = emptyList()
                        }
                        invalidate()
                    }
                    isDraggingLassoRect -> {
                        lassoRectEndX = px
                        lassoRectEndY = py
                        invalidate()
                    }
                    isDraggingLassoPolygon -> {
                        val last = lassoPolygon.lastOrNull()
                        if (last == null || hypot(px - last.first, py - last.second) > 3f) {
                            lassoPolygon.add(px to py)
                            invalidate()
                        }
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(holdSnapRunnable)
                mainHandler.removeCallbacks(emptyLongPressRunnable)
                if (emptyLongPressFired) {
                    emptyLongPressFired = false
                    return true
                }
                if (isRotatingRuler || isDraggingRuler || isResizingZoomTargetCorner || isResizingZoomTargetWidth || isDraggingZoomTarget) {
                    isRotatingRuler = false
                    isDraggingRuler = false
                    isResizingZoomTargetCorner = false
                    isResizingZoomTargetWidth = false
                    isDraggingZoomTarget = false
                    return true
                }
                if (isDrawing) {
                    val tapTb = tapCandidateTextBox
                    tapCandidateTextBox = null
                    val tapDist = hypot(pointerX - tapDownViewX, pointerY - tapDownViewY)
                    val tapDur = event.eventTime - tapDownTimeMs
                    if (tapTb != null && effectiveAction == MotionEvent.ACTION_UP && tapDist < 12f && tapDur < 260L) {
                        isDrawing = false
                        activeStroke = null
                        stabilizer = null
                        snappedShape = null
                        invalidate()
                        callbacks?.onTextBoxSelected(tapTb)
                    } else {
                        finishDrawing()
                    }
                } else {
                    tapCandidateTextBox = null
                }
                if (isLaserActive) {
                    isLaserActive = false
                    postInvalidateOnAnimation()
                }
                if (isErasing) {
                    isErasing = false
                    callbacks?.onEraseGestureFinished()
                    invalidate()
                }
                if (isDraggingTape) {
                    isDraggingTape = false
                    val l = min(tapeStartX, tapeEndX)
                    val r = max(tapeStartX, tapeEndX)
                    val midY = (tapeStartY + tapeEndY) * 0.5f
                    val h = max(18f, kotlin.math.abs(tapeEndY - tapeStartY))
                    if (r - l >= 12f) {
                        callbacks?.onMaskTapeCreated(RectBounds(l, midY - h * 0.5f, r, midY + h * 0.5f))
                    }
                    invalidate()
                }
                if (isPdfTextSelecting) {
                    isPdfTextSelecting = false
                    val draggedDist = hypot(pdfSelectEndX - pdfSelectStartX, pdfSelectEndY - pdfSelectStartY)
                    val region = if (draggedDist < 14f) {
                        // Stationary long-press: grab the word/phrase around the pen tip
                        RectBounds(
                            left = (pdfSelectStartX - 46f).coerceIn(0f, page.widthPt),
                            top = (pdfSelectStartY - 12f).coerceIn(0f, page.heightPt),
                            right = (pdfSelectStartX + 46f).coerceIn(0f, page.widthPt),
                            bottom = (pdfSelectStartY + 12f).coerceIn(0f, page.heightPt)
                        )
                    } else {
                        RectBounds(
                            left = min(pdfSelectStartX, pdfSelectEndX).coerceIn(0f, page.widthPt),
                            top = (min(pdfSelectStartY, pdfSelectEndY) - 8f).coerceIn(0f, page.heightPt),
                            right = max(pdfSelectStartX, pdfSelectEndX).coerceIn(0f, page.widthPt),
                            bottom = (max(pdfSelectStartY, pdfSelectEndY) + 8f).coerceIn(0f, page.heightPt)
                        )
                    }
                    callbacks?.onPdfTextRegionSelected(region)
                    invalidate()
                }
                if (isRotatingSelection) {
                    isRotatingSelection = false
                    val committedAngle = selectionRotationDeg
                    selectionRotationDeg = 0f
                    if (kotlin.math.abs(committedAngle) > 1.5f) {
                        callbacks?.onSelectionRotated(selectionPivotX, selectionPivotY, committedAngle)
                    }
                    invalidate()
                }
                if (isResizingSelection) {
                    isResizingSelection = false
                    val committedSX = selectionScaleX
                    val committedSY = selectionScaleY
                    val preserveWidth = isRectangleOnlySelection()
                    selectionScale = 1f
                    selectionScaleX = 1f
                    selectionScaleY = 1f
                    activeResizeAxis = ResizeAxis.NONE
                    if (kotlin.math.abs(committedSX - 1f) > 0.015f || kotlin.math.abs(committedSY - 1f) > 0.015f) {
                        callbacks?.onSelectionScaledXY(
                            selectionPivotX,
                            selectionPivotY,
                            committedSX,
                            committedSY,
                            preserveWidth
                        )
                    }
                    invalidate()
                }
                if (isDraggingSelection) {
                    isDraggingSelection = false
                    activeAlignmentGuides = emptyList()
                    if (hypot(selectionDragOffsetX, selectionDragOffsetY) > 1f) {
                        callbacks?.onSelectionMoved(selectionDragOffsetX, selectionDragOffsetY)
                    }
                    selectionDragOffsetX = 0f
                    selectionDragOffsetY = 0f
                    invalidate()
                }
                if (isDraggingLassoRect) {
                    isDraggingLassoRect = false
                    val rect = RectBounds(
                        left = min(lassoRectStartX, lassoRectEndX),
                        top = min(lassoRectStartY, lassoRectEndY),
                        right = max(lassoRectStartX, lassoRectEndX),
                        bottom = max(lassoRectStartY, lassoRectEndY)
                    )
                    if (rect.width > 4f && rect.height > 4f) {
                        callbacks?.onLassoRectCompleted(rect)
                    } else {
                        val hitText = page.textBoxes.sortedBy { it.zIndex }.lastOrNull { it.tightTextBounds().expanded(4f).contains(px, py) }
                        val hitImg = page.images.sortedBy { it.zIndex }.lastOrNull { it.bounds().expanded(3f).contains(px, py) }
                        when {
                            hitText != null && (hitImg == null || hitText.zIndex >= hitImg.zIndex) ->
                                callbacks?.onTextBoxSelected(hitText)
                            hitImg != null ->
                                callbacks?.onImageTapped(hitImg.id)
                        }
                    }
                    invalidate()
                }
                if (isDraggingLassoPolygon) {
                    isDraggingLassoPolygon = false
                    val poly = lassoPolygon.toList()
                    lassoPolygon.clear()
                    if (poly.size >= 3) {
                        callbacks?.onLassoCompleted(poly)
                    } else {
                        val hitText = page.textBoxes.sortedBy { it.zIndex }.lastOrNull { it.tightTextBounds().expanded(4f).contains(px, py) }
                        val hitImg = page.images.sortedBy { it.zIndex }.lastOrNull { it.bounds().expanded(3f).contains(px, py) }
                        when {
                            hitText != null && (hitImg == null || hitText.zIndex >= hitImg.zIndex) ->
                                callbacks?.onTextBoxSelected(hitText)
                            hitImg != null ->
                                callbacks?.onImageTapped(hitImg.id)
                        }
                    }
                    invalidate()
                }
                if (draggingPostSnapVertexIdx >= 0) {
                    draggingPostSnapVertexIdx = -1
                    invalidate()
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true
    }

    private fun handleSingleFingerPan(event: MotionEvent) {
        val (px, py) = viewToPage(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hitTape = page.maskTapes.lastOrNull { it.bounds().expanded(6f).contains(px, py) }
                val zr = zoomBoxTargetRect
                if (hitTape != null) {
                    tapCandidateTextBox = null
                    callbacks?.onMaskTapeToggle(hitTape.id)
                } else if (zr != null && hypot(px - zr.right, py - zr.bottom) <= (22f * resources.displayMetrics.density / zoomScale.coerceAtLeast(0.25f)).coerceIn(12f, 28f)) {
                    tapCandidateTextBox = null
                    isResizingZoomTargetCorner = true
                    zoomDragLastX = px
                    zoomDragLastY = py
                } else if (zr != null && isNearZoomTargetBox(px, py, zr)) {
                    tapCandidateTextBox = null
                    isDraggingZoomTarget = true
                    zoomDragLastX = px
                    zoomDragLastY = py
                } else {
                    tapCandidateTextBox = if (!isReadOnlyMode) {
                        page.textBoxes.lastOrNull { it.tightTextBounds().expanded(3f).contains(px, py) }
                    } else {
                        null
                    }
                    stopMomentumScroll()
                    tapDownViewX = event.x
                    tapDownViewY = event.y
                    tapDownTimeMs = event.eventTime
                    lastPanFocusX = event.x
                    lastPanFocusY = event.y
                    panVelX = 0f
                    panVelY = 0f
                    lastPanTimeNs = System.nanoTime()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (isResizingZoomTargetCorner) {
                    zoomBoxTargetRect?.let { zr ->
                        val newRight = px.coerceIn(zr.left + 32f, page.widthPt)
                        val newBottom = py.coerceIn(zr.top + 24f, page.heightPt)
                        callbacks?.onZoomTargetMoved(RectBounds(zr.left, zr.top, newRight, newBottom))
                    }
                } else if (isDraggingZoomTarget) {
                    val dx = px - zoomDragLastX
                    val dy = py - zoomDragLastY
                    zoomDragLastX = px
                    zoomDragLastY = py
                    zoomBoxTargetRect?.let { zr ->
                        val newLeft = (zr.left + dx).coerceIn(0f, max(0f, page.widthPt - zr.width))
                        val newTop = (zr.top + dy).coerceIn(0f, max(0f, page.heightPt - zr.height))
                        callbacks?.onZoomTargetMoved(
                            RectBounds(newLeft, newTop, newLeft + zr.width, newTop + zr.height)
                        )
                    }
                } else {
                    val dx = event.x - lastPanFocusX
                    val dy = event.y - lastPanFocusY
                    val now = System.nanoTime()
                    val dt = ((now - lastPanTimeNs) / 1_000_000_000f).coerceAtLeast(0.004f)
                    panVelX = panVelX * 0.4f + (dx / dt) * 0.6f
                    panVelY = panVelY * 0.4f + (dy / dt) * 0.6f
                    lastPanTimeNs = now
                    if (!isZoomLocked) {
                        panX += dx
                    }
                    panY += dy
                    clampPan()
                    lastPanFocusX = event.x
                    lastPanFocusY = event.y
                    checkContinuousScrollPageSwitch()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasZoomDrag = isDraggingZoomTarget || isResizingZoomTargetCorner
                isDraggingZoomTarget = false
                isResizingZoomTargetCorner = false
                val tapTb = tapCandidateTextBox
                tapCandidateTextBox = null
                val endVx = panVelX
                val endVy = panVelY
                panVelX = 0f
                panVelY = 0f
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val dist = hypot(event.x - tapDownViewX, event.y - tapDownViewY)
                    val dur = event.eventTime - tapDownTimeMs
                    if (!isReadOnlyMode && dist < 12f && dur < 260L) {
                        if (tapTb != null) {
                            callbacks?.onTextBoxSelected(tapTb)
                        } else {
                            val hitImg = page.images.sortedBy { it.zIndex }.lastOrNull { it.bounds().contains(px, py) }
                            if (hitImg != null) {
                                callbacks?.onImageTapped(hitImg.id)
                            }
                        }
                    } else if (!wasZoomDrag && dist >= 12f) {
                        startMomentumScroll(endVx, endVy)
                    }
                }
            }
        }
    }

    private fun hitRectEdgeHandle(px: Float, py: Float, bounds: RectBounds): ResizeAxis {
        val hitR = (20f / zoomScale).coerceIn(10f, 34f)
        return when {
            hypot(px - bounds.centerX, py - bounds.top) <= hitR -> ResizeAxis.TOP
            hypot(px - bounds.centerX, py - bounds.bottom) <= hitR -> ResizeAxis.BOTTOM
            hypot(px - bounds.left, py - bounds.centerY) <= hitR -> ResizeAxis.LEFT
            hypot(px - bounds.right, py - bounds.centerY) <= hitR -> ResizeAxis.RIGHT
            else -> ResizeAxis.NONE
        }
    }

    private fun sampleEyedropperPixel(pageX: Float, pageY: Float) {
        val snap = eyedropperSnapshot ?: return
        val sx = (pageX / page.widthPt.coerceAtLeast(1f) * snap.width).toInt().coerceIn(0, snap.width - 1)
        val sy = (pageY / page.heightPt.coerceAtLeast(1f) * snap.height).toInt().coerceIn(0, snap.height - 1)
        val raw = snap.getPixel(sx, sy)
        eyedropperPreviewColor = (0xFF shl 24) or (raw and 0x00FFFFFF)
    }

    private fun startDrawing(event: MotionEvent, isStylus: Boolean, pointerIndex: Int = 0) {
        isDrawing = true
        snappedShape = null
        val isHighlighter = activeTool == ActiveTool.HIGHLIGHTER
        val penType = if (isHighlighter) PenType.HIGHLIGHTER else penSettings.penType
        val color = if (isHighlighter) highlighterSettings.colorArgb else penSettings.colorArgb
        val width = if (isHighlighter) highlighterSettings.widthPt else penSettings.widthPt
        val alpha = if (isHighlighter) highlighterSettings.alpha else penSettings.alpha

        stabilizer = StrokeStabilizer(
            config = stabilizationConfig,
            penType = penType,
            baseWidth = width,
            isStylusInput = isStylus && inputMode != InputMode.FINGER
        )

        val (rawPx, rawPy) = viewToPage(event.getX(pointerIndex), event.getY(pointerIndex))
        isSnappingToRulerEdge = false
        val (px, py) = if (rulerVisible) {
            val (lx, ly) = pageToRulerLocal(rawPx, rawPy)
            if (lx in (-rulerHalfLen - 10f)..(rulerHalfLen + 10f) &&
                kotlin.math.abs(ly - (-rulerHalfThickness)) <= 16f
            ) {
                isSnappingToRulerEdge = true
                rulerLocalToPage(lx, -rulerHalfThickness - width * 0.5f)
            } else {
                rawPx to rawPy
            }
        } else {
            rawPx to rawPy
        }
        straightLineStartX = px
        straightLineStartY = py
        val pts = stabilizer!!.addRawPoint(px, py, event.getPressure(pointerIndex), event.eventTime)
        activeStroke = Stroke(
            penType = penType,
            colorArgb = color,
            baseWidth = width,
            alpha = alpha,
            points = pts,
            lineStyle = if (penType == PenType.HIGHLIGHTER) com.usefulnote.app.model.StrokeLineStyle.SOLID else penSettings.lineStyle
        )
        holdAnchorX = px
        holdAnchorY = py
        lastMoveTimeMs = event.eventTime
        invalidate()
    }

    private fun continueDrawing(event: MotionEvent, pointerIndex: Int = 0) {
        val stab = stabilizer ?: return
        val stroke = activeStroke ?: return
        val (px, py) = viewToPage(event.getX(pointerIndex), event.getY(pointerIndex))

        // Snap cleanly along the ruler's top edge when drawing against the ruler
        if (isSnappingToRulerEdge && rulerVisible) {
            val (lx, _) = pageToRulerLocal(px, py)
            val (ex, ey) = rulerLocalToPage(lx, -rulerHalfThickness - stroke.baseWidth * 0.5f)
            activeStroke = stroke.copy(
                points = ShapeRecognizer.generateLinePoints(
                    straightLineStartX, straightLineStartY, ex, ey, stroke.baseWidth
                ),
                isShapeSnapped = true
            )
            invalidate()
            return
        }

        // Dedicated Shape Tool: live drag preview for Rectangle and Ellipse modes
        if (activeTool == ActiveTool.SHAPE &&
            (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.RECTANGLE ||
                shapeToolMode == com.usefulnote.app.model.ShapeToolMode.ELLIPSE)
        ) {
            val pts = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.RECTANGLE) {
                ShapeRecognizer.buildDragRectPoints(straightLineStartX, straightLineStartY, px, py, stroke.baseWidth)
            } else {
                ShapeRecognizer.buildDragEllipsePoints(straightLineStartX, straightLineStartY, px, py, stroke.baseWidth)
            }
            activeStroke = stroke.copy(
                points = pts,
                isShapeSnapped = true,
                fillAlpha = if (autoFillClosedShapes) 0.22f else 0f
            )
            invalidate()
            return
        }

        // Straight-line lock mode for Highlighter
        if (activeTool == ActiveTool.HIGHLIGHTER && highlighterSettings.straightLineMode) {
            val dx = px - straightLineStartX
            val dy = py - straightLineStartY
            val dist = hypot(dx, dy)
            val (ex, ey) = if (dist > 6f) {
                val deg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble()))
                val nearest45 = kotlin.math.round(deg / 45.0) * 45.0
                if (kotlin.math.abs(deg - nearest45) <= 8.0) {
                    val rad = Math.toRadians(nearest45)
                    (straightLineStartX + dist * kotlin.math.cos(rad).toFloat()) to
                        (straightLineStartY + dist * kotlin.math.sin(rad).toFloat())
                } else {
                    px to py
                }
            } else {
                px to py
            }
            activeStroke = stroke.copy(
                points = ShapeRecognizer.generateLinePoints(
                    straightLineStartX, straightLineStartY, ex, ey, stroke.baseWidth
                ),
                isShapeSnapped = true
            )
            invalidate()
            return
        }

        // If already snapped to a line/curve/arrow, let user live-drag the endpoint (with magnetic endpoint snap)!
        val snapped = snappedShape
        if (snapped != null) {
            val adjusted = ShapeRecognizer.snapLineToExistingEndpoints(
                ShapeRecognizer.adjustSnappedShape(snapped, px, py),
                page.strokes,
                stroke.baseWidth
            )
            snappedShape = adjusted
            activeStroke = stroke.copy(points = adjusted.points, isShapeSnapped = true, shapeLabel = adjusted.kind.labelJa)
            invalidate()
            return
        }

        // Feed all high-frequency historical points first
        var latestPts = stroke.points
        for (h in 0 until event.historySize) {
            val (hx, hy) = viewToPage(event.getHistoricalX(pointerIndex, h), event.getHistoricalY(pointerIndex, h))
            latestPts = stab.addRawPoint(
                hx,
                hy,
                event.getHistoricalPressure(pointerIndex, h),
                event.getHistoricalEventTime(h)
            )
        }
        latestPts = stab.addRawPoint(px, py, event.getPressure(pointerIndex), event.eventTime)
        activeStroke = stroke.copy(points = latestPts)

        // Hold-to-snap timer management: reset timer if finger moved beyond 4.5pt
        if (holdToSnapEnabled) {
            if (hypot(px - holdAnchorX, py - holdAnchorY) > 4.5f) {
                holdAnchorX = px
                holdAnchorY = py
                lastMoveTimeMs = event.eventTime
                mainHandler.removeCallbacks(holdSnapRunnable)
                mainHandler.postDelayed(holdSnapRunnable, holdToSnapDelayMs)
            }
        }
        invalidate()
    }

    private fun triggerHoldToSnap() {
        if (!isDrawing || snappedShape != null) return
        val stroke = activeStroke ?: return
        val sb = stroke.bounds()
        // Pen-mode PDF gesture annotation: stationary long-press on a PDF page enters text selection
        if (page.pdfFileName != null && activeTool == ActiveTool.PEN && (sb == null || (sb.width < 12f && sb.height < 12f))) {
            isDrawing = false
            activeStroke = null
            stabilizer = null
            isPdfTextSelecting = true
            pdfSelectStartX = holdAnchorX
            pdfSelectStartY = holdAnchorY
            pdfSelectEndX = holdAnchorX
            pdfSelectEndY = holdAnchorY
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
            return
        }
        val rawRecognized = ShapeRecognizer.recognize(stroke.points, stroke.baseWidth) ?: return
        val recognized = ShapeRecognizer.snapLineToExistingEndpoints(rawRecognized, page.strokes, stroke.baseWidth)
        snappedShape = recognized
        val shouldFill = autoFillClosedShapes && ShapeRecognizer.isClosedShape(recognized.kind)
        activeStroke = stroke.copy(
            points = recognized.points,
            isShapeSnapped = true,
            shapeLabel = recognized.kind.labelJa,
            fillAlpha = if (shouldFill) 0.22f else 0f
        )
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        callbacks?.onShapeSnappedFeedback(recognized.kind.labelJa)
        invalidate()
    }

    private fun finishDrawing() {
        isDrawing = false
        val wasRulerSnap = isSnappingToRulerEdge
        isSnappingToRulerEdge = false
        val stroke = activeStroke ?: return
        val snapped = snappedShape
        val visualScale = (zoomScale / resources.displayMetrics.density).coerceAtLeast(0.25f)
        val finalStroke = if (activeTool == ActiveTool.SHAPE) {
            val rawPts = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW ||
                shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE
            ) {
                stabilizer?.finishStroke() ?: stroke.points
            } else {
                stroke.points
            }
            // Allow scratch-to-erase in shape tool (line/curve & curve-specialized modes) when overlapping existing strokes
            val rawStrokeCandidate = stroke.copy(points = rawPts, isShapeSnapped = false)
            val isShapeScratch = (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW ||
                shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE) &&
                ShapeRecognizer.isScratchOutGesture(rawPts, visualScale) &&
                run {
                    val sb = rawStrokeCandidate.bounds()?.expanded(4f) ?: return@run false
                    page.strokes.any { existing ->
                        val eb = existing.bounds() ?: return@any false
                        eb.left <= sb.right && eb.right >= sb.left && eb.top <= sb.bottom && eb.bottom >= sb.top &&
                            existing.points.any { pt -> sb.contains(pt.x, pt.y) }
                    }
                }
            if (isShapeScratch) {
                rawStrokeCandidate
            } else {
                val (shapePts, isClosed) = ShapeRecognizer.finalizeShapeToolPoints(
                    rawPoints = rawPts,
                    mode = shapeToolMode,
                    arrowMode = shapeArrowMode,
                    baseWidth = stroke.baseWidth,
                    curvePreset = shapeCurvePreset
                )
                stroke.copy(
                    penType = PenType.BALLPOINT,
                    points = shapePts,
                    isShapeSnapped = true,
                    fillAlpha = if (isClosed && autoFillClosedShapes) 0.22f else 0f
                )
            }
        } else if (snapped != null || wasRulerSnap || (activeTool == ActiveTool.HIGHLIGHTER && highlighterSettings.straightLineMode)) {
            stroke
        } else {
            val finalPts = stabilizer?.finishStroke() ?: stroke.points
            stroke.copy(points = finalPts)
        }
        activeStroke = null
        stabilizer = null
        snappedShape = null
        if (finalStroke.points.isNotEmpty()) {
            callbacks?.onStrokeCompletedWithScale(finalStroke, visualScale)
            if (snapped != null) {
                val verts = ShapeRecognizer.extractControlVertices(snapped.kind, finalStroke.points)
                if (verts.isNotEmpty()) {
                    postSnapStroke = finalStroke
                    postSnapKind = snapped.kind
                    postSnapVertices = verts
                }
            }
        }
        invalidate()
    }

    private fun cancelActiveToolStroke() {
        mainHandler.removeCallbacks(holdSnapRunnable)
        isDrawing = false
        isErasing = false
        isDraggingLassoPolygon = false
        isDraggingLassoRect = false
        isDraggingTape = false
        isPdfTextSelecting = false
        activeStroke = null
        stabilizer = null
        snappedShape = null
        lassoPolygon.clear()
        invalidate()
    }
}
