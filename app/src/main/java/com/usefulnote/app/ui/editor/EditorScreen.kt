package com.usefulnote.app.ui.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Switch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.zIndex
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.usefulnote.app.data.ExportAction
import com.usefulnote.app.data.ExportFormat
import com.usefulnote.app.data.ExportScope
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.DefaultPalettes
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.LassoMode
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.StabilizationLevel
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.WritingGuideStyle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    state: AppUiState,
    imageProvider: (String) -> android.graphics.Bitmap?,
    pdfThumbnailLoader: (suspend (String, Int) -> android.graphics.Bitmap?)? = null,
    pdfCropProvider: ((String, Int, RectBounds, Int, Int) -> android.graphics.Bitmap?)? = null,
    onOpenGlobalSettings: () -> Unit = {},
    onSetPageBookmark: (Int, Boolean, String) -> Unit = { _, _, _ -> },
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onInsertPageAfter: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onChangePageTemplate: (Int, PaperTemplate, PaperBackgroundColor) -> Unit,
    onSetActiveTool: (ActiveTool) -> Unit,
    onSelectPenType: (PenType) -> Unit,
    onSelectColor: (Int) -> Unit,
    onAddCustomColor: (Int) -> Unit,
    onSelectQuickWidthSlot: (Int) -> Unit,
    onUpdateQuickWidthSlot: (Int, Float) -> Unit,
    onAddPaletteColor: (Int) -> Unit,
    onRemovePaletteColor: (Int) -> Unit,
    onChangeWidth: (Float) -> Unit,
    onChangeAlpha: (Float) -> Unit,
    onToggleHighlighterStraightLine: () -> Unit,
    onSelectEraserMode: (EraserMode) -> Unit,
    onChangeEraserRadius: (Float) -> Unit,
    onSelectInputMode: (InputMode) -> Unit,
    onSelectStabilizationLevel: (StabilizationLevel) -> Unit,
    onUpdateStabilization: ((StabilizationConfig) -> StabilizationConfig) -> Unit,
    onToggleHoldToSnap: (Boolean) -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleBottomToolbar: () -> Unit,
    onCycleWritingGuide: () -> Unit,
    onToggleZoomBox: () -> Unit,
    onToggleZoomAutoAdvance: () -> Unit,
    onCycleZoomScale: () -> Unit,
    onZoomStepLeft: () -> Unit,
    onZoomStepRight: () -> Unit,
    onZoomNewLine: () -> Unit,
    onZoomTargetMoved: (RectBounds) -> Unit,
    onStrokeCompleted: (Stroke) -> Unit,
    onStrokeCompletedWithScale: (Stroke, Float) -> Unit = { s, _ -> onStrokeCompleted(s) },
    onGestureAction: (com.usefulnote.app.model.GestureAction, () -> Unit) -> Unit = { _, _ -> },
    onEraseAt: (Float, Float, Float, EraserMode) -> Unit,
    onEraseFinished: () -> Unit,
    onLassoCompleted: (List<Pair<Float, Float>>) -> Unit,
    onLassoRectCompleted: (RectBounds) -> Unit,
    onSelectLassoMode: (LassoMode) -> Unit,
    onToggleLassoFullEnclosure: (Boolean) -> Unit = {},
    onSelectionMoved: (Float, Float) -> Unit,
    onSelectionScaled: (Float, Float, Float) -> Unit,
    onSelectionScaledXY: (Float, Float, Float, Float, Boolean) -> Unit = { _, _, _, _, _ -> },
    onSelectionRotated: (Float, Float, Float) -> Unit,
    onQuickScaleSelection: (Float) -> Unit,
    onRecolorSelection: (Int) -> Unit,
    onRestyleSelectionWidth: (Float) -> Unit = {},
    onSmartPaste: () -> Unit = {},
    onCropAndPasteSelection: () -> Unit,
    onSelectionCleared: () -> Unit,
    onDuplicateSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    onDuplicateSelectedPages: (Set<Int>) -> Unit = {},
    onRotateSelectedPages: (Set<Int>) -> Unit = {},
    onDeleteSelectedPages: (Set<Int>) -> Unit = {},
    onClearCurrentPage: () -> Unit = {},
    onAddTextBox: (String, Float, Float, Float, Int, Boolean, String?) -> Unit,
    onUpdateTextBox: (String, String, Float, Int, Boolean, String?) -> Unit = { _, _, _, _, _, _ -> },
    onSaveTextBoxItem: (com.usefulnote.app.model.TextBoxItem) -> Unit = { item ->
        onAddTextBox(item.text, item.x, item.y, item.fontSizePt, item.colorArgb, item.isVertical, item.linkUrl)
    },
    onDeleteTextBox: (String) -> Unit = {},
    onOpenHyperlink: (String) -> Unit = {},
    onGroupSelection: () -> Unit = {},
    onUngroupSelection: () -> Unit = {},
    onCropSelectedImage: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onMaskTapeCreated: (RectBounds) -> Unit,
    onMaskTapeToggle: (String) -> Unit,
    onSetAllMaskTapesRevealed: (Boolean) -> Unit,
    onPickImageFromGallery: () -> Unit,
    onPasteImageFromClipboard: () -> Unit,
    onShapeSnappedFeedback: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onRecognizeNotebookText: () -> Unit = {},
    onRecognizeLassoToText: () -> Unit = {},
    onApplyOcrText: (String, Boolean) -> Unit = { _, _ -> },
    onDismissOcrDialog: () -> Unit = {},
    onCopyOcrText: (String) -> Unit = {},
    onSelectLineStyle: (com.usefulnote.app.model.StrokeLineStyle) -> Unit = {},
    onExpandMargins: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onSwitchTab: (String) -> Unit = {},
    onOpenNotebookInTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onImageTapped: (String) -> Unit = {},
    onSelectTextBoxById: (String) -> Unit = {},
    onReorderSelectionLayer: (com.usefulnote.app.model.LayerOrderAction) -> Unit = {},
    onReorderTextBoxLayer: (String, com.usefulnote.app.model.LayerOrderAction) -> Unit = { _, _ -> },
    onInsertSticker: (com.usefulnote.app.model.StickerItem) -> Unit = {},
    onSaveSelectionAsSticker: (String, String) -> Unit = { _, _ -> },
    onCreateTextSticker: (String, String, Float, Int, Boolean, String) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteSticker: (String) -> Unit = {},
    onStylusSideButtonClicked: (Boolean) -> Unit = {},
    onSelectStylusSideButton: (com.usefulnote.app.model.StylusButtonAction) -> Unit = {},
    onSelectStylusDoubleTap: (com.usefulnote.app.model.StylusButtonAction) -> Unit = {},
    onSelectFingerRole: (com.usefulnote.app.model.FingerRole) -> Unit = {},
    onToggleAutoFillClosedShapes: (Boolean) -> Unit = {},
    onToggleZoomLock: (Boolean) -> Unit = {},
    onUpdateQuickPresetSlot: (Int, Float, Int?, com.usefulnote.app.model.StrokeLineStyle) -> Unit = { idx, w, _, _ -> onUpdateQuickWidthSlot(idx, w) },
    onSaveCurrentToQuickPreset: (Int) -> Unit = {},
    onSelectStabilizationLevelForPen: (PenType, StabilizationLevel) -> Unit = { _, lvl -> onSelectStabilizationLevel(lvl) },
    onUpdateStabilizationForPen: (PenType, (StabilizationConfig) -> StabilizationConfig) -> Unit = { _, fn -> onUpdateStabilization(fn) },
    onStrokeUpdated: (Stroke) -> Unit = {},
    onToggleDualView: () -> Unit = {},
    onSelectSecondaryPage: (Int) -> Unit = {},
    onSecondaryStrokeCompleted: (Stroke) -> Unit = {},
    onSecondaryEraseAt: (Float, Float, Float, EraserMode) -> Unit = { _, _, _, _ -> },
    onPdfTextRegionSelected: (RectBounds) -> Unit = {},
    onDismissPdfGesture: () -> Unit = {},
    onApplyPdfHighlight: () -> Unit = {},
    onApplyPdfUnderline: () -> Unit = {},
    onSearchPdfTextWeb: (String) -> Unit = {},
    onExport: (ExportFormat, ExportScope, ExportAction, Boolean, Boolean, Boolean, Set<Int>, String, Boolean, Boolean) -> Unit
) {
    val notebook = state.currentNotebook ?: return
    val page = state.currentPage ?: return

    var showPenSheet by remember { mutableStateOf(false) }
    var penSheetInitialTab by remember { mutableIntStateOf(0) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showPageManager by remember { mutableStateOf(false) }
    var showPageSidebar by remember { mutableStateOf(false) }
    var showRecolorDialog by remember { mutableStateOf(false) }
    var showImageCropDialog by remember { mutableStateOf(false) }
    var showTabMenu by remember { mutableStateOf(false) }
    var showAddTabDialog by remember { mutableStateOf(false) }
    var showMarginExpandDialog by remember { mutableStateOf(false) }
    var showStickerSheet by remember { mutableStateOf(false) }
    var showSaveStickerDialog by remember { mutableStateOf(false) }
    var showLayerMenu by remember { mutableStateOf(false) }
    val latestState by androidx.compose.runtime.rememberUpdatedState(state)
    var editingTextBox by remember { mutableStateOf<com.usefulnote.app.model.TextBoxItem?>(null) }
    var inlineTextFieldValue by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    var inlineEditorViewPos by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var canvasPanX by remember { mutableFloatStateOf(0f) }
    var canvasPanY by remember { mutableFloatStateOf(0f) }
    var canvasZoomScale by remember { mutableFloatStateOf(1f) }
    var textBarOffsetX by remember { mutableFloatStateOf(0f) }
    var textBarOffsetY by remember { mutableFloatStateOf(0f) }
    var emptyLongPressMenu by remember { mutableStateOf<Triple<Float, Float, Pair<Float, Float>>?>(null) }
    var showTextPopover by remember { mutableStateOf(false) }
    var textFontFamily by remember { mutableStateOf("SYSTEM") }
    var textFontSize by remember { mutableFloatStateOf(16f) }
    var textColor by remember { mutableIntStateOf(state.penSettings.colorArgb) }
    var textIsBold by remember { mutableStateOf(false) }
    var textIsItalic by remember { mutableStateOf(false) }
    var textIsUnderline by remember { mutableStateOf(false) }
    var textIsVertical by remember { mutableStateOf(false) }
    var textListStyle by remember { mutableStateOf("NONE") }
    var lassoViewRect by remember { mutableStateOf<RectBounds?>(null) }
    var showNotebookSearch by remember { mutableStateOf(false) }
    var rulerVisible by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var isPresentationMode by remember { mutableStateOf(false) }
    var presentationMirrorMode by remember { mutableStateOf(PresentationMirrorMode.PRESENTER_PAGE) }
    var showPresentationMirrorDialog by remember { mutableStateOf(false) }
    val hideEditorChrome = isPresentationMode && presentationMirrorMode != PresentationMirrorMode.FULL_SCREEN
    var shapeToolMode by remember { mutableStateOf(com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW) }
    var shapeArrowMode by remember { mutableStateOf(com.usefulnote.app.model.ShapeArrowMode.NONE) }
    var shapeCurvePreset by remember { mutableStateOf(com.usefulnote.app.model.MathCurvePreset.PARABOLA) }
    var showShapeSettingsPopup by remember { mutableStateOf(false) }
    var showCurvePresetPopup by remember { mutableStateOf(false) }
    var showShapeWidthPopup by remember { mutableStateOf(false) }
    var shapeBarOffsetX by remember { mutableFloatStateOf(0f) }
    var shapeBarOffsetY by remember { mutableFloatStateOf(0f) }
    var undoBarOffsetX by remember { mutableFloatStateOf(0f) }
    var undoBarOffsetY by remember { mutableFloatStateOf(0f) }
    var isReadOnlyMode by remember { mutableStateOf(false) }
    var isEyedropperMode by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var showStudyTimer by remember { mutableStateOf(false) }
    var fitToScreenVersion by remember { mutableIntStateOf(0) }
    var canvasZoomPercent by remember { mutableIntStateOf(100) }
    var exportInitialScope by remember { mutableStateOf(ExportScope.CURRENT_PAGE) }
    var exportInitialFormat by remember { mutableStateOf(ExportFormat.PDF) }
    var exportSelectedPageIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showPasteMenu by remember { mutableStateOf(false) }

    fun adjustAndroidTextSpans(
        oldText: String,
        newText: String,
        spans: List<com.usefulnote.app.model.TextStyleSpan>
    ): List<com.usefulnote.app.model.TextStyleSpan> {
        if (spans.isEmpty()) return emptyList()
        val oldLen = oldText.length
        val newLen = newText.length
        val delta = newLen - oldLen
        var prefix = 0
        val minLen = minOf(oldLen, newLen)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++
        var oldEnd = oldLen
        var newEnd = newLen
        while (oldEnd > prefix && newEnd > prefix && oldText[oldEnd - 1] == newText[newEnd - 1]) {
            oldEnd--
            newEnd--
        }
        return spans.mapNotNull { sp ->
            var s = sp.start
            var e = sp.end
            if (e <= prefix) {
                // before edit
            } else if (s >= oldEnd) {
                s += delta
                e += delta
            } else {
                if (s > prefix) s = minOf(newEnd, s)
                if (e >= oldEnd) e += delta else e = minOf(newEnd, e)
            }
            s = s.coerceIn(0, newLen)
            e = e.coerceIn(0, newLen)
            if (e > s) sp.copy(start = s, end = e) else null
        }
    }

    fun openInlineTextBox(tb: com.usefulnote.app.model.TextBoxItem, viewPos: Pair<Float, Float>?) {
        textFontFamily = tb.fontFamily
        textFontSize = tb.fontSizePt
        textColor = tb.colorArgb
        textIsBold = tb.isBold
        textIsItalic = tb.isItalic
        textIsUnderline = tb.isUnderline
        textIsVertical = tb.isVertical
        textListStyle = tb.listStyle
        editingTextBox = tb
        inlineTextFieldValue = androidx.compose.ui.text.input.TextFieldValue(
            text = tb.text,
            selection = androidx.compose.ui.text.TextRange(tb.text.length)
        )
        inlineEditorViewPos = viewPos
    }

    fun applyAndroidTextStyle(
        fontFamily: String? = null,
        fontSizePt: Float? = null,
        colorArgb: Int? = null,
        isBold: Boolean? = null,
        isItalic: Boolean? = null,
        isUnderline: Boolean? = null,
        isVertical: Boolean? = null,
        listStyle: String? = null
    ) {
        if (fontFamily != null) textFontFamily = fontFamily
        if (fontSizePt != null) textFontSize = fontSizePt
        if (colorArgb != null) textColor = colorArgb
        if (isBold != null) textIsBold = isBold
        if (isItalic != null) textIsItalic = isItalic
        if (isUnderline != null) textIsUnderline = isUnderline
        if (isVertical != null) textIsVertical = isVertical
        if (listStyle != null) textListStyle = listStyle

        val cur = editingTextBox
        if (cur == null) {
            val selId = if (state.lassoSelection.textBoxIds.size == 1 &&
                state.lassoSelection.strokeIds.isEmpty() &&
                state.lassoSelection.imageIds.isEmpty()
            ) state.lassoSelection.textBoxIds.first() else null
            val selTb = selId?.let { id -> page.textBoxes.firstOrNull { it.id == id } } ?: return
            onSaveTextBoxItem(
                selTb.copy(
                    fontFamily = fontFamily ?: selTb.fontFamily,
                    fontSizePt = fontSizePt ?: selTb.fontSizePt,
                    colorArgb = colorArgb ?: selTb.colorArgb,
                    isBold = isBold ?: selTb.isBold,
                    isItalic = isItalic ?: selTb.isItalic,
                    isUnderline = isUnderline ?: selTb.isUnderline,
                    isVertical = isVertical ?: selTb.isVertical,
                    listStyle = listStyle ?: selTb.listStyle
                )
            )
            return
        }
        val hasCharChange = fontFamily != null || fontSizePt != null || colorArgb != null ||
            isBold != null || isItalic != null || isUnderline != null
        val sel = inlineTextFieldValue.selection
        val selStart = sel.min.coerceIn(0, cur.text.length)
        val selEnd = sel.max.coerceIn(selStart, cur.text.length)

        if (selEnd > selStart && hasCharChange) {
            // Apply ONLY to the blue selected text range!
            val newSpan = com.usefulnote.app.model.TextStyleSpan(
                start = selStart,
                end = selEnd,
                fontFamily = fontFamily,
                fontSizePt = fontSizePt,
                colorArgb = colorArgb,
                isBold = isBold,
                isItalic = isItalic,
                isUnderline = isUnderline
            )
            editingTextBox = cur.copy(spans = cur.spans + newSpan)
        } else {
            // No range selected -> apply to the entire TextBox
            val cleanedSpans = if (hasCharChange && cur.spans.isNotEmpty()) {
                cur.spans.mapNotNull { sp ->
                    val updated = sp.copy(
                        fontFamily = if (fontFamily != null) null else sp.fontFamily,
                        fontSizePt = if (fontSizePt != null) null else sp.fontSizePt,
                        colorArgb = if (colorArgb != null) null else sp.colorArgb,
                        isBold = if (isBold != null) null else sp.isBold,
                        isItalic = if (isItalic != null) null else sp.isItalic,
                        isUnderline = if (isUnderline != null) null else sp.isUnderline
                    )
                    if (updated.fontFamily != null || updated.fontSizePt != null || updated.colorArgb != null ||
                        updated.isBold != null || updated.isItalic != null || updated.isUnderline != null
                    ) updated else null
                }
            } else cur.spans
            editingTextBox = cur.copy(
                fontFamily = fontFamily ?: cur.fontFamily,
                fontSizePt = fontSizePt ?: cur.fontSizePt,
                colorArgb = colorArgb ?: cur.colorArgb,
                isBold = isBold ?: cur.isBold,
                isItalic = isItalic ?: cur.isItalic,
                isUnderline = isUnderline ?: cur.isUnderline,
                isVertical = isVertical ?: cur.isVertical,
                listStyle = listStyle ?: cur.listStyle,
                spans = cleanedSpans
            )
        }
    }

    fun commitInlineTextBox() {
        val current = editingTextBox ?: return
        editingTextBox = null
        inlineEditorViewPos = null
        inlineTextFieldValue = androidx.compose.ui.text.input.TextFieldValue("")
        if (current.text.isNotBlank() || page.textBoxes.any { it.id == current.id }) {
            onSaveTextBoxItem(current)
        }
    }

    fun startNewInlineTextBox(pageX: Float, pageY: Float, viewX: Float?, viewY: Float?) {
        commitInlineTextBox()
        val tb = com.usefulnote.app.model.TextBoxItem(
            text = "",
            x = pageX,
            y = pageY,
            width = 220f,
            fontSizePt = textFontSize,
            colorArgb = textColor,
            isVertical = textIsVertical,
            fontFamily = textFontFamily,
            isBold = textIsBold,
            isItalic = textIsItalic,
            isUnderline = textIsUnderline,
            listStyle = textListStyle
        )
        openInlineTextBox(tb, if (viewX != null && viewY != null) viewX to viewY else null)
    }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2400L)
            onDismissBanner()
        }
    }

    val canvasCallbacks = remember {
        object : NoteCanvasCallbacks {
            override fun onStrokeCompleted(stroke: Stroke) = onStrokeCompleted(stroke)
            override fun onStrokeCompletedWithScale(stroke: Stroke, visualScale: Float) =
                onStrokeCompletedWithScale(stroke, visualScale)
            override fun onStrokeUpdated(stroke: Stroke) = onStrokeUpdated(stroke)
            override fun onEraseAt(pageX: Float, pageY: Float, radiusPt: Float, mode: EraserMode) =
                onEraseAt(pageX, pageY, radiusPt, mode)
            override fun onEraseGestureFinished() = onEraseFinished()
            override fun onLassoCompleted(polygon: List<Pair<Float, Float>>) = onLassoCompleted(polygon)
            override fun onLassoRectCompleted(rect: RectBounds) = onLassoRectCompleted(rect)
            override fun onSelectionMoved(dx: Float, dy: Float) = onSelectionMoved(dx, dy)
            override fun onSelectionScaled(pivotX: Float, pivotY: Float, scale: Float) =
                onSelectionScaled(pivotX, pivotY, scale)
            override fun onSelectionScaledXY(
                pivotX: Float,
                pivotY: Float,
                scaleX: Float,
                scaleY: Float,
                preserveStrokeWidth: Boolean
            ) = onSelectionScaledXY(pivotX, pivotY, scaleX, scaleY, preserveStrokeWidth)
            override fun onSelectionRotated(pivotX: Float, pivotY: Float, angleDeg: Float) =
                onSelectionRotated(pivotX, pivotY, angleDeg)
            override fun onSelectionCleared() {
                lassoViewRect = null
                onSelectionCleared()
            }
            override fun onSelectionViewRectChanged(leftPx: Float, topPx: Float, rightPx: Float, bottomPx: Float) {
                lassoViewRect = RectBounds(leftPx, topPx, rightPx, bottomPx)
            }
            override fun onShapeSnappedFeedback(labelJa: String) = onShapeSnappedFeedback("${labelJa}に補正しました")
            override fun onZoomTargetMoved(newRect: RectBounds) = onZoomTargetMoved(newRect)
            override fun onTextBoxTap(pageX: Float, pageY: Float) {
                startNewInlineTextBox(pageX, pageY, null, null)
            }
            override fun onTextBoxTapWithView(pageX: Float, pageY: Float, viewX: Float, viewY: Float) {
                startNewInlineTextBox(pageX, pageY, viewX, viewY)
            }
            override fun onEmptyAreaLongPress(viewX: Float, viewY: Float, pageX: Float, pageY: Float) {
                emptyLongPressMenu = Triple(viewX, viewY, pageX to pageY)
            }
            override fun onTextBoxSelected(textBox: com.usefulnote.app.model.TextBoxItem) {
                val st = latestState
                val alreadySelected = st.lassoSelection.textBoxIds == setOf(textBox.id) &&
                    st.lassoSelection.strokeIds.isEmpty() &&
                    st.lassoSelection.imageIds.isEmpty()
                if (st.activeTool == ActiveTool.TEXT || alreadySelected) {
                    openInlineTextBox(textBox, lassoViewRect?.let { it.left to it.top })
                } else {
                    onSelectTextBoxById(textBox.id)
                }
            }
            override fun onImageTapped(imageId: String) = onImageTapped(imageId)
            override fun onHyperlinkTapped(linkTarget: String) = onOpenHyperlink(linkTarget)
            override fun onStylusSideButtonClicked(isDoubleTap: Boolean) = onStylusSideButtonClicked(isDoubleTap)
            override fun onPdfTextRegionSelected(region: RectBounds) = onPdfTextRegionSelected(region)
            override fun onMaskTapeCreated(rect: RectBounds) = onMaskTapeCreated(rect)
            override fun onMaskTapeToggle(tapeId: String) = onMaskTapeToggle(tapeId)
            override fun onTwoFingerTapUndo() = onGestureAction(latestState.preferences.twoFingerTapAction) { fitToScreenVersion++ }
            override fun onThreeFingerTapRedo() = onGestureAction(latestState.preferences.threeFingerTapAction) { fitToScreenVersion++ }
            override fun onThreeFingerSwipeLeft() = onGestureAction(latestState.preferences.threeFingerSwipeLeftAction) { fitToScreenVersion++ }
            override fun onThreeFingerSwipeRight() = onGestureAction(latestState.preferences.threeFingerSwipeRightAction) { fitToScreenVersion++ }
        }
    }

    val toolStrip: @Composable (Modifier) -> Unit = { stripModifier ->
        Row(
            modifier = stripModifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            state.preferences.visibleToolOrder().forEach { tool ->
                when (tool) {
                    ActiveTool.PEN -> {
                        ToolChipButton(
                            icon = Icons.Default.Edit,
                            label = state.penSettings.penType.labelJa,
                            selected = state.activeTool == ActiveTool.PEN,
                            accentDotColor = state.penSettings.colorArgb,
                            onClick = {
                                if (state.activeTool == ActiveTool.PEN) {
                                    penSheetInitialTab = 0
                                    showPenSheet = true
                                } else {
                                    onSetActiveTool(ActiveTool.PEN)
                                }
                            }
                        )
                    }
                    ActiveTool.HIGHLIGHTER -> {
                        ToolChipButton(
                            icon = Icons.Default.Highlight,
                            label = "マーカー",
                            selected = state.activeTool == ActiveTool.HIGHLIGHTER,
                            accentDotColor = state.highlighterSettings.colorArgb,
                            onClick = {
                                if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                                    penSheetInitialTab = 0
                                    showPenSheet = true
                                } else {
                                    onSetActiveTool(ActiveTool.HIGHLIGHTER)
                                }
                            }
                        )
                        if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (state.highlighterSettings.straightLineMode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier.clickable(onClick = onToggleHighlighterStraightLine)
                            ) {
                                Text(
                                    text = if (state.highlighterSettings.straightLineMode) "直線:ON" else "直線:OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    ActiveTool.SHAPE -> {
                        ToolChipButton(
                            icon = Icons.Default.Category,
                            label = "図形",
                            selected = state.activeTool == ActiveTool.SHAPE,
                            accentDotColor = state.penSettings.colorArgb,
                            onClick = {
                                if (state.activeTool == ActiveTool.SHAPE) {
                                    showShapeSettingsPopup = true
                                } else {
                                    onSetActiveTool(ActiveTool.SHAPE)
                                }
                            }
                        )
                    }
                    ActiveTool.ERASER -> {
                        ToolChipButton(
                            icon = com.usefulnote.app.ui.theme.EraserVectorIcon,
                            label = "消しゴム",
                            selected = state.activeTool == ActiveTool.ERASER,
                            onClick = {
                                if (state.activeTool == ActiveTool.ERASER) {
                                    penSheetInitialTab = 0
                                    showPenSheet = true
                                } else {
                                    onSetActiveTool(ActiveTool.ERASER)
                                }
                            }
                        )
                    }
                    ActiveTool.LASSO -> {
                        var showLassoMenu by remember { mutableStateOf(false) }
                        Box {
                            ToolChipButton(
                                icon = com.usefulnote.app.ui.theme.LassoVectorIcon,
                                label = state.lassoMode.labelJa,
                                selected = state.activeTool == ActiveTool.LASSO,
                                onClick = {
                                    if (state.activeTool == ActiveTool.LASSO) {
                                        showLassoMenu = true
                                    } else {
                                        onSetActiveTool(ActiveTool.LASSO)
                                    }
                                }
                            )
                            DropdownMenu(
                                expanded = showLassoMenu,
                                onDismissRequest = { showLassoMenu = false }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "投げ縄設定",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        androidx.compose.material3.FilterChip(
                                            selected = state.lassoMode == LassoMode.FREEHAND,
                                            onClick = { onSelectLassoMode(LassoMode.FREEHAND) },
                                            label = { Text("フリーハンド") }
                                        )
                                        androidx.compose.material3.FilterChip(
                                            selected = state.lassoMode == LassoMode.RECTANGLE,
                                            onClick = { onSelectLassoMode(LassoMode.RECTANGLE) },
                                            label = { Text("四角形") }
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            "全体を囲んだもののみ選択",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        androidx.compose.material3.Switch(
                                            checked = state.preferences.lassoRequireFullEnclosure,
                                            onCheckedChange = { onToggleLassoFullEnclosure(it) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ActiveTool.TEXT -> {
                        Box {
                            ToolChipButton(
                                icon = Icons.Default.TextFields,
                                label = "テキスト",
                                selected = state.activeTool == ActiveTool.TEXT,
                                onClick = {
                                    if (state.activeTool == ActiveTool.TEXT) {
                                        showTextPopover = !showTextPopover
                                    } else {
                                        onSetActiveTool(ActiveTool.TEXT)
                                    }
                                }
                            )
                            DropdownMenu(
                                expanded = showTextPopover,
                                onDismissRequest = { showTextPopover = false }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(264.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("テキスト設定", style = MaterialTheme.typography.titleSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("SYSTEM" to "ゴシック", "SERIF" to "明朝", "MONOSPACE" to "等幅", "ROUNDED" to "丸").forEach { (key, lbl) ->
                                            FilterChip(
                                                selected = textFontFamily == key,
                                                onClick = { applyAndroidTextStyle(fontFamily = key) },
                                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    Column {
                                        Text("サイズ: ${textFontSize.roundToInt()} pt", style = MaterialTheme.typography.labelMedium)
                                        Slider(
                                            value = textFontSize,
                                            onValueChange = { sz -> applyAndroidTextStyle(fontSizePt = sz) },
                                            valueRange = 8f..40f
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(
                                            selected = textIsBold,
                                            onClick = { applyAndroidTextStyle(isBold = !textIsBold) },
                                            label = { Text("B", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                                        )
                                        FilterChip(
                                            selected = textIsItalic,
                                            onClick = { applyAndroidTextStyle(isItalic = !textIsItalic) },
                                            label = { Text("I", fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) }
                                        )
                                        FilterChip(
                                            selected = textIsUnderline,
                                            onClick = { applyAndroidTextStyle(isUnderline = !textIsUnderline) },
                                            label = { Text("U", textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline) }
                                        )
                                        FilterChip(
                                            selected = textIsVertical,
                                            onClick = { applyAndroidTextStyle(isVertical = !textIsVertical) },
                                            label = { Text("縦", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("NONE" to "なし", "BULLET" to "• 点", "NUMBERED" to "1. 数字", "CHECKLIST" to "☐").forEach { (key, lbl) ->
                                            FilterChip(
                                                selected = textListStyle == key,
                                                onClick = { applyAndroidTextStyle(listStyle = key) },
                                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DefaultPalettes.penColors.take(8).forEach { argb ->
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(argb))
                                                    .border(
                                                        width = if (textColor == argb) 2.5.dp else 1.dp,
                                                        color = if (textColor == argb) MaterialTheme.colorScheme.primary else Color(0x44000000),
                                                        shape = CircleShape
                                                    )
                                                    .clickable { applyAndroidTextStyle(colorArgb = argb) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ActiveTool.TAPE -> {
                        ToolChipButton(
                            icon = Icons.Default.VisibilityOff,
                            label = "暗記テープ",
                            selected = state.activeTool == ActiveTool.TAPE,
                            onClick = { onSetActiveTool(ActiveTool.TAPE) }
                        )
                        if (state.activeTool == ActiveTool.TAPE && page.maskTapes.isNotEmpty()) {
                            val allRevealed = page.maskTapes.all { it.isRevealed }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.clickable { onSetAllMaskTapesRevealed(!allRevealed) }
                            ) {
                                Text(
                                    text = if (allRevealed) "全隠し" else "全表示",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    ActiveTool.LASER -> {
                        ToolChipButton(
                            icon = Icons.Default.Flare,
                            label = com.usefulnote.app.ui.theme.tr("tool_LASER"),
                            selected = state.activeTool == ActiveTool.LASER,
                            onClick = { onSetActiveTool(ActiveTool.LASER) }
                        )
                    }
                    ActiveTool.HAND -> {
                        ToolChipButton(
                            icon = Icons.Default.PanTool,
                            label = com.usefulnote.app.ui.theme.tr("tool_HAND"),
                            selected = state.activeTool == ActiveTool.HAND,
                            onClick = { onSetActiveTool(ActiveTool.HAND) }
                        )
                    }
                }
            }

            Spacer(Modifier.width(2.dp))

            FilledTonalIconButton(
                onClick = {
                    penSheetInitialTab = 0
                    showPenSheet = true
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Brush, contentDescription = com.usefulnote.app.ui.theme.tr("tab_pen_color"), modifier = Modifier.size(18.dp))
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.clickable {
                    penSheetInitialTab = 1
                    showPenSheet = true
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(
                        text = "${com.usefulnote.app.ui.theme.tr("stabilizer_badge")}:${com.usefulnote.app.model.AppStrings.stabLabel(state.preferences.appLanguage, state.currentStabilization.level)}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            ToolChipButton(
                icon = Icons.Default.ZoomIn,
                label = com.usefulnote.app.ui.theme.tr("zoom_box"),
                selected = state.isZoomBoxVisible,
                onClick = onToggleZoomBox
            )

            ToolChipButton(
                icon = Icons.Default.GridOn,
                label = com.usefulnote.app.ui.theme.tr("guide"),
                selected = state.writingGuideStyle != WritingGuideStyle.NONE,
                onClick = onCycleWritingGuide
            )

            ToolChipButton(
                icon = Icons.Default.Straighten,
                label = com.usefulnote.app.ui.theme.tr("ruler"),
                selected = rulerVisible,
                onClick = { rulerVisible = !rulerVisible }
            )

            ToolChipButton(
                icon = Icons.Default.Timer,
                label = com.usefulnote.app.ui.theme.tr("timer"),
                selected = showStudyTimer,
                onClick = { showStudyTimer = !showStudyTimer }
            )

            ToolChipButton(
                icon = Icons.Default.Search,
                label = com.usefulnote.app.ui.theme.tr("ocr"),
                selected = showNotebookSearch,
                onClick = { showNotebookSearch = true }
            )

            ToolChipButton(
                icon = Icons.Default.FitScreen,
                label = com.usefulnote.app.ui.theme.tr("fit_screen"),
                selected = false,
                onClick = { fitToScreenVersion++ }
            )

            ToolChipButton(
                icon = Icons.Default.ZoomOutMap,
                label = com.usefulnote.app.ui.theme.tr("margin_expand"),
                selected = showMarginExpandDialog,
                onClick = { showMarginExpandDialog = true }
            )

            ToolChipButton(
                icon = Icons.Default.AutoAwesome,
                label = com.usefulnote.app.ui.theme.tr("sticker"),
                selected = showStickerSheet,
                onClick = { showStickerSheet = true }
            )

            ToolChipButton(
                icon = Icons.Default.VerticalSplit,
                label = "2画面",
                selected = state.isDualViewEnabled,
                onClick = onToggleDualView
            )

            ToolChipButton(
                icon = Icons.Default.Slideshow,
                label = "プレゼン",
                selected = isPresentationMode,
                onClick = {
                    showPresentationMirrorDialog = true
                }
            )

            Box {
                ToolChipButton(
                    icon = Icons.Default.AddPhotoAlternate,
                    label = "画像",
                    selected = false,
                    onClick = { showPasteMenu = true }
                )
                DropdownMenu(expanded = showPasteMenu, onDismissRequest = { showPasteMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("スマートペースト (URLカード / リンク / テキスト)") },
                        leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                        onClick = {
                            showPasteMenu = false
                            onSmartPaste()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("アルバムから画像を挿入") },
                        leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, contentDescription = null) },
                        onClick = {
                            showPasteMenu = false
                            onPickImageFromGallery()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("クリップボードから貼り付け") },
                        leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                        onClick = {
                            showPasteMenu = false
                            onPasteImageFromClipboard()
                        }
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            if (!isFullscreen && !hideEditorChrome) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                        }
                        // Zero-extra-height Multi-Tab Switcher integrated into the title slot
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (state.openTabs.size > 1) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier.clickable { showTabMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = notebook.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (state.openTabs.size > 1) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "${state.openTabs.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "タブ切替",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showTabMenu,
                                onDismissRequest = { showTabMenu = false }
                            ) {
                                state.openTabs.forEach { tab ->
                                    val isCurrent = tab.notebookId == notebook.id
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = tab.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Text(
                                                    text = "P.${tab.pageIndex + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    showTabMenu = false
                                                    onCloseTab(tab.notebookId)
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "タブを閉じる",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            showTabMenu = false
                                            onSwitchTab(tab.notebookId)
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("別のノートをタブで開く") },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                    onClick = {
                                        showTabMenu = false
                                        showAddTabDialog = true
                                    }
                                )
                            }
                        }

                        // Page Switcher (tapping the number opens Page Manager!)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onSelectPage(state.currentPageIndex - 1) },
                                    enabled = state.currentPageIndex > 0,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = "前のページ", modifier = Modifier.size(18.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .clickable { showPageSidebar = !showPageSidebar }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Layers,
                                        contentDescription = "ページ一覧サイドバー",
                                        tint = if (showPageSidebar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "${state.currentPageIndex + 1}/${notebook.pages.size}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                IconButton(
                                    onClick = { onSelectPage(state.currentPageIndex + 1) },
                                    enabled = state.currentPageIndex < notebook.pages.lastIndex,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "次のページ", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = onAddPage,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "ページ追加", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        IconButton(
                            onClick = { showBookmarkDialog = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (page.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "しおり",
                                tint = if (page.isBookmarked) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = { isReadOnlyMode = !isReadOnlyMode },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = "閲覧モード",
                                tint = if (isReadOnlyMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = { isFullscreen = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "集中モード", modifier = Modifier.size(19.dp))
                        }

                        IconButton(
                            onClick = {
                                exportInitialScope = ExportScope.CURRENT_PAGE
                                exportInitialFormat = ExportFormat.PDF
                                showExportDialog = true
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.IosShare, contentDescription = "書き出し", modifier = Modifier.size(19.dp))
                        }

                        IconButton(
                            onClick = onOpenGlobalSettings,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "全体設定", modifier = Modifier.size(18.dp))
                        }
                    }

                    if (!state.preferences.bottomToolbarMode && !isReadOnlyMode) {
                        toolStrip(Modifier)
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )
                }
            }
        },
        bottomBar = {
            if (!isFullscreen && !hideEditorChrome && !isReadOnlyMode && state.preferences.bottomToolbarMode && !state.isZoomBoxVisible) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Column {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                        toolStrip(Modifier.navigationBarsPadding())
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            var canvasContainerSize by remember { mutableStateOf(IntSize.Zero) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { canvasContainerSize = it }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { ctx -> NoteCanvasView(ctx) },
                        update = { view ->
                            view.allPages = notebook.pages
                            view.currentPageIndex = state.currentPageIndex
                            view.pageScrollDirection = state.preferences.pageScrollDirection
                            view.onSelectPage = { idx -> onSelectPage(idx) }
                            view.page = page
                            view.pdfBackground = state.currentPdfBitmap
                            val pFn = page.pdfFileName
                            val pIdx = page.pdfPageIndex
                            view.pdfCropLoader = if (pdfCropProvider != null && pFn != null && pIdx != null) {
                                { cropRect, outW, outH -> pdfCropProvider(pFn, pIdx, cropRect, outW, outH) }
                            } else null
                            view.imageProvider = imageProvider
                            view.activeTool = if (isPresentationMode) ActiveTool.LASER else state.activeTool
view.shapeToolMode = shapeToolMode
view.shapeArrowMode = shapeArrowMode
                            view.shapeCurvePreset = shapeCurvePreset
                            view.lassoMode = state.lassoMode
                            view.penSettings = state.penSettings
                            view.highlighterSettings = state.highlighterSettings
                            view.eraserMode = state.eraserMode
                            view.eraserRadiusPt = state.eraserRadiusPt
                            view.inputMode = state.preferences.inputMode
                            view.fingerRole = state.preferences.fingerRole
                            view.autoFillClosedShapes = state.preferences.autoFillClosedShapes
                            view.isZoomLocked = state.preferences.zoomLockEnabled || (isPresentationMode && presentationMirrorMode == PresentationMirrorMode.FULL_PAGE)
                            view.stabilizationConfig = state.currentStabilization
                            view.holdToSnapEnabled = state.preferences.holdToSnapEnabled
                            view.holdToSnapDelayMs = state.preferences.holdToSnapDelayMs
                            view.hasStylusDoubleTapAction = state.preferences.stylusDoubleTapAction != com.usefulnote.app.model.StylusButtonAction.NONE
                            view.hasThreeFingerSwipeAction =
                                state.preferences.threeFingerSwipeLeftAction != com.usefulnote.app.model.GestureAction.NONE ||
                                state.preferences.threeFingerSwipeRightAction != com.usefulnote.app.model.GestureAction.NONE
                            view.writingGuideStyle = state.writingGuideStyle
                            view.lassoSelection = state.lassoSelection
                            view.zoomBoxTargetRect = if (state.isZoomBoxVisible && !isReadOnlyMode) state.zoomBoxTargetRect else null
                            view.rulerVisible = rulerVisible && !isReadOnlyMode
                            view.isDarkTheme = state.preferences.darkMode
                            view.isReadOnlyMode = isReadOnlyMode
                            view.isEyedropperMode = isEyedropperMode
                            view.fitToScreenVersion = fitToScreenVersion
                            view.hiddenTextBoxId = editingTextBox?.id
                            view.onViewportTransformChanged = { px, py, sc ->
                                canvasPanX = px
                                canvasPanY = py
                                canvasZoomScale = sc.coerceAtLeast(0.25f)
                            }
                            view.onZoomScaleChanged = { canvasZoomPercent = it }
                            view.onEyedropperColorPicked = { pickedArgb ->
                                isEyedropperMode = false
                                onSelectColor(pickedArgb)
                                onShapeSnappedFeedback("スポイトで色を取得しました")
                            }
                            view.onSwipePageDelta = { delta ->
                                val nextIdx = (state.currentPageIndex + delta).coerceIn(0, notebook.pages.lastIndex)
                                if (nextIdx != state.currentPageIndex) {
                                    onSelectPage(nextIdx)
                                }
                            }
                            view.callbacks = canvasCallbacks
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    val secPage = state.secondaryPage
                    if (state.isDualViewEnabled && secPage != null) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            val secondaryCallbacks = remember {
                                object : NoteCanvasCallbacks {
                                    override fun onStrokeCompleted(stroke: Stroke) = onSecondaryStrokeCompleted(stroke)
                                    override fun onEraseAt(pageX: Float, pageY: Float, radiusPt: Float, mode: EraserMode) =
                                        onSecondaryEraseAt(pageX, pageY, radiusPt, mode)
                                    override fun onEraseGestureFinished() = onEraseFinished()
                                    override fun onLassoCompleted(polygon: List<Pair<Float, Float>>) = Unit
                                    override fun onLassoRectCompleted(rect: RectBounds) = Unit
                                    override fun onSelectionMoved(dx: Float, dy: Float) = Unit
                                    override fun onSelectionScaled(pivotX: Float, pivotY: Float, scale: Float) = Unit
                                    override fun onSelectionScaledXY(pivotX: Float, pivotY: Float, scaleX: Float, scaleY: Float, preserveStrokeWidth: Boolean) = Unit
                                    override fun onSelectionRotated(pivotX: Float, pivotY: Float, angleDeg: Float) = Unit
                                    override fun onSelectionCleared() = Unit
                                    override fun onShapeSnappedFeedback(labelJa: String) = onShapeSnappedFeedback("${labelJa}に補正しました")
                                    override fun onZoomTargetMoved(newRect: RectBounds) = Unit
                                    override fun onTextBoxTap(pageX: Float, pageY: Float) = Unit
                                    override fun onTextBoxSelected(textBox: com.usefulnote.app.model.TextBoxItem) = Unit
                                    override fun onStylusSideButtonClicked(isDoubleTap: Boolean) = onStylusSideButtonClicked(isDoubleTap)
                                    override fun onMaskTapeCreated(rect: RectBounds) = Unit
                                    override fun onMaskTapeToggle(tapeId: String) = Unit
                                    override fun onTwoFingerTapUndo() = onGestureAction(latestState.preferences.twoFingerTapAction) { fitToScreenVersion++ }
                                    override fun onThreeFingerTapRedo() = onGestureAction(latestState.preferences.threeFingerTapAction) { fitToScreenVersion++ }
                                    override fun onThreeFingerSwipeLeft() = onGestureAction(latestState.preferences.threeFingerSwipeLeftAction) { fitToScreenVersion++ }
                                    override fun onThreeFingerSwipeRight() = onGestureAction(latestState.preferences.threeFingerSwipeRightAction) { fitToScreenVersion++ }
                                }
                            }
                            AndroidView(
                                factory = { ctx -> NoteCanvasView(ctx) },
                                update = { view ->
                                    view.page = secPage
                                    view.pdfBackground = state.secondaryPdfBitmap
                                    view.imageProvider = imageProvider
                                    view.activeTool = if (isPresentationMode) ActiveTool.LASER else state.activeTool
view.shapeToolMode = shapeToolMode
view.shapeArrowMode = shapeArrowMode
                                    view.shapeCurvePreset = shapeCurvePreset
                                    view.penSettings = state.penSettings
                                    view.highlighterSettings = state.highlighterSettings
                                    view.eraserMode = state.eraserMode
                                    view.eraserRadiusPt = state.eraserRadiusPt
                                    view.inputMode = state.preferences.inputMode
                                    view.fingerRole = state.preferences.fingerRole
                                    view.autoFillClosedShapes = state.preferences.autoFillClosedShapes
                                    view.isZoomLocked = state.preferences.zoomLockEnabled || (isPresentationMode && presentationMirrorMode == PresentationMirrorMode.FULL_PAGE)
                                    view.stabilizationConfig = state.currentStabilization
                                    view.holdToSnapEnabled = state.preferences.holdToSnapEnabled
                                    view.holdToSnapDelayMs = state.preferences.holdToSnapDelayMs
                                    view.hasStylusDoubleTapAction = state.preferences.stylusDoubleTapAction != com.usefulnote.app.model.StylusButtonAction.NONE
                                    view.hasThreeFingerSwipeAction =
                                        state.preferences.threeFingerSwipeLeftAction != com.usefulnote.app.model.GestureAction.NONE ||
                                        state.preferences.threeFingerSwipeRightAction != com.usefulnote.app.model.GestureAction.NONE
                                    view.writingGuideStyle = state.writingGuideStyle
                                    view.isDarkTheme = state.preferences.darkMode
                                    view.isReadOnlyMode = isReadOnlyMode
                                    view.onSwipePageDelta = { delta ->
                                        val nextIdx = (state.secondaryPageIndex + delta).coerceIn(0, notebook.pages.lastIndex)
                                        if (nextIdx != state.secondaryPageIndex) {
                                            onSelectSecondaryPage(nextIdx)
                                        }
                                    }
                                    view.callbacks = secondaryCallbacks
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            // Compact right-pane page switcher pill (e.g., Answer page alongside Question page)
                            if (!isPresentationMode) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        IconButton(
                                            onClick = { onSelectSecondaryPage(state.secondaryPageIndex - 1) },
                                            enabled = state.secondaryPageIndex > 0,
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.ChevronLeft, contentDescription = "右ペイン前ページ", modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = "右 P.${state.secondaryPageIndex + 1}/${notebook.pages.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                        IconButton(
                                            onClick = { onSelectSecondaryPage(state.secondaryPageIndex + 1) },
                                            enabled = state.secondaryPageIndex < notebook.pages.lastIndex,
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.ChevronRight, contentDescription = "右ペイン次ページ", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = onToggleDualView,
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "2画面を閉じる", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Left-docked Page List Sidebar (long-press any page for multi-select Export/Copy/Rotate/Delete)
                androidx.compose.animation.AnimatedVisibility(
                    visible = showPageSidebar && !isFullscreen,
                    enter = androidx.compose.animation.slideInHorizontally { -it },
                    exit = androidx.compose.animation.slideOutHorizontally { -it },
                    modifier = Modifier.align(Alignment.CenterStart).zIndex(60f)
                ) {
                    PageSidebar(
                        notebook = notebook,
                        currentPageIndex = state.currentPageIndex,
                        imageProvider = imageProvider,
                        pdfThumbnailLoader = pdfThumbnailLoader,
                        onSelectPage = onSelectPage,
                        onAddPage = onAddPage,
                        onOpenFullPageManager = {
                            showPageSidebar = false
                            showPageManager = true
                        },
                        onExportSelectedPages = { indices ->
                            exportSelectedPageIndices = indices
                            exportInitialScope = ExportScope.SELECTED_PAGES
                            exportInitialFormat = ExportFormat.PDF
                            showExportDialog = true
                        },
                        onDuplicateSelectedPages = onDuplicateSelectedPages,
                        onRotateSelectedPages = onRotateSelectedPages,
                        onDeleteSelectedPages = onDeleteSelectedPages,
                        onClearCurrentPage = onClearCurrentPage,
                        onClose = { showPageSidebar = false }
                    )
                }

                // Circular iOS-style Sidebar toggle button at top-left right below the menu bar
                androidx.compose.animation.AnimatedVisibility(
                    visible = !showPageSidebar && !isFullscreen,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(38.dp)
                            .border(
                                0.6.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                CircleShape
                            )
                            .clickable { showPageSidebar = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            IosSidebarIcon(
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Floating Read-Only Mode pill (tap to resume editing)
                androidx.compose.animation.AnimatedVisibility(
                    visible = isReadOnlyMode,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = if (!showPageSidebar && !isFullscreen) 56.dp else 10.dp, top = 10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.clickable { isReadOnlyMode = false }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("閲覧モード（左右スワイプでめくり／タップで編集）", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Floating compact Study Timer (Pomodoro / Stopwatch)
                androidx.compose.animation.AnimatedVisibility(
                    visible = showStudyTimer,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = if (isFullscreen) 56.dp else 10.dp, end = 10.dp)
                ) {
                    StudyTimerPill(
                        onClose = { showStudyTimer = false },
                        onPomodoroFinished = { onShapeSnappedFeedback("ポモドーロ25分お疲れさまでした！") }
                    )
                }

                // Floating tappable Zoom % pill (tap to reset to 100% Fit-to-Screen)
                androidx.compose.animation.AnimatedVisibility(
                    visible = canvasZoomPercent != 100 && state.lassoSelection.isEmpty,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .border(
                                0.5.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { fitToScreenVersion++ }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.FitScreen,
                                contentDescription = "全体表示に戻す",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${canvasZoomPercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Floating compact exit-fullscreen pill in Zen mode
                if (isFullscreen && !isPresentationMode) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onUndo, enabled = state.canUndo, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "1つ戻る", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { isFullscreen = false }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.FullscreenExit, contentDescription = "通常表示に戻る", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Presentation Mode floating HUD capsule (Laser pointer active + slide controls)
                if (isPresentationMode) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xCC111827),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { showPresentationMirrorDialog = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    presentationMirrorMode.icon,
                                    contentDescription = "ミラーリング設定",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onSelectPage(state.currentPageIndex - 1) },
                                enabled = state.currentPageIndex > 0,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.ChevronLeft,
                                    contentDescription = "前のページ",
                                    tint = if (state.currentPageIndex > 0) Color.White else Color.Gray
                                )
                            }
                            Text(
                                text = "${state.currentPageIndex + 1} / ${notebook.pages.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            IconButton(
                                onClick = { onSelectPage(state.currentPageIndex + 1) },
                                enabled = state.currentPageIndex < notebook.pages.lastIndex,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "次のページ",
                                    tint = if (state.currentPageIndex < notebook.pages.lastIndex) Color.White else Color.Gray
                                )
                            }
                            IconButton(
                                onClick = { fitToScreenVersion++ },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.FitScreen, contentDescription = "全体表示", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            TextButton(
                                onClick = { isPresentationMode = false }
                            ) {
                                Text("終了", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                // Movable floating movable floating bar for current pen presets & editable color palette
                if (!isReadOnlyMode && !isPresentationMode && (state.activeTool == ActiveTool.PEN || state.activeTool == ActiveTool.HIGHLIGHTER)) {
                    val barPenType = if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                        PenType.HIGHLIGHTER
                    } else {
                        state.penSettings.penType
                    }
                    val barConfig = state.preferences.penBarConfigs[barPenType]
                        ?: DefaultPalettes.defaultQuickBarConfig(barPenType)
                    val curColor = if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                        state.highlighterSettings.colorArgb
                    } else {
                        state.penSettings.colorArgb
                    }
                    val curWidth = if (state.activeTool == ActiveTool.HIGHLIGHTER) {
                        state.highlighterSettings.widthPt
                    } else {
                        state.penSettings.widthPt
                    }
                    FloatingPenBar(
                        penType = barPenType,
                        config = barConfig,
                        currentColorArgb = curColor,
                        currentWidthPt = curWidth,
                        currentLineStyle = if (state.activeTool == ActiveTool.HIGHLIGHTER) com.usefulnote.app.model.StrokeLineStyle.SOLID else state.penSettings.lineStyle,
                        customColors = state.preferences.customColors,
                        containerSize = canvasContainerSize,
                        isEyedropperActive = isEyedropperMode,
                        onToggleEyedropper = {
                            isEyedropperMode = !isEyedropperMode
                            if (isEyedropperMode) {
                                onShapeSnappedFeedback("スポイト：ページ上をなぞって色を選んでください")
                            }
                        },
                        onSelectWidthSlot = onSelectQuickWidthSlot,
                        onUpdateWidthSlot = onUpdateQuickWidthSlot,
                        onUpdatePresetSlot = onUpdateQuickPresetSlot,
                        onSelectColor = onSelectColor,
                        onAddPaletteColor = onAddPaletteColor,
                        onRemovePaletteColor = onRemovePaletteColor
                    )
                }

                // Movable Floating Undo / Redo Bar (placed below toolbar, draggable, clamped inside canvas, no 6-dot icon)
                if (!isReadOnlyMode && !hideEditorChrome) {
                    val maxUndoLeft = (canvasContainerSize.width - 110).coerceAtLeast(0).toFloat()
                    val maxUndoDown = (canvasContainerSize.height - 64).coerceAtLeast(0).toFloat()
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        shadowElevation = 6.dp,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp)
                            .offset {
                                IntOffset(
                                    undoBarOffsetX.coerceIn(-maxUndoLeft, 0f).roundToInt(),
                                    undoBarOffsetY.coerceIn(0f, maxUndoDown).roundToInt()
                                )
                            }
                            .pointerInput(canvasContainerSize) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    undoBarOffsetX = (undoBarOffsetX + dragAmount.x).coerceIn(-maxUndoLeft, 0f)
                                    undoBarOffsetY = (undoBarOffsetY + dragAmount.y).coerceIn(0f, maxUndoDown)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onUndo,
                                enabled = state.canUndo,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "1つ戻る", modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = onRedo,
                                enabled = state.canRedo,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "1つ進む", modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }

                // Movable Floating Shape Tool Bar (Line/Curve/Arrow, Rectangle, Circle + re-tap settings, clamped inside canvas)
                if (!isReadOnlyMode && !isPresentationMode && state.activeTool == ActiveTool.SHAPE) {
                    val arrowIcon = when (shapeArrowMode) {
                        com.usefulnote.app.model.ShapeArrowMode.NONE -> Icons.Default.HorizontalRule
                        com.usefulnote.app.model.ShapeArrowMode.END -> Icons.AutoMirrored.Filled.ArrowForward
                        com.usefulnote.app.model.ShapeArrowMode.BOTH -> Icons.Default.SwapHoriz
                    }
                    val quickShapeColors = listOf(
                        0xFF1A1C20.toInt(), 0xFF1D4ED8.toInt(), 0xFFDC2626.toInt(), 0xFF15803D.toInt(), 0xFFD97706.toInt()
                    )
                    val maxShapeHalfX = ((canvasContainerSize.width - 260) * 0.5f).coerceAtLeast(0f)
                    val maxShapeDown = (canvasContainerSize.height - 64).coerceAtLeast(0).toFloat()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .offset {
                                IntOffset(
                                    shapeBarOffsetX.coerceIn(-maxShapeHalfX, maxShapeHalfX).roundToInt(),
                                    shapeBarOffsetY.coerceIn(0f, maxShapeDown).roundToInt()
                                )
                            }
                            .pointerInput(canvasContainerSize) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    shapeBarOffsetX = (shapeBarOffsetX + dragAmount.x).coerceIn(-maxShapeHalfX, maxShapeHalfX)
                                    shapeBarOffsetY = (shapeBarOffsetY + dragAmount.y).coerceIn(0f, maxShapeDown)
                                }
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            shadowElevation = 8.dp,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.DragIndicator,
                                    contentDescription = "移動",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                // 1. Line / Curve / Arrow (icon reflects arrow setting)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW)
                                        MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.clickable {
                                        if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW) {
                                            showShapeSettingsPopup = true
                                        } else {
                                            shapeToolMode = com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW
                                        }
                                    }
                                ) {
                                    Icon(
                                        arrowIcon,
                                        contentDescription = "直線・曲線・矢印",
                                        tint = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW)
                                            MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(7.dp).size(19.dp)
                                    )
                                }
                                // 2. Curve-specialized mode (math graph curves)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE)
                                        MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.clickable {
                                        if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE) {
                                            showCurvePresetPopup = true
                                        } else {
                                            shapeToolMode = com.usefulnote.app.model.ShapeToolMode.CURVE
                                        }
                                    }
                                ) {
                                    Icon(
                                        androidx.compose.material.icons.Icons.AutoMirrored.Filled.ShowChart,
                                        contentDescription = "曲線特化",
                                        tint = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE)
                                            MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(7.dp).size(19.dp)
                                    )
                                }
                                // 3. Rectangle
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.RECTANGLE)
                                        MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.clickable {
                                        if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.RECTANGLE) {
                                            showShapeSettingsPopup = true
                                        } else {
                                            shapeToolMode = com.usefulnote.app.model.ShapeToolMode.RECTANGLE
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.CropSquare,
                                        contentDescription = "四角",
                                        tint = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.RECTANGLE)
                                            MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(7.dp).size(19.dp)
                                    )
                                }
                                // 4. Circle / Ellipse
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.ELLIPSE)
                                        MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.clickable {
                                        if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.ELLIPSE) {
                                            showShapeSettingsPopup = true
                                        } else {
                                            shapeToolMode = com.usefulnote.app.model.ShapeToolMode.ELLIPSE
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.RadioButtonUnchecked,
                                        contentDescription = "円",
                                        tint = if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.ELLIPSE)
                                            MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(7.dp).size(19.dp)
                                    )
                                }
                                // Curve preset name pill (in the pen-slot area when CURVE mode is active)
                                if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.CURVE) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                    )
                                    Box {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                            modifier = Modifier.clickable { showCurvePresetPopup = true }
                                        ) {
                                            Text(
                                                text = "${shapeCurvePreset.shortLabelJa} ▾",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showCurvePresetPopup,
                                            onDismissRequest = { showCurvePresetPopup = false }
                                        ) {
                                            Text(
                                                "変換する曲線を選択",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                            )
                                            com.usefulnote.app.model.MathCurvePreset.entries.forEach { preset ->
                                                val isSel = shapeCurvePreset == preset
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text(
                                                                preset.shortLabelJa,
                                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                preset.detailJa,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = if (isSel) {
                                                        {
                                                            Icon(
                                                                Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    } else null,
                                                    onClick = {
                                                        shapeCurvePreset = preset
                                                        showCurvePresetPopup = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )
                                // Numeric width readout (left of color dots; tap for meter-style width slider)
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.clickable { showShapeWidthPopup = true }
                                    ) {
                                        Text(
                                            text = String.format(java.util.Locale.US, "%.1fpt", state.penSettings.widthPt),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showShapeWidthPopup,
                                        onDismissRequest = { showShapeWidthPopup = false }
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .width(230.dp)
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("線の太さ", style = MaterialTheme.typography.labelMedium)
                                                Text(
                                                    String.format(java.util.Locale.US, "%.1f pt", state.penSettings.widthPt),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(state.penSettings.widthPt.coerceIn(1.5f, 16f).dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color(state.penSettings.colorArgb))
                                            )
                                            Slider(
                                                value = state.penSettings.widthPt.coerceIn(0.5f, 16f),
                                                onValueChange = { v ->
                                                    val snapped = kotlin.math.round(v * 2f) / 2f
                                                    onChangeWidth(snapped)
                                                },
                                                valueRange = 0.5f..16f,
                                                steps = 30
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                listOf("0.5", "4", "8", "12", "16pt").forEach { tick ->
                                                    Text(tick, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                quickShapeColors.forEach { argb ->
                                    val sel = state.penSettings.colorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (sel) 2.5.dp else 1.dp,
                                                color = if (sel) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.35f),
                                                shape = CircleShape
                                            )
                                            .clickable { onSelectColor(argb) }
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showShapeSettingsPopup,
                            onDismissRequest = { showShapeSettingsPopup = false }
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(260.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("図形ツール設定", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (shapeToolMode == com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW) {
                                    Text("矢印", style = MaterialTheme.typography.labelMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        com.usefulnote.app.model.ShapeArrowMode.entries.forEach { am ->
                                            val ic = when (am) {
                                                com.usefulnote.app.model.ShapeArrowMode.NONE -> Icons.Default.HorizontalRule
                                                com.usefulnote.app.model.ShapeArrowMode.END -> Icons.AutoMirrored.Filled.ArrowForward
                                                com.usefulnote.app.model.ShapeArrowMode.BOTH -> Icons.Default.SwapHoriz
                                            }
                                            FilterChip(
                                                selected = shapeArrowMode == am,
                                                onClick = { shapeArrowMode = am },
                                                label = { Text(am.labelJa, style = MaterialTheme.typography.labelSmall) },
                                                leadingIcon = { Icon(ic, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("閉じた図形を半透明塗りつぶし", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = state.preferences.autoFillClosedShapes,
                                        onCheckedChange = onToggleAutoFillClosedShapes
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    com.usefulnote.app.model.StrokeLineStyle.entries.forEach { ls ->
                                        FilterChip(
                                            selected = state.penSettings.lineStyle == ls,
                                            onClick = { onSelectLineStyle(ls) },
                                            label = { Text(ls.labelJa) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Movable Floating Text Formatting Bar (shown in Text tool, inline editing, or when a TextBox is selected)
                val selectedSingleTb = if (state.lassoSelection.textBoxIds.size == 1 &&
                    state.lassoSelection.strokeIds.isEmpty() &&
                    state.lassoSelection.imageIds.isEmpty()
                ) {
                    page.textBoxes.firstOrNull { it.id == state.lassoSelection.textBoxIds.first() }
                } else null
                val showFloatingTextBar = !isPresentationMode && !isReadOnlyMode &&
                    (state.activeTool == ActiveTool.TEXT || editingTextBox != null || selectedSingleTb != null)
                if (showFloatingTextBar) {
                    val activeFont = textFontFamily
                    val activeSize = textFontSize
                    val activeColor = textColor
                    val activeBold = textIsBold
                    val activeItalic = textIsItalic
                    val activeUnderline = textIsUnderline
                    val activeVertical = textIsVertical
                    val activeList = textListStyle
                    val hasRangeSelection = editingTextBox != null && !inlineTextFieldValue.selection.collapsed
                    val fontLabels = mapOf("SYSTEM" to "ゴシック", "SERIF" to "明朝", "MONOSPACE" to "等幅", "ROUNDED" to "丸")
                    val fontOrder = listOf("SYSTEM", "SERIF", "MONOSPACE", "ROUNDED")

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { androidx.compose.ui.unit.IntOffset(textBarOffsetX.toInt(), textBarOffsetY.toInt()) }
                            .padding(top = 8.dp, start = 8.dp, end = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Drag handle to freely move the Text Menu Bar anywhere on screen
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                                    .pointerInput(canvasContainerSize) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val maxX = ((canvasContainerSize.width / 2f) - 100f).coerceAtLeast(100f)
                                            val maxY = (canvasContainerSize.height - 160f).coerceAtLeast(0f)
                                            textBarOffsetX = (textBarOffsetX + dragAmount.x).coerceIn(-maxX, maxX)
                                            textBarOffsetY = (textBarOffsetY + dragAmount.y).coerceIn(0f, maxY)
                                        }
                                    }
                            ) {
                                Text("⠿", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (editingTextBox == null && selectedSingleTb != null) {
                                    IconButton(
                                        onClick = { openInlineTextBox(selectedSingleTb, lassoViewRect?.let { it.left to it.top }) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "テキストを編集",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.clickable {
                                        val idx = fontOrder.indexOf(activeFont).coerceAtLeast(0)
                                        val nextFont = fontOrder[(idx + 1) % fontOrder.size]
                                        applyAndroidTextStyle(fontFamily = nextFont)
                                    }
                                ) {
                                    Text(
                                        text = fontLabels[activeFont] ?: "ゴシック",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val nextSz = (activeSize - 2f).coerceIn(8f, 40f)
                                        applyAndroidTextStyle(fontSizePt = nextSz)
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) { Text("−", style = MaterialTheme.typography.titleSmall) }
                                Text("${activeSize.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                                IconButton(
                                    onClick = {
                                        val nextSz = (activeSize + 2f).coerceIn(8f, 40f)
                                        applyAndroidTextStyle(fontSizePt = nextSz)
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) { Text("＋", style = MaterialTheme.typography.titleSmall) }

                                // B / I / U / 縦
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeBold) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.clickable { applyAndroidTextStyle(isBold = !activeBold) }
                                ) {
                                    Text(
                                        "B",
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeItalic) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.clickable { applyAndroidTextStyle(isItalic = !activeItalic) }
                                ) {
                                    Text(
                                        "I",
                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeUnderline) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.clickable { applyAndroidTextStyle(isUnderline = !activeUnderline) }
                                ) {
                                    Text(
                                        "U",
                                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeVertical) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.clickable { applyAndroidTextStyle(isVertical = !activeVertical) }
                                ) {
                                    Text(
                                        "縦",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }

                            // Bullet / Numbered / Checklist
                            listOf("BULLET" to "•", "NUMBERED" to "1.", "CHECKLIST" to "☐").forEach { (styleKey, iconTxt) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeList == styleKey) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.clickable {
                                        val next = if (activeList == styleKey) "NONE" else styleKey
                                        applyAndroidTextStyle(listStyle = next)
                                    }
                                ) {
                                    Text(
                                        iconTxt,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            // Color swatches
                            DefaultPalettes.penColors.take(5).forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (activeColor == argb) 2.dp else 1.dp,
                                            color = if (activeColor == argb) MaterialTheme.colorScheme.primary else Color(0x44000000),
                                            shape = CircleShape
                                        )
                                        .clickable { applyAndroidTextStyle(colorArgb = argb) }
                                )
                            }

                            if (hasRangeSelection) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        "選択中",
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            if (editingTextBox != null) {
                                val curEditId = editingTextBox!!.id
                                if (page.textBoxes.any { it.id == curEditId }) {
                                    IconButton(
                                        onClick = {
                                            onDeleteTextBox(curEditId)
                                            editingTextBox = null
                                            inlineEditorViewPos = null
                                            inlineTextFieldValue = androidx.compose.ui.text.input.TextFieldValue("")
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "削除",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { commitInlineTextBox() }
                                ) {
                                    Text(
                                        "完了",
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            }
                        }
                    }
                }

                // Word-style In-Place TextBox Editor (transparent, exact canvas coordinates & zoom scale!)
                editingTextBox?.let { activeTb ->
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val zScale = canvasZoomScale.coerceAtLeast(0.25f)
                    val screenX = activeTb.x * zScale + canvasPanX
                    val screenY = activeTb.y * zScale + canvasPanY
                    val screenWpx = (activeTb.width * zScale).coerceAtLeast(with(density) { 80.dp.toPx() })
                    val screenWdp = with(density) { screenWpx.toDp() }
                    val scaledFontSp = with(density) { (activeTb.fontSizePt * zScale).coerceIn(10f, 120f).toSp() }

                    fun resolveComposeFont(fam: String) = when (fam) {
                        "SERIF" -> androidx.compose.ui.text.font.FontFamily.Serif
                        "MONOSPACE", "MONO" -> androidx.compose.ui.text.font.FontFamily.Monospace
                        "ROUNDED" -> androidx.compose.ui.text.font.FontFamily.Cursive
                        else -> androidx.compose.ui.text.font.FontFamily.SansSerif
                    }
                    val composeFont = resolveComposeFont(activeTb.fontFamily)
                    val spanVisualTransformation = remember(activeTb.spans, activeTb.fontFamily, activeTb.fontSizePt, activeTb.colorArgb, activeTb.isBold, activeTb.isItalic, activeTb.isUnderline, zScale) {
                        androidx.compose.ui.text.input.VisualTransformation { rawAnnotated ->
                            if (activeTb.spans.isEmpty()) {
                                androidx.compose.ui.text.input.TransformedText(rawAnnotated, androidx.compose.ui.text.input.OffsetMapping.Identity)
                            } else {
                                val built = androidx.compose.ui.text.buildAnnotatedString {
                                    append(rawAnnotated.text)
                                    for (sp in activeTb.spans) {
                                        val s = sp.start.coerceIn(0, rawAnnotated.text.length)
                                        val e = sp.end.coerceIn(s, rawAnnotated.text.length)
                                        if (e > s) {
                                            addStyle(
                                                style = androidx.compose.ui.text.SpanStyle(
                                                    color = sp.colorArgb?.let { Color(it) } ?: Color.Unspecified,
                                                    fontSize = sp.fontSizePt?.let {
                                                        with(density) { (it * zScale).coerceIn(10f, 120f).toSp() }
                                                    } ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                                                    fontFamily = sp.fontFamily?.let { resolveComposeFont(it) },
                                                    fontWeight = sp.isBold?.let { if (it) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal },
                                                    fontStyle = sp.isItalic?.let { if (it) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal },
                                                    textDecoration = sp.isUnderline?.let { if (it) androidx.compose.ui.text.style.TextDecoration.Underline else androidx.compose.ui.text.style.TextDecoration.None }
                                                ),
                                                start = s,
                                                end = e
                                            )
                                        }
                                    }
                                }
                                androidx.compose.ui.text.input.TransformedText(built, androidx.compose.ui.text.input.OffsetMapping.Identity)
                            }
                        }
                    }
                    // Transparent tap-outside scrim to commit
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) { commitInlineTextBox() }
                    )
                    Box(
                        modifier = Modifier
                            .offset { androidx.compose.ui.unit.IntOffset(screenX.toInt(), screenY.toInt()) }
                            .width(screenWdp)
                            .border(width = 1.2.dp, color = MaterialTheme.colorScheme.primary)
                    ) {
                        if (activeTb.isVertical && activeTb.text.isNotEmpty()) {
                            val vLines = activeTb.text.split("\n")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
                            ) {
                                vLines.asReversed().forEach { colLine ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        colLine.forEach { ch ->
                                            Text(
                                                text = ch.toString(),
                                                color = Color(activeTb.colorArgb),
                                                fontSize = scaledFontSp,
                                                fontFamily = composeFont,
                                                fontWeight = if (activeTb.isBold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = inlineTextFieldValue,
                            onValueChange = { newTfv ->
                                val newVal = newTfv.text
                                val trimmedNew = newVal.trim()
                                val isPastedUrl = Regex("""^https?://[^\s]+$""", RegexOption.IGNORE_CASE).matches(trimmedNew)
                                if (isPastedUrl && activeTb.text.isNotBlank() &&
                                    !Regex("""^https?://[^\s]+$""", RegexOption.IGNORE_CASE).matches(activeTb.text.trim())
                                ) {
                                    editingTextBox = activeTb.copy(linkUrl = trimmedNew)
                                } else {
                                    inlineTextFieldValue = newTfv
                                    if (newVal != activeTb.text) {
                                        val updatedSpans = adjustAndroidTextSpans(activeTb.text, newVal, activeTb.spans)
                                        editingTextBox = activeTb.copy(text = newVal, spans = updatedSpans)
                                    }
                                }
                            },
                            visualTransformation = spanVisualTransformation,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = if (activeTb.isVertical && activeTb.text.isNotEmpty()) Color.Transparent else Color(activeTb.colorArgb),
                                fontSize = scaledFontSp,
                                fontFamily = composeFont,
                                fontWeight = if (activeTb.isBold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                                fontStyle = if (activeTb.isItalic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                                textDecoration = if (activeTb.isUnderline) androidx.compose.ui.text.style.TextDecoration.Underline else androidx.compose.ui.text.style.TextDecoration.None
                            ),
                            decorationBox = { innerTextField ->
                                if (activeTb.text.isEmpty()) {
                                    Text(
                                        text = when (activeTb.listStyle) {
                                            "BULLET" -> "• 入力..."
                                            "NUMBERED" -> "1. 入力..."
                                            "CHECKLIST" -> "☐ 入力..."
                                            else -> "テキストを入力..."
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                        fontSize = scaledFontSp
                                    )
                                }
                                innerTextField()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        )

                        // Word-style top move grip
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(y = (-9).dp)
                                .size(width = 28.dp, height = 6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .pointerInput(activeTb.id, zScale) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        editingTextBox = editingTextBox?.let { cur ->
                                            cur.copy(
                                                x = (cur.x + dragAmount.x / zScale).coerceAtLeast(0f),
                                                y = (cur.y + dragAmount.y / zScale).coerceAtLeast(0f)
                                            )
                                        }
                                    }
                                }
                        )

                        // Word-style right-edge width resize handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .offset(x = 5.dp)
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .pointerInput(activeTb.id, zScale) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        editingTextBox = editingTextBox?.let { cur ->
                                            cur.copy(width = (cur.width + dragAmount.x / zScale).coerceIn(70f, 800f))
                                        }
                                    }
                                }
                        )

                        // Word-style corner indicator dots
                        listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart, Alignment.BottomEnd).forEach { cornerAlign ->
                            Box(
                                modifier = Modifier
                                    .align(cornerAlign)
                                    .offset(
                                        x = if (cornerAlign == Alignment.TopStart || cornerAlign == Alignment.BottomStart) (-4).dp else 4.dp,
                                        y = if (cornerAlign == Alignment.TopStart || cornerAlign == Alignment.TopEnd) (-4).dp else 4.dp
                                    )
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .border(1.2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        }
                    }
                }

                // Empty-Area Long-Press Context Menu Pill (Paste / Insert Text / Insert Image)
                emptyLongPressMenu?.let { (vx, vy, pagePt) ->
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val pillW = with(density) { 240.dp.toPx() }
                    val pillH = with(density) { 44.dp.toPx() }
                    val cx = (vx - pillW * 0.5f).coerceIn(12f, (canvasContainerSize.width - pillW - 12f).coerceAtLeast(12f))
                    val cy = (vy - pillH - 18f).coerceIn(12f, (canvasContainerSize.height - pillH - 12f).coerceAtLeast(12f))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) { emptyLongPressMenu = null }
                    )
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(cx.toInt(), cy.toInt()) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    emptyLongPressMenu = null
                                    onSmartPaste()
                                }
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ペースト", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = {
                                    emptyLongPressMenu = null
                                    onSetActiveTool(ActiveTool.TEXT)
                                    startNewInlineTextBox(pagePt.first, pagePt.second, vx, vy)
                                }
                            ) {
                                Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("テキスト入力", style = MaterialTheme.typography.labelMedium)
                            }
                            IconButton(
                                onClick = {
                                    emptyLongPressMenu = null
                                    onPickImageFromGallery()
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = "画像貼付", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Floating Status Banner
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.statusBanner != null,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        shadowElevation = 4.dp
                    ) {
                        Text(
                            text = state.statusBanner.orEmpty(),
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // Floating Lasso Action Bar (positioned right near selection bounds!)
                val selRectPx = lassoViewRect
                androidx.compose.animation.AnimatedVisibility(
                    visible = !state.lassoSelection.isEmpty,
                    modifier = if (selRectPx != null) {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val barH = with(density) { 48.dp.toPx() }
                        val topY = if (selRectPx.top > barH + 28f) {
                            (selRectPx.top - barH - 12f).coerceAtLeast(12f)
                        } else {
                            (selRectPx.bottom + 14f).coerceAtLeast(12f)
                        }
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset { androidx.compose.ui.unit.IntOffset(0, topY.toInt()) }
                            .padding(horizontal = 8.dp)
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp, start = 8.dp, end = 8.dp)
                    }
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        tonalElevation = 6.dp,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (state.lassoSelection.textBoxIds.size == 1 &&
                                state.lassoSelection.strokeIds.isEmpty() &&
                                state.lassoSelection.imageIds.isEmpty()
                            ) {
                                val selTb = page.textBoxes.firstOrNull { it.id == state.lassoSelection.textBoxIds.first() }
                                if (selTb != null) {
                                    IconButton(
                                        onClick = { openInlineTextBox(selTb, lassoViewRect?.let { it.left to it.top }) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "編集", modifier = Modifier.size(18.dp))
                                    }
                                    selTb.resolvedLinkTarget()?.let { link ->
                                        IconButton(onClick = { onOpenHyperlink(link) }, modifier = Modifier.size(36.dp)) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "リンクを開く", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onQuickScaleSelection(0.85f) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Text("−", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(
                                onClick = { onQuickScaleSelection(1.18f) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Text("＋", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(
                                onClick = {
                                    exportInitialScope = ExportScope.LASSO_SELECTION
                                    exportInitialFormat = ExportFormat.PNG
                                    showExportDialog = true
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Screenshot, contentDescription = "スクショ", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onCropAndPasteSelection, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "スクショ貼付", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = onRecognizeLassoToText,
                                enabled = !state.isRecognizingText,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.TextFields, contentDescription = "テキスト化", modifier = Modifier.size(18.dp))
                            }
                            if (state.lassoSelection.imageIds.size == 1 &&
                                state.lassoSelection.strokeIds.isEmpty() &&
                                state.lassoSelection.textBoxIds.isEmpty()
                            ) {
                                IconButton(onClick = { showImageCropDialog = true }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Crop, contentDescription = "トリミング", modifier = Modifier.size(18.dp))
                                }
                            }
                            val selectedTotalCount = state.lassoSelection.strokeIds.size +
                                state.lassoSelection.imageIds.size +
                                state.lassoSelection.textBoxIds.size
                            val hasGroupedInSelection = page.strokes.any { it.id in state.lassoSelection.strokeIds && it.groupId != null } ||
                                page.images.any { it.id in state.lassoSelection.imageIds && it.groupId != null } ||
                                page.textBoxes.any { it.id in state.lassoSelection.textBoxIds && it.groupId != null }
                            if (selectedTotalCount >= 2) {
                                IconButton(onClick = onGroupSelection, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Link, contentDescription = "グループ化", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (state.lassoSelection.imageIds.isNotEmpty() || state.lassoSelection.textBoxIds.isNotEmpty()) {
                                Box {
                                    IconButton(onClick = { showLayerMenu = true }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Default.Layers, contentDescription = "レイヤー順序", modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showLayerMenu,
                                        onDismissRequest = { showLayerMenu = false }
                                    ) {
                                        com.usefulnote.app.model.LayerOrderAction.entries.forEach { act ->
                                            DropdownMenuItem(
                                                text = { Text(act.labelJa) },
                                                onClick = {
                                                    showLayerMenu = false
                                                    onReorderSelectionLayer(act)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.lassoSelection.strokeIds.isNotEmpty() || state.lassoSelection.textBoxIds.isNotEmpty()) {
                                IconButton(onClick = { showSaveStickerDialog = true }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = "ステッカー登録", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (hasGroupedInSelection) {
                                IconButton(onClick = onUngroupSelection, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.LinkOff, contentDescription = "グループ解除", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (state.lassoSelection.textBoxIds.isNotEmpty()) {
                                IconButton(onClick = onSmartPaste, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Link, contentDescription = "URL貼付", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (state.lassoSelection.strokeIds.isNotEmpty() || state.lassoSelection.textBoxIds.isNotEmpty()) {
                                IconButton(onClick = { showRecolorDialog = true }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Palette, contentDescription = "色・太さ", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (state.lassoSelection.hasElements) {
                                IconButton(onClick = onDuplicateSelection, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "複製", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = onDeleteSelection, modifier = Modifier.size(36.dp)) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "削除",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onSelectionCleared, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "選択解除", modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }

            // Docked Zoom Writing Box
            androidx.compose.animation.AnimatedVisibility(visible = state.isZoomBoxVisible) {
                ZoomWritingBoxPanel(
                    page = page,
                    pdfBackground = state.currentPdfBitmap,
                    imageProvider = imageProvider,
                    targetRect = state.zoomBoxTargetRect,
                    activeTool = state.activeTool,
                    penSettings = state.penSettings,
                    highlighterSettings = state.highlighterSettings,
                    eraserMode = state.eraserMode,
                    eraserRadiusPt = state.eraserRadiusPt,
                    inputMode = state.preferences.inputMode,
                    stabilizationConfig = state.currentStabilization,
                    holdToSnapEnabled = state.preferences.holdToSnapEnabled,
                    writingGuideStyle = state.writingGuideStyle,
                    autoAdvanceEnabled = state.zoomBoxAutoAdvance,
                    zoomLevelLabel = state.zoomBoxLevelLabel,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onToggleAutoAdvance = onToggleZoomAutoAdvance,
                    onCycleZoomLevel = onCycleZoomScale,
                    onStepLeft = onZoomStepLeft,
                    onStepRight = onZoomStepRight,
                    onNewLine = onZoomNewLine,
                    onClose = onToggleZoomBox,
                    onTargetRectChanged = onZoomTargetMoved,
                    onStrokeCompleted = onStrokeCompleted,
                    onEraseAt = onEraseAt,
                    onEraseFinished = onEraseFinished,
                    onShapeSnappedFeedback = { label -> onShapeSnappedFeedback("${label}に補正しました") }
                )
            }
        }
    }

    if (showPenSheet) {
        PenSettingsSheet(
            activeTool = state.activeTool,
            penSettings = state.penSettings,
            highlighterSettings = state.highlighterSettings,
            eraserMode = state.eraserMode,
            eraserRadiusPt = state.eraserRadiusPt,
            preferences = state.preferences,
            initialTab = penSheetInitialTab,
            onDismiss = { showPenSheet = false },
            onSelectPenType = onSelectPenType,
            onSelectColor = onSelectColor,
            onAddCustomColor = onAddCustomColor,
            onChangeWidth = onChangeWidth,
            onChangeAlpha = onChangeAlpha,
            onSelectEraserMode = onSelectEraserMode,
            onChangeEraserRadius = onChangeEraserRadius,
            onSelectInputMode = onSelectInputMode,
            onSelectStabilizationLevel = onSelectStabilizationLevel,
            onUpdateStabilization = onUpdateStabilization,
            onToggleHoldToSnap = onToggleHoldToSnap,
            onToggleHighlighterStraightLine = onToggleHighlighterStraightLine,
            onToggleDarkMode = onToggleDarkMode,
            onToggleBottomToolbar = onToggleBottomToolbar,
            onSelectLineStyle = onSelectLineStyle,
            onSelectQuickPresetSlot = onSelectQuickWidthSlot,
            onSaveCurrentToQuickPreset = onSaveCurrentToQuickPreset,
            onSelectStabilizationLevelForPen = onSelectStabilizationLevelForPen,
            onUpdateStabilizationForPen = onUpdateStabilizationForPen,
            onToggleZoomLock = onToggleZoomLock,
            onSelectStylusSideButton = onSelectStylusSideButton,
            onSelectStylusDoubleTap = onSelectStylusDoubleTap,
            onSelectFingerRole = onSelectFingerRole,
            onToggleAutoFillClosedShapes = onToggleAutoFillClosedShapes
        )
    }

    state.pendingPdfGesture?.let { gesture ->
        var editableText by remember(gesture) { mutableStateOf(gesture.recognizedText) }
        AlertDialog(
            onDismissRequest = onDismissPdfGesture,
            title = { Text("PDFテキスト注釈・操作") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (editableText.isNotBlank()) {
                        OutlinedTextField(
                            value = editableText,
                            onValueChange = { editableText = it },
                            label = { Text("認識されたPDFテキスト") },
                            minLines = 1,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "選択範囲に綺麗なハイライトまたは下線を引けます。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onApplyPdfHighlight,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Highlight, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ハイライト")
                        }
                        OutlinedButton(
                            onClick = onApplyPdfUnderline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("下線を引く")
                        }
                    }
                    if (editableText.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onCopyOcrText(editableText)
                                    onDismissPdfGesture()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("コピー")
                            }
                            OutlinedButton(
                                onClick = {
                                    onSearchPdfTextWeb(editableText)
                                    onDismissPdfGesture()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("辞書・検索")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissPdfGesture) { Text("閉じる") }
            }
        )
    }

    if (showAddTabDialog) {
        val openIds = state.openTabs.map { it.notebookId }.toSet()
        val candidates = state.notebooks.filter { it.id !in openIds }
        AlertDialog(
            onDismissRequest = { showAddTabDialog = false },
            title = { Text("別のノートをタブで開く") },
            text = {
                if (candidates.isEmpty()) {
                    Text(
                        "すべてのノートがすでにタブで開かれています。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        candidates.take(12).forEach { cand ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showAddTabDialog = false
                                        onOpenNotebookInTab(cand.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = cand.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${cand.pages.size}P",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddTabDialog = false }) { Text("閉じる") }
            }
        )
    }

    if (showMarginExpandDialog) {
        var expandTop by remember { mutableStateOf(false) }
        var expandBottom by remember { mutableStateOf(true) }
        var expandLeft by remember { mutableStateOf(false) }
        var expandRight by remember { mutableStateOf(false) }
        var amountPt by remember { mutableFloatStateOf(200f) }

        AlertDialog(
            onDismissRequest = { showMarginExpandDialog = false },
            title = { Text("ページの余白を拡張") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "現在のサイズ: ${page.widthPt.roundToInt()} × ${page.heightPt.roundToInt()} pt\n拡張したい方向を選択してください（PDFページも注釈位置を維持したまま余白を追加できます）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = expandTop, onClick = { expandTop = !expandTop }, label = { Text("上") })
                        FilterChip(selected = expandBottom, onClick = { expandBottom = !expandBottom }, label = { Text("下") })
                        FilterChip(selected = expandLeft, onClick = { expandLeft = !expandLeft }, label = { Text("左") })
                        FilterChip(selected = expandRight, onClick = { expandRight = !expandRight }, label = { Text("右") })
                    }
                    Text("拡張する広さ: +${amountPt.roundToInt()} pt", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(100f to "小", 200f to "中", 350f to "大").forEach { (pt, lbl) ->
                            FilterChip(
                                selected = amountPt == pt,
                                onClick = { amountPt = pt },
                                label = { Text("$lbl (+${pt.toInt()})") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onExpandMargins(
                            if (expandTop) amountPt else 0f,
                            if (expandBottom) amountPt else 0f,
                            if (expandLeft) amountPt else 0f,
                            if (expandRight) amountPt else 0f
                        )
                        showMarginExpandDialog = false
                    },
                    enabled = expandTop || expandBottom || expandLeft || expandRight
                ) { Text("余白を拡張") }
            },
            dismissButton = {
                TextButton(onClick = { showMarginExpandDialog = false }) { Text("キャンセル") }
            }
        )
    }

    if (showPageManager) {
        PageManagerSheet(
            notebook = notebook,
            currentPageIndex = state.currentPageIndex,
            imageProvider = imageProvider,
            pdfThumbnailLoader = pdfThumbnailLoader,
            onDismiss = { showPageManager = false },
            onSelectPage = onSelectPage,
            onInsertPageAfter = onInsertPageAfter,
            onDuplicatePage = onDuplicatePage,
            onDeletePage = onDeletePage,
            onMovePage = onMovePage,
            onChangePageTemplate = onChangePageTemplate
        )
    }

    if (showExportDialog) {
        ExportDialog(
            notebookTitle = notebook.title,
            currentPageNumber = state.currentPageIndex + 1,
            hasLassoSelection = !state.lassoSelection.isEmpty,
            selectedPageCount = exportSelectedPageIndices.size,
            initialScope = exportInitialScope,
            initialFormat = exportInitialFormat,
            pageCount = notebook.pages.size,
            isExporting = state.isExporting,
            onDismiss = { showExportDialog = false },
            onExecuteExport = { fmt, scope, action, includeBg, includeAnn, asZip, customName, pdfFlat, pdfOcr ->
                showExportDialog = false
                onExport(fmt, scope, action, includeBg, includeAnn, asZip, exportSelectedPageIndices, customName, pdfFlat, pdfOcr)
            }
        )
    }

    if (showPresentationMirrorDialog) {
        PresentationMirrorDialog(
            currentMode = presentationMirrorMode,
            isPresenting = isPresentationMode,
            onSelectMode = { mode ->
                presentationMirrorMode = mode
                if (mode == PresentationMirrorMode.FULL_PAGE) {
                    fitToScreenVersion++
                }
                if (!isPresentationMode) {
                    showPageSidebar = false
                    onSelectionCleared()
                    isPresentationMode = true
                }
            },
            onTogglePresentation = {
                if (isPresentationMode) {
                    isPresentationMode = false
                } else {
                    showPageSidebar = false
                    onSelectionCleared()
                    isPresentationMode = true
                    if (presentationMirrorMode == PresentationMirrorMode.FULL_PAGE) {
                        fitToScreenVersion++
                    }
                }
            },
            onDismiss = { showPresentationMirrorDialog = false }
        )
    }

    if (showRecolorDialog) {
        val selectedStrokes = remember(page.strokes, state.lassoSelection.strokeIds) {
            page.strokes.filter { it.id in state.lassoSelection.strokeIds }
        }
        val initialW = remember(selectedStrokes) {
            selectedStrokes.firstOrNull()?.baseWidth?.coerceIn(0.5f, 24f) ?: 2.5f
        }
        var widthSlider by remember(initialW) { mutableFloatStateOf(initialW) }

        AlertDialog(
            onDismissRequest = { showRecolorDialog = false },
            title = { Text("色・線の太さを変更") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("色を選択（タップで即適用）", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        (DefaultPalettes.penColors + state.preferences.customColors).distinct().forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(1.dp, Color(0x44000000), CircleShape)
                                    .clickable {
                                        onRecolorSelection(argb)
                                        showRecolorDialog = false
                                    }
                            )
                        }
                    }
                    if (selectedStrokes.isNotEmpty()) {
                        HorizontalDivider()
                        Text("線の太さ: ${"%.1f".format(widthSlider)} pt", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = widthSlider,
                            onValueChange = { widthSlider = it },
                            valueRange = 0.5f..24f
                        )
                        Button(
                            onClick = {
                                onRestyleSelectionWidth(widthSlider)
                                showRecolorDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("線の太さを適用")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecolorDialog = false }) { Text("閉じる") }
            }
        )
    }

    if (showBookmarkDialog) {
        var bookmarkLabel by remember(page.id, page.bookmarkTitle) { mutableStateOf(page.bookmarkTitle) }
        AlertDialog(
            onDismissRequest = { showBookmarkDialog = false },
            title = { Text("P.${state.currentPageIndex + 1} のしおり") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bookmarkLabel,
                        onValueChange = { bookmarkLabel = it },
                        label = { Text("しおりメモ（任意）") },
                        placeholder = { Text("例: 第3章、重要公式、試験範囲") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "ページ管理の「しおり」タブからいつでもこのページへ即ジャンプできます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSetPageBookmark(state.currentPageIndex, true, bookmarkLabel)
                    showBookmarkDialog = false
                }) { Text(if (page.isBookmarked) "更新" else "しおりを付ける") }
            },
            dismissButton = {
                Row {
                    if (page.isBookmarked) {
                        TextButton(onClick = {
                            onSetPageBookmark(state.currentPageIndex, false, "")
                            showBookmarkDialog = false
                        }) { Text("解除", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { showBookmarkDialog = false }) { Text("閉じる") }
                }
            }
        )
    }

    if (showImageCropDialog) {
        val selectedImg = state.lassoSelection.imageIds.singleOrNull()?.let { id ->
            page.images.firstOrNull { it.id == id }
        }
        val bmp = selectedImg?.let { imageProvider(it.fileName) }
        if (bmp != null) {
            ImageCropDialog(
                bitmap = bmp,
                onDismiss = { showImageCropDialog = false },
                onConfirmCrop = { l, t, r, b ->
                    showImageCropDialog = false
                    onCropSelectedImage(l, t, r, b)
                }
            )
        } else {
            showImageCropDialog = false
        }
    }

    if (showStickerSheet) {
        StickerPickerSheet(
            stickers = state.stickers,
            onDismiss = { showStickerSheet = false },
            onSelectSticker = onInsertSticker,
            onCreateTextSticker = onCreateTextSticker,
            onDeleteSticker = onDeleteSticker
        )
    }

    if (showSaveStickerDialog) {
        var stickerName by remember { mutableStateOf("") }
        var stickerCategory by remember { mutableStateOf("マイステッカー") }
        AlertDialog(
            onDismissRequest = { showSaveStickerDialog = false },
            title = { Text("ステッカーとして登録") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "選択中の手書き・テキストをステッカーに保存します。他のノートでも何度でも貼り付けられます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = stickerName,
                        onValueChange = { stickerName = it },
                        label = { Text("ステッカー名") },
                        placeholder = { Text("例: グラフ枠、重要スタンプ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = stickerCategory,
                        onValueChange = { stickerCategory = it },
                        label = { Text("カテゴリ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveSelectionAsSticker(stickerName, stickerCategory)
                        showSaveStickerDialog = false
                    }
                ) { Text("登録") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveStickerDialog = false }) { Text("キャンセル") }
            }
        )
    }

    if (showNotebookSearch) {
        var query by remember { mutableStateOf("") }
        var jumpPage by remember(state.currentPageIndex) { mutableFloatStateOf((state.currentPageIndex + 1).toFloat()) }
        val indexedPageCount = remember(notebook.pages) {
            notebook.pages.count { it.recognizedText.isNotBlank() }
        }

        val searchMatches = remember(notebook.pages, query) {
            val q = query.trim()
            if (q.isEmpty()) {
                emptyList()
            } else {
                buildList {
                    notebook.pages.forEachIndexed { idx, p ->
                        if (p.isBookmarked && p.bookmarkTitle.contains(q, ignoreCase = true)) {
                            add(idx to "しおり: ${p.bookmarkTitle}")
                        }
                        p.textBoxes.forEach { tb ->
                            if (tb.text.contains(q, ignoreCase = true)) {
                                add(idx to tb.text.replace('\n', ' '))
                            }
                        }
                        if (p.recognizedText.isNotBlank()) {
                            val matchPos = p.recognizedText.indexOf(q, ignoreCase = true)
                            if (matchPos >= 0) {
                                val flat = p.recognizedText.replace('\n', ' ')
                                val start = (matchPos - 14).coerceAtLeast(0)
                                val end = (matchPos + q.length + 22).coerceAtMost(flat.length)
                                val prefix = if (start > 0) "…" else ""
                                val suffix = if (end < flat.length) "…" else ""
                                add(idx to "文字認識: $prefix${flat.substring(start, end)}$suffix")
                            }
                        }
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showNotebookSearch = false },
            title = { Text("ノート内検索・ページ移動") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (notebook.pages.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("ページジャンプ: P.${jumpPage.roundToInt()} / ${notebook.pages.size}", style = MaterialTheme.typography.labelLarge)
                                TextButton(onClick = {
                                    onSelectPage(jumpPage.roundToInt() - 1)
                                    showNotebookSearch = false
                                }) { Text("移動") }
                            }
                            Slider(
                                value = jumpPage,
                                onValueChange = { jumpPage = it },
                                valueRange = 1f..notebook.pages.size.toFloat()
                            )
                        }
                        HorizontalDivider()
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("PDF・手書き・テキスト・しおりを検索") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // On-device OCR indexing button for PDF & handwriting
                    OutlinedButton(
                        onClick = onRecognizeNotebookText,
                        enabled = !state.isRecognizingText,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isRecognizingText) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(state.ocrProgressLabel ?: "文字認識中...")
                        } else {
                            Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (indexedPageCount > 0) {
                                    "PDF・手書きを再認識 (済: $indexedPageCount/${notebook.pages.size}P)"
                                } else {
                                    "全ページ文字認識 (PDF・手書き)"
                                }
                            )
                        }
                    }

                    if (query.isNotBlank()) {
                        if (searchMatches.isEmpty()) {
                            Text(
                                "一致する文字が見つかりませんでした（未認識のPDF・手書きは上のボタンで認識できます）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                searchMatches.take(10).forEach { (pageIdx, snippet) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSelectPage(pageIdx)
                                                showNotebookSearch = false
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                "P.${pageIdx + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                snippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotebookSearch = false }) { Text("閉じる") }
            }
        )
    }

    val pendingOcrText = state.pendingOcrConvertText
    if (pendingOcrText != null) {
        var editableText by remember(pendingOcrText) { mutableStateOf(pendingOcrText) }
        val hasStrokes = state.lassoSelection.strokeIds.isNotEmpty()
        AlertDialog(
            onDismissRequest = onDismissOcrDialog,
            title = { Text("手書き・PDFの文字認識結果") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "認識結果を編集してテキストとして配置・置換、またはコピーできます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editableText,
                        onValueChange = { editableText = it },
                        label = { Text("認識テキスト") },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onCopyOcrText(editableText)
                                onDismissOcrDialog()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("コピー")
                        }
                        OutlinedButton(
                            onClick = { onApplyOcrText(editableText, false) },
                            enabled = editableText.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("追加配置")
                        }
                    }
                }
            },
            confirmButton = {
                if (hasStrokes) {
                    Button(
                        onClick = { onApplyOcrText(editableText, true) },
                        enabled = editableText.isNotBlank()
                    ) {
                        Text("手書きをテキストに置換")
                    }
                } else {
                    Button(
                        onClick = { onApplyOcrText(editableText, false) },
                        enabled = editableText.isNotBlank()
                    ) {
                        Text("テキスト配置")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissOcrDialog) { Text("閉じる") }
            }
        )
    }
}

@Composable
private fun StudyTimerPill(
    onClose: () -> Unit,
    onPomodoroFinished: () -> Unit
) {
    var isPomodoro by remember { mutableStateOf(true) }
    var isRunning by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(25 * 60) }

    LaunchedEffect(isRunning, isPomodoro) {
        while (isRunning) {
            delay(1000L)
            if (isPomodoro) {
                if (seconds > 0) {
                    seconds--
                    if (seconds == 0) {
                        isRunning = false
                        onPomodoroFinished()
                    }
                }
            } else {
                seconds++
            }
        }
    }

    val mm = seconds / 60
    val ss = seconds % 60
    val timeText = "%02d:%02d".format(mm, ss)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
        modifier = Modifier.border(
            0.8.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            RoundedCornerShape(20.dp)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.clickable {
                    isRunning = false
                    isPomodoro = !isPomodoro
                    seconds = if (isPomodoro) 25 * 60 else 0
                }
            ) {
                Text(
                    text = if (isPomodoro) "25m" else "計時",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            Text(
                text = timeText,
                style = MaterialTheme.typography.titleSmall,
                color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            IconButton(
                onClick = {
                    if (isPomodoro && seconds == 0) seconds = 25 * 60
                    isRunning = !isRunning
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isRunning) "一時停止" else "開始",
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(
                onClick = {
                    isRunning = false
                    seconds = if (isPomodoro) 25 * 60 else 0
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "リセット", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Close, contentDescription = "閉じる", modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun IosSidebarIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val sw = 1.6.dp.toPx()
        val inset = sw * 0.6f
        val rectW = size.width - inset * 2f
        val rectH = size.height - inset * 2f
        val corner = 3.2.dp.toPx()
        // Outer rounded frame
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(rectW, rectH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw)
        )
        // Left sidebar vertical divider (at ~36% width)
        val dividerX = inset + rectW * 0.36f
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(dividerX, inset),
            end = androidx.compose.ui.geometry.Offset(dividerX, inset + rectH),
            strokeWidth = sw
        )
        // 3 subtle horizontal lines inside the left sidebar pane (SF Symbol sidebar.left style)
        val barLeft = inset + rectW * 0.11f
        val barRight = dividerX - rectW * 0.09f
        val barStroke = 1.25.dp.toPx()
        listOf(0.30f, 0.50f, 0.70f).forEach { frac ->
            val y = inset + rectH * frac
            drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(barLeft, y),
                end = androidx.compose.ui.geometry.Offset(barRight, y),
                strokeWidth = barStroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

@Composable
private fun ToolChipButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accentDotColor: Int? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .animateContentSize()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (selected) 10.dp else 8.dp,
                vertical = 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
                if (accentDotColor != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(accentDotColor))
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface,
                                shape = CircleShape
                            )
                    )
                }
            }
            if (selected) {
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
