package com.usefulnote.app.ui.editor

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.usefulnote.app.data.ExportAction
import com.usefulnote.app.data.ExportFormat
import com.usefulnote.app.data.ExportManager
import com.usefulnote.app.data.ExportResult
import com.usefulnote.app.data.ExportScope
import com.usefulnote.app.data.NotebookRepository
import com.usefulnote.app.data.PdfImporter
import com.usefulnote.app.engine.LassoEngine
import com.usefulnote.app.engine.LassoSelection
import com.usefulnote.app.engine.captureSelectionBitmap
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.HighlighterSettings
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PageSnapshot
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.PastedImage
import com.usefulnote.app.model.PenSettings
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.StabilizationLevel
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.UndoHistory
import com.usefulnote.app.model.WritingGuideStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

data class OpenNotebookTab(
    val notebookId: String,
    val title: String,
    val pageIndex: Int = 0
)

data class AppUiState(
    val notebooks: List<Notebook> = emptyList(),
    val openTabs: List<OpenNotebookTab> = emptyList(),
    val currentNotebook: Notebook? = null,
    val currentPageIndex: Int = 0,
    val currentPdfBitmap: Bitmap? = null,

    val activeTool: ActiveTool = ActiveTool.PEN,
    val lassoMode: com.usefulnote.app.model.LassoMode = com.usefulnote.app.model.LassoMode.FREEHAND,
    val penSettings: PenSettings = PenSettings(),
    val highlighterSettings: HighlighterSettings = HighlighterSettings(),
    val eraserMode: EraserMode = EraserMode.STROKE,
    val eraserRadiusPt: Float = 12f,

    val preferences: AppPreferences = AppPreferences(),
    val writingGuideStyle: WritingGuideStyle = WritingGuideStyle.NONE,

    // Zoom Writing Box state
    val isZoomBoxVisible: Boolean = false,
    val zoomBoxAutoAdvance: Boolean = true,
    val zoomBoxScalePreset: Int = 1, // 0=4x, 1=6x, 2=8x, 3=10x
    val zoomBoxTargetRect: RectBounds = RectBounds(24f, 48f, 116f, 94f),

    // Lasso selection state
    val lassoSelection: LassoSelection = LassoSelection(),

    // Undo / Redo availability
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,

    // Transient UI feedback
    val statusBanner: String? = null,
    val isExporting: Boolean = false,
    val isCloudSyncing: Boolean = false,

    // In-app updater state
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateCheckResult: com.usefulnote.app.data.UpdateCheckResult? = null,

    // On-device OCR / Handwriting-to-Text state
    val isRecognizingText: Boolean = false,
    val ocrProgressLabel: String? = null,
    val pendingOcrConvertText: String? = null,

    // Custom & preset stickers (handwriting + text)
    val stickers: List<com.usefulnote.app.model.StickerItem> = emptyList(),

    // Same-PDF / Same-Notebook Dual View (2-pane split)
    val isDualViewEnabled: Boolean = false,
    val secondaryPageIndex: Int = 0,
    val secondaryPdfBitmap: Bitmap? = null,

    // Pen-mode PDF gesture annotation popup
    val pendingPdfGesture: PdfGestureSelection? = null
) {
    val currentPage: PageData?
        get() = currentNotebook?.pages?.getOrNull(currentPageIndex)

    val secondaryPage: PageData?
        get() = currentNotebook?.pages?.getOrNull(secondaryPageIndex)

    val currentStabilization: StabilizationConfig
        get() {
            val activePen = if (activeTool == ActiveTool.HIGHLIGHTER) PenType.HIGHLIGHTER else penSettings.penType
            return preferences.stabilizationFor(activePen)
        }

    val zoomBoxLevelLabel: String
        get() {
            val pageW = currentPage?.widthPt ?: PaperSize.A4.widthPt
            val rectW = zoomBoxTargetRect.width.coerceAtLeast(16f)
            val approxZoom = (pageW / rectW).coerceIn(1.5f, 20f)
            return "${"%.1f".format(approxZoom)}×"
        }
}

data class PdfGestureSelection(
    val region: RectBounds,
    val recognizedText: String
)

class NoteAppViewModel(application: Application) : AndroidViewModel(application) {

    val repository = NotebookRepository(application)
    val pdfImporter = PdfImporter(application, repository)
    val exportManager = ExportManager(application, repository, pdfImporter)
    val backupManager = com.usefulnote.app.data.BackupManager(application)
    val cloudSyncManager = com.usefulnote.app.data.CloudSyncManager(application, repository)
    val updateManager = com.usefulnote.app.data.AppUpdateManager(application)
    val textRecognizer = com.usefulnote.app.data.TextRecognitionManager(application)

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val undoHistory = UndoHistory(maxHistory = 60)
    private var eraseGestureRecordedUndo = false
    private var previousToolBeforeEraser: ActiveTool = ActiveTool.PEN

    init {
        viewModelScope.launch {
            val prefs = repository.loadPreferences()
            textRecognizer.currentLanguage = prefs.appLanguage
            val list = repository.listNotebooks()
            val loadedStickers = repository.loadStickers()
            _uiState.update { it.copy(notebooks = list, preferences = prefs, stickers = loadedStickers) }
            if (prefs.cloudSync.autoSyncEnabled && !prefs.cloudSync.folderUri.isNullOrBlank()) {
                syncCloudNow(silentIfNotConfigured = true)
            }
            if (prefs.githubUpdateToken.isNotBlank()) {
                checkForAppUpdate(silentIfUpToDate = true)
            }
        }
    }

    fun refreshNotebooks() {
        viewModelScope.launch {
            val list = repository.listNotebooks()
            _uiState.update { it.copy(notebooks = list) }
            com.usefulnote.app.widget.UsefulNoteWidgetProvider.requestRefreshAll(getApplication())
        }
    }

    fun createNotebook(
        title: String,
        size: PaperSize,
        orientation: PaperOrientation,
        template: PaperTemplate,
        bgColor: PaperBackgroundColor,
        folderName: String = "",
        coverTemplate: String? = null,
        coverImageUri: Uri? = null
    ) {
        viewModelScope.launch {
            val coverBmp = coverImageUri?.let { decodeCoverUri(it) }
            val nb = repository.createNotebook(title, size, orientation, template, bgColor, folderName, coverTemplate, coverBmp)
            val list = repository.listNotebooks()
            _uiState.update { it.copy(notebooks = list) }
            openNotebook(nb)
        }
    }

    fun setNotebookCover(id: String, coverTemplate: String?, coverImageUri: Uri? = null) {
        viewModelScope.launch {
            val coverBmp = coverImageUri?.let { decodeCoverUri(it) }
            val updated = repository.setNotebookCover(id, coverTemplate, coverBmp)
            if (updated != null && _uiState.value.currentNotebook?.id == id) {
                _uiState.update { it.copy(currentNotebook = updated) }
            }
            refreshNotebooks()
            showBanner("表紙を更新しました")
        }
    }

    private suspend fun decodeCoverUri(uri: Uri): Bitmap? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val app = getApplication<Application>()
            app.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = android.graphics.BitmapFactory.decodeStream(stream) ?: return@use null
                val maxSide = 1200
                if (raw.width > maxSide || raw.height > maxSide) {
                    val scale = maxSide.toFloat() / maxOf(raw.width, raw.height).toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * scale).toInt().coerceAtLeast(1),
                        (raw.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== raw) raw.recycle()
                    scaled
                } else raw
            }
        }.getOrNull()
    }

    fun importPdf(uri: Uri) {
        viewModelScope.launch {
            showBanner("ファイルをアップロードしています...")
            val nb = pdfImporter.importDocumentAsNotebook(uri)
            if (nb != null) {
                val list = repository.listNotebooks()
                _uiState.update { it.copy(notebooks = list) }
                openNotebook(nb)
                showBanner("${nb.title} (${nb.pages.size}ページ) を読み込みました")
            } else {
                showBanner("ファイルのアップロードに失敗しました")
            }
        }
    }

    fun renameNotebook(id: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameNotebook(id, newTitle)
            refreshNotebooks()
        }
    }

    fun togglePinNotebook(id: String) {
        viewModelScope.launch {
            repository.togglePinNotebook(id)
            refreshNotebooks()
        }
    }

    fun setNotebookFolder(id: String, folderName: String) {
        viewModelScope.launch {
            repository.setNotebookFolder(id, folderName)
            refreshNotebooks()
        }
    }

    fun deleteNotebook(id: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val curPrefs = _uiState.value.preferences
            val updatedPrefs = curPrefs.copy(
                deletedNotebookIds = curPrefs.deletedNotebookIds + (id to now)
            )
            _uiState.update { state ->
                state.copy(
                    preferences = updatedPrefs,
                    openTabs = state.openTabs.filterNot { it.notebookId == id },
                    currentNotebook = if (state.currentNotebook?.id == id) null else state.currentNotebook
                )
            }
            repository.savePreferences(updatedPrefs)
            repository.deleteNotebook(id)
            refreshNotebooks()
            if (updatedPrefs.cloudSync.autoSyncEnabled && !updatedPrefs.cloudSync.folderUri.isNullOrBlank()) {
                syncCloudNow(silentIfNotConfigured = true)
            }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val res = backupManager.exportBackupToUri(uri)
            res.onSuccess { count -> showBanner("バックアップを保存しました（${count}ファイル）") }
                .onFailure { e -> showBanner("バックアップ失敗: ${e.message}") }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            val res = backupManager.restoreBackupFromUri(uri)
            res.onSuccess { count ->
                val prefs = repository.loadPreferences()
                val list = repository.listNotebooks()
                _uiState.update { it.copy(notebooks = list, preferences = prefs) }
                showBanner("バックアップを復元しました（${count}ファイル）")
            }.onFailure { e ->
                showBanner("復元に失敗しました: ${e.message}")
            }
        }
    }

    fun openNotebook(notebook: Notebook, initialPageIndex: Int = 0) {
        if (_uiState.value.currentNotebook != null && _uiState.value.currentNotebook?.id != notebook.id) {
            persistCurrentNotebook()
        }
        undoHistory.clear()
        val safePageIndex = initialPageIndex.coerceIn(0, (notebook.pages.size - 1).coerceAtLeast(0))
        val targetPage = notebook.pages.getOrNull(safePageIndex)
        val defaultZoomRect = computeZoomRectForPreset(
            pageWidth = targetPage?.widthPt ?: PaperSize.A4.widthPt,
            pageHeight = targetPage?.heightPt ?: PaperSize.A4.heightPt,
            preset = 1,
            left = 24f,
            top = 48f
        )
        _uiState.update { prev ->
            val prevCur = prev.currentNotebook
            val updatedTabs = prev.openTabs.map { t ->
                if (prevCur != null && t.notebookId == prevCur.id) {
                    t.copy(title = prevCur.title, pageIndex = prev.currentPageIndex)
                } else {
                    t
                }
            }.toMutableList()
            val existingIdx = updatedTabs.indexOfFirst { it.notebookId == notebook.id }
            val newTab = OpenNotebookTab(notebook.id, notebook.title, safePageIndex)
            if (existingIdx >= 0) {
                updatedTabs[existingIdx] = newTab
            } else {
                updatedTabs.add(newTab)
            }
            prev.copy(
                openTabs = updatedTabs,
                currentNotebook = notebook,
                currentPageIndex = safePageIndex,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection(),
                canUndo = false,
                canRedo = false,
                zoomBoxTargetRect = defaultZoomRect
            )
        }
        loadCurrentPagePdfBitmap()
    }

    fun openNotebookById(notebookId: String) {
        viewModelScope.launch {
            val nb = _uiState.value.notebooks.firstOrNull { it.id == notebookId }
                ?: repository.loadNotebook(notebookId)
            if (nb != null) {
                val rememberedPage = _uiState.value.openTabs.firstOrNull { it.notebookId == notebookId }?.pageIndex ?: 0
                openNotebook(nb, rememberedPage)
            }
        }
    }

    fun switchToTab(notebookId: String) {
        if (_uiState.value.currentNotebook?.id == notebookId) return
        val tab = _uiState.value.openTabs.firstOrNull { it.notebookId == notebookId }
        viewModelScope.launch {
            val nb = repository.loadNotebook(notebookId)
                ?: _uiState.value.notebooks.firstOrNull { it.id == notebookId }
            if (nb != null) {
                openNotebook(nb, tab?.pageIndex ?: 0)
            }
        }
    }

    fun openNotebookInNewTab(notebookId: String) {
        switchToTab(notebookId)
    }

    fun closeTab(notebookId: String) {
        val state = _uiState.value
        val remaining = state.openTabs.filterNot { it.notebookId == notebookId }
        if (state.currentNotebook?.id == notebookId) {
            persistCurrentNotebook()
            if (remaining.isNotEmpty()) {
                _uiState.update { it.copy(openTabs = remaining) }
                switchToTab(remaining.last().notebookId)
            } else {
                _uiState.update { it.copy(openTabs = emptyList()) }
                closeNotebook()
            }
        } else {
            _uiState.update { it.copy(openTabs = remaining) }
        }
    }

    fun setPenLineStyle(style: com.usefulnote.app.model.StrokeLineStyle) {
        _uiState.update {
            it.copy(penSettings = it.penSettings.copy(lineStyle = style))
        }
    }

    fun expandCurrentPageMargins(
        topPt: Float = 0f,
        bottomPt: Float = 0f,
        leftPt: Float = 0f,
        rightPt: Float = 0f
    ) {
        if (topPt <= 0f && bottomPt <= 0f && leftPt <= 0f && rightPt <= 0f) return
        mutateCurrentPage("余白を拡張") { p ->
            p.expandMargins(topPt = topPt, bottomPt = bottomPt, leftPt = leftPt, rightPt = rightPt)
        }
        showBanner("ページの余白を拡張しました")
    }

    fun closeNotebook() {
        persistCurrentNotebook()
        undoHistory.clear()
        _uiState.update {
            it.copy(
                currentNotebook = null,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection(),
                isZoomBoxVisible = false,
                canUndo = false,
                canRedo = false
            )
        }
        refreshNotebooks()
        val cloud = _uiState.value.preferences.cloudSync
        if (cloud.autoSyncEnabled && !cloud.folderUri.isNullOrBlank()) {
            syncCloudNow(silentIfNotConfigured = true)
        }
    }

    fun selectPage(index: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        val clamped = index.coerceIn(0, nb.pages.lastIndex)
        if (clamped == _uiState.value.currentPageIndex) return
        _uiState.update { prev ->
            prev.copy(
                currentPageIndex = clamped,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection(),
                openTabs = prev.openTabs.map { t ->
                    if (t.notebookId == nb.id) t.copy(pageIndex = clamped) else t
                }
            )
        }
        loadCurrentPagePdfBitmap()
    }

    fun addNewPage() {
        val nb = _uiState.value.currentNotebook ?: return
        insertPageAfter(nb.pages.lastIndex)
    }

    fun insertPageAfter(index: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        val (w, h) = nb.defaultPaperSize.dimensionsFor(nb.defaultOrientation)
        val newPage = PageData(
            widthPt = w,
            heightPt = h,
            template = nb.defaultTemplate,
            backgroundColor = nb.defaultBackgroundColor
        )
        val insertIdx = (index + 1).coerceIn(0, nb.pages.size)
        val newPages = nb.pages.toMutableList().apply { add(insertIdx, newPage) }
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = newPages),
                currentPageIndex = insertIdx,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection()
            )
        }
        persistCurrentNotebook()
    }

    fun duplicatePage(index: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        val src = nb.pages.getOrNull(index) ?: return
        val copyPage = src.copy(id = UUID.randomUUID().toString())
        val insertIdx = (index + 1).coerceIn(0, nb.pages.size)
        val newPages = nb.pages.toMutableList().apply { add(insertIdx, copyPage) }
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = newPages),
                currentPageIndex = insertIdx,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection()
            )
        }
        loadCurrentPagePdfBitmap()
        persistCurrentNotebook()
    }

    fun deletePage(index: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        if (nb.pages.size <= 1 || index !in nb.pages.indices) return
        val newPages = nb.pages.toMutableList().apply { removeAt(index) }
        val newCur = _uiState.value.currentPageIndex.coerceIn(0, newPages.lastIndex)
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = newPages),
                currentPageIndex = newCur,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection()
            )
        }
        loadCurrentPagePdfBitmap()
        persistCurrentNotebook()
    }

    fun movePage(fromIdx: Int, toIdx: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        if (fromIdx !in nb.pages.indices || toIdx !in nb.pages.indices || fromIdx == toIdx) return
        val newPages = nb.pages.toMutableList()
        val item = newPages.removeAt(fromIdx)
        newPages.add(toIdx, item)
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = newPages),
                currentPageIndex = toIdx,
                currentPdfBitmap = null
            )
        }
        loadCurrentPagePdfBitmap()
        persistCurrentNotebook()
    }

    fun changePageTemplate(index: Int, template: PaperTemplate, bgColor: PaperBackgroundColor) {
        val nb = _uiState.value.currentNotebook ?: return
        if (index !in nb.pages.indices) return
        val newPages = nb.pages.toMutableList()
        newPages[index] = newPages[index].copy(template = template, backgroundColor = bgColor)
        _uiState.update { it.copy(currentNotebook = nb.copy(pages = newPages)) }
        persistCurrentNotebook()
    }

    private fun loadCurrentPagePdfBitmap() {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = state.currentPage ?: return
        val pdfFile = page.pdfFileName ?: return
        val pdfPageIdx = page.pdfPageIndex ?: return
        viewModelScope.launch {
            val bmp = pdfImporter.renderPdfPage(nb.id, pdfFile, pdfPageIdx, scale = 2.5f)
            if (_uiState.value.currentNotebook?.id == nb.id && _uiState.value.currentPageIndex == state.currentPageIndex) {
                _uiState.update { it.copy(currentPdfBitmap = bmp) }
            }
        }
    }

    // ---- Tools & Pen Customization ----

    fun setActiveTool(tool: ActiveTool) {
        val current = _uiState.value.activeTool
        if (tool != current) {
            previousToolBeforeEraser = current
        }
        _uiState.update {
            it.copy(
                activeTool = tool,
                lassoSelection = if (tool == ActiveTool.LASSO) it.lassoSelection else LassoSelection()
            )
        }
    }

    // ---- Stylus Hardware Side-Button & Double-Tap ----

    fun setStylusSideButtonAction(action: com.usefulnote.app.model.StylusButtonAction) {
        val updated = _uiState.value.preferences.copy(stylusSideButtonAction = action)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun setStylusDoubleTapAction(action: com.usefulnote.app.model.StylusButtonAction) {
        val updated = _uiState.value.preferences.copy(stylusDoubleTapAction = action)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun setFingerRole(role: com.usefulnote.app.model.FingerRole) {
        val updated = _uiState.value.preferences.copy(fingerRole = role)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun setAutoFillClosedShapes(enabled: Boolean) {
        val updated = _uiState.value.preferences.copy(autoFillClosedShapes = enabled)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun updateStroke(updated: Stroke) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val idx = state.currentPageIndex
        if (idx !in nb.pages.indices) return
        val curPage = nb.pages[idx]
        if (curPage.strokes.none { it.id == updated.id }) return
        val updatedPages = nb.pages.toMutableList()
        updatedPages[idx] = curPage.copy(
            strokes = curPage.strokes.map { if (it.id == updated.id) updated else it }
        )
        val updatedNb = nb.copy(pages = updatedPages, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(currentNotebook = updatedNb) }
        persistCurrentNotebook()
    }

    fun onStylusSideButtonClicked(isDoubleTap: Boolean) {
        val prefs = _uiState.value.preferences
        val action = if (isDoubleTap) prefs.stylusDoubleTapAction else prefs.stylusSideButtonAction
        val current = _uiState.value.activeTool
        when (action) {
            com.usefulnote.app.model.StylusButtonAction.TOGGLE_ERASER -> {
                val target = if (current == ActiveTool.ERASER) previousToolBeforeEraser else ActiveTool.ERASER
                setActiveTool(target)
                showBanner("ペンボタン: ${target.labelJa}")
            }
            com.usefulnote.app.model.StylusButtonAction.TOGGLE_LASSO -> {
                val target = if (current == ActiveTool.LASSO) previousToolBeforeEraser else ActiveTool.LASSO
                setActiveTool(target)
                showBanner("ペンボタン: ${target.labelJa}")
            }
            com.usefulnote.app.model.StylusButtonAction.TOGGLE_HIGHLIGHTER -> {
                val target = if (current == ActiveTool.HIGHLIGHTER) previousToolBeforeEraser else ActiveTool.HIGHLIGHTER
                setActiveTool(target)
                showBanner("ペンボタン: ${target.labelJa}")
            }
            com.usefulnote.app.model.StylusButtonAction.PREVIOUS_TOOL -> {
                val target = previousToolBeforeEraser
                if (target != current) {
                    setActiveTool(target)
                    showBanner("ペンボタン: ${target.labelJa}に戻る")
                }
            }
            com.usefulnote.app.model.StylusButtonAction.UNDO -> {
                undo()
                showBanner("ペンボタン: 1つ戻りました")
            }
            com.usefulnote.app.model.StylusButtonAction.NONE -> Unit
        }
    }

    // ---- Same-PDF / Same-Notebook Dual View (2-pane split) ----

    fun toggleDualView() {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val nextEnabled = !state.isDualViewEnabled
        val defaultSecondary = if (nb.pages.size > 1) {
            (state.currentPageIndex + 1).coerceAtMost(nb.pages.lastIndex)
        } else {
            0
        }
        _uiState.update {
            it.copy(
                isDualViewEnabled = nextEnabled,
                secondaryPageIndex = if (nextEnabled) defaultSecondary else it.secondaryPageIndex,
                secondaryPdfBitmap = if (nextEnabled) null else null
            )
        }
        if (nextEnabled) {
            loadSecondaryPagePdfBitmap()
        }
    }

    fun selectSecondaryPage(index: Int) {
        val nb = _uiState.value.currentNotebook ?: return
        val clamped = index.coerceIn(0, nb.pages.lastIndex)
        if (clamped == _uiState.value.secondaryPageIndex && _uiState.value.secondaryPdfBitmap != null) return
        _uiState.update { it.copy(secondaryPageIndex = clamped, secondaryPdfBitmap = null) }
        loadSecondaryPagePdfBitmap()
    }

    private fun loadSecondaryPagePdfBitmap() {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = nb.pages.getOrNull(state.secondaryPageIndex) ?: return
        val pdfFile = page.pdfFileName ?: return
        val pdfIdx = page.pdfPageIndex ?: return
        viewModelScope.launch {
            val bmp = pdfImporter.renderPdfPage(nb.id, pdfFile, pdfIdx, scale = 2.2f)
            if (_uiState.value.currentNotebook?.id == nb.id && _uiState.value.secondaryPageIndex == state.secondaryPageIndex) {
                _uiState.update { it.copy(secondaryPdfBitmap = bmp) }
            }
        }
    }

    fun addStrokeToSecondaryPage(stroke: Stroke) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val secIdx = state.secondaryPageIndex
        if (secIdx == state.currentPageIndex) {
            addStroke(stroke)
            return
        }
        if (secIdx !in nb.pages.indices) return
        val updatedPages = nb.pages.toMutableList()
        updatedPages[secIdx] = updatedPages[secIdx].copy(strokes = updatedPages[secIdx].strokes + stroke)
        val updatedNb = nb.copy(pages = updatedPages, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(currentNotebook = updatedNb) }
        persistCurrentNotebook()
    }

    fun eraseAtSecondaryPage(pageX: Float, pageY: Float, radiusPt: Float, mode: EraserMode) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val secIdx = state.secondaryPageIndex
        if (secIdx == state.currentPageIndex) {
            eraseAt(pageX, pageY, radiusPt, mode)
            return
        }
        if (secIdx !in nb.pages.indices) return
        val targetPage = nb.pages[secIdx]
        val newStrokes = targetPage.strokes.filterNot { stroke ->
            val canErase = mode != EraserMode.HIGHLIGHTER_ONLY || stroke.penType == PenType.HIGHLIGHTER
            canErase && LassoEngine.doesEraserHitStroke(stroke, pageX, pageY, radiusPt)
        }
        if (newStrokes.size != targetPage.strokes.size) {
            val updatedPages = nb.pages.toMutableList()
            updatedPages[secIdx] = targetPage.copy(strokes = newStrokes)
            val updatedNb = nb.copy(pages = updatedPages, updatedAt = System.currentTimeMillis())
            _uiState.update { it.copy(currentNotebook = updatedNb) }
            persistCurrentNotebook()
        }
    }

    // ---- Pen-Mode PDF Text Gesture Annotation ----

    fun onPdfTextRegionSelected(region: RectBounds) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = state.currentPage ?: return
        viewModelScope.launch {
            val text = textRecognizer.recognizePdfRegion(nb.id, page, region, pdfImporter)
            _uiState.update {
                it.copy(pendingPdfGesture = PdfGestureSelection(region = region, recognizedText = text))
            }
        }
    }

    fun dismissPdfGestureDialog() {
        _uiState.update { it.copy(pendingPdfGesture = null) }
    }

    fun applyPdfGestureHighlight(colorArgb: Int = 0xFFFFF026.toInt()) {
        val gesture = _uiState.value.pendingPdfGesture ?: return
        val r = gesture.region
        val midY = r.centerY
        val w = r.height.coerceIn(10f, 28f)
        val pts = com.usefulnote.app.engine.ShapeRecognizer.generateLinePoints(r.left, midY, r.right, midY, w)
        val hlStroke = Stroke(
            penType = PenType.HIGHLIGHTER,
            colorArgb = colorArgb,
            baseWidth = w,
            alpha = 0.45f,
            points = pts,
            isShapeSnapped = true,
            shapeLabel = "ハイライト"
        )
        mutateCurrentPage("PDFハイライト") { p -> p.copy(strokes = p.strokes + hlStroke) }
        _uiState.update { it.copy(pendingPdfGesture = null) }
        showBanner("PDFテキストをハイライトしました")
    }

    fun applyPdfGestureUnderline(colorArgb: Int = 0xFFEF4444.toInt()) {
        val gesture = _uiState.value.pendingPdfGesture ?: return
        val r = gesture.region
        val y = (r.bottom - 1.5f).coerceAtLeast(r.top + 4f)
        val pts = com.usefulnote.app.engine.ShapeRecognizer.generateLinePoints(r.left, y, r.right, y, 1.8f)
        val lineStroke = Stroke(
            penType = PenType.BALLPOINT,
            colorArgb = colorArgb,
            baseWidth = 1.8f,
            alpha = 1f,
            points = pts,
            isShapeSnapped = true,
            shapeLabel = "下線"
        )
        mutateCurrentPage("PDF下線") { p -> p.copy(strokes = p.strokes + lineStroke) }
        _uiState.update { it.copy(pendingPdfGesture = null) }
        showBanner("PDFテキストに下線を引きました")
    }

    fun setPenType(penType: PenType) {
        if (penType == PenType.HIGHLIGHTER) {
            setActiveTool(ActiveTool.HIGHLIGHTER)
            return
        }
        val cfg = getQuickBarConfig(penType)
        val idx = cfg.selectedWidthIndex.coerceIn(0, cfg.widthPresets.lastIndex)
        val presetWidth = cfg.widthPresets.getOrElse(idx) { penType.defaultWidthPt }
        val presetColor = cfg.colorForSlot(idx)
        val presetStyle = cfg.lineStyleForSlot(idx)
        _uiState.update {
            it.copy(
                activeTool = ActiveTool.PEN,
                penSettings = it.penSettings.copy(
                    penType = penType,
                    widthPt = presetWidth.coerceIn(penType.minWidthPt, penType.maxWidthPt),
                    colorArgb = presetColor ?: it.penSettings.colorArgb,
                    lineStyle = presetStyle,
                    alpha = penType.defaultAlpha
                )
            )
        }
    }

    private fun currentBarPenType(): PenType =
        if (_uiState.value.activeTool == ActiveTool.HIGHLIGHTER) PenType.HIGHLIGHTER else _uiState.value.penSettings.penType

    private fun getQuickBarConfig(penType: PenType): com.usefulnote.app.model.PenQuickBarConfig {
        return _uiState.value.preferences.penBarConfigs[penType]
            ?: com.usefulnote.app.model.DefaultPalettes.defaultQuickBarConfig(penType)
    }

    fun selectQuickWidthPreset(index: Int) {
        val penType = currentBarPenType()
        val cfg = getQuickBarConfig(penType)
        val clampedIdx = index.coerceIn(0, cfg.widthPresets.lastIndex)
        val targetWidth = cfg.widthPresets[clampedIdx].coerceIn(penType.minWidthPt, penType.maxWidthPt)
        val targetColor = cfg.colorForSlot(clampedIdx)
        val targetLineStyle = cfg.lineStyleForSlot(clampedIdx)

        val updatedMap = _uiState.value.preferences.penBarConfigs.toMutableMap()
        updatedMap[penType] = cfg.copy(selectedWidthIndex = clampedIdx)
        updatePreferences(_uiState.value.preferences.copy(penBarConfigs = updatedMap))

        _uiState.update { state ->
            if (penType == PenType.HIGHLIGHTER) {
                state.copy(
                    highlighterSettings = state.highlighterSettings.copy(
                        widthPt = targetWidth,
                        colorArgb = targetColor ?: state.highlighterSettings.colorArgb
                    )
                )
            } else {
                state.copy(
                    penSettings = state.penSettings.copy(
                        widthPt = targetWidth,
                        colorArgb = targetColor ?: state.penSettings.colorArgb,
                        lineStyle = targetLineStyle
                    )
                )
            }
        }
    }

    fun updateQuickWidthPreset(index: Int, newWidthPt: Float) {
        val penType = currentBarPenType()
        val cfg = getQuickBarConfig(penType)
        val clampedIdx = index.coerceIn(0, cfg.widthPresets.lastIndex)
        updateQuickPenPreset(
            index = clampedIdx,
            newWidthPt = newWidthPt,
            newColorArgb = cfg.colorForSlot(clampedIdx),
            newLineStyle = cfg.lineStyleForSlot(clampedIdx)
        )
    }

    fun updateQuickPenPreset(
        index: Int,
        newWidthPt: Float,
        newColorArgb: Int?,
        newLineStyle: com.usefulnote.app.model.StrokeLineStyle
    ) {
        val penType = currentBarPenType()
        val cfg = getQuickBarConfig(penType)
        val slotCount = cfg.widthPresets.size.coerceAtLeast(3)
        val clampedIdx = index.coerceIn(0, slotCount - 1)
        val clampedW = newWidthPt.coerceIn(penType.minWidthPt, penType.maxWidthPt)

        val newWidths = MutableList(slotCount) { i -> cfg.widthPresets.getOrElse(i) { penType.defaultWidthPt } }
        newWidths[clampedIdx] = clampedW

        val newColors = MutableList<Int?>(slotCount) { i -> cfg.presetColors.getOrNull(i) }
        newColors[clampedIdx] = newColorArgb

        val newStyles = MutableList(slotCount) { i ->
            cfg.presetLineStyles.getOrNull(i) ?: com.usefulnote.app.model.StrokeLineStyle.SOLID
        }
        newStyles[clampedIdx] = if (penType == PenType.HIGHLIGHTER) {
            com.usefulnote.app.model.StrokeLineStyle.SOLID
        } else {
            newLineStyle
        }

        val updatedMap = _uiState.value.preferences.penBarConfigs.toMutableMap()
        updatedMap[penType] = cfg.copy(
            widthPresets = newWidths,
            selectedWidthIndex = clampedIdx,
            presetColors = newColors,
            presetLineStyles = newStyles
        )
        updatePreferences(_uiState.value.preferences.copy(penBarConfigs = updatedMap))

        _uiState.update { state ->
            if (penType == PenType.HIGHLIGHTER) {
                state.copy(
                    highlighterSettings = state.highlighterSettings.copy(
                        widthPt = clampedW,
                        colorArgb = newColorArgb ?: state.highlighterSettings.colorArgb
                    )
                )
            } else {
                state.copy(
                    penSettings = state.penSettings.copy(
                        widthPt = clampedW,
                        colorArgb = newColorArgb ?: state.penSettings.colorArgb,
                        lineStyle = newStyles[clampedIdx]
                    )
                )
            }
        }
    }

    fun saveCurrentPenToQuickPreset(index: Int) {
        val state = _uiState.value
        val penType = currentBarPenType()
        val curWidth = if (penType == PenType.HIGHLIGHTER) state.highlighterSettings.widthPt else state.penSettings.widthPt
        val curColor = if (penType == PenType.HIGHLIGHTER) state.highlighterSettings.colorArgb else state.penSettings.colorArgb
        val curStyle = if (penType == PenType.HIGHLIGHTER) com.usefulnote.app.model.StrokeLineStyle.SOLID else state.penSettings.lineStyle
        updateQuickPenPreset(index, curWidth, curColor, curStyle)
        showBanner("${penType.labelJa} プリセット${index + 1}に保存しました")
    }

    fun addColorToCurrentPenPalette(argb: Int) {
        val penType = currentBarPenType()
        val cfg = getQuickBarConfig(penType)
        val newColors = if (argb in cfg.paletteColors) cfg.paletteColors else (cfg.paletteColors + argb).takeLast(12)
        val updatedMap = _uiState.value.preferences.penBarConfigs.toMutableMap()
        updatedMap[penType] = cfg.copy(paletteColors = newColors)
        updatePreferences(_uiState.value.preferences.copy(penBarConfigs = updatedMap))
        setPenColor(argb)
    }

    fun removeColorFromCurrentPenPalette(argb: Int) {
        val penType = currentBarPenType()
        val cfg = getQuickBarConfig(penType)
        if (cfg.paletteColors.size <= 1) {
            showBanner("パレットには最低1色必要です")
            return
        }
        val newColors = cfg.paletteColors.filterNot { it == argb }
        val updatedMap = _uiState.value.preferences.penBarConfigs.toMutableMap()
        updatedMap[penType] = cfg.copy(paletteColors = newColors)
        updatePreferences(_uiState.value.preferences.copy(penBarConfigs = updatedMap))
        val activeColor = if (penType == PenType.HIGHLIGHTER) {
            _uiState.value.highlighterSettings.colorArgb
        } else {
            _uiState.value.penSettings.colorArgb
        }
        if (activeColor == argb && newColors.isNotEmpty()) {
            setPenColor(newColors.first())
        }
    }

    fun setPenColor(argb: Int) {
        _uiState.update {
            if (it.activeTool == ActiveTool.HIGHLIGHTER) {
                it.copy(highlighterSettings = it.highlighterSettings.copy(colorArgb = argb))
            } else {
                it.copy(penSettings = it.penSettings.copy(colorArgb = argb))
            }
        }
    }

    fun setPenWidth(widthPt: Float) {
        _uiState.update {
            if (it.activeTool == ActiveTool.HIGHLIGHTER) {
                it.copy(highlighterSettings = it.highlighterSettings.copy(widthPt = widthPt))
            } else {
                it.copy(penSettings = it.penSettings.copy(widthPt = widthPt))
            }
        }
    }

    fun setPenAlpha(alpha: Float) {
        _uiState.update {
            if (it.activeTool == ActiveTool.HIGHLIGHTER) {
                it.copy(highlighterSettings = it.highlighterSettings.copy(alpha = alpha))
            } else {
                it.copy(penSettings = it.penSettings.copy(alpha = alpha))
            }
        }
    }

    fun addCustomColor(argb: Int) {
        val current = _uiState.value.preferences.customColors
        if (argb in current) return
        val updatedPrefs = _uiState.value.preferences.copy(
            customColors = (listOf(argb) + current).take(16)
        )
        updatePreferences(updatedPrefs)
    }

    fun setEraserMode(mode: EraserMode) {
        _uiState.update { it.copy(eraserMode = mode) }
    }

    fun setEraserRadius(radius: Float) {
        _uiState.update { it.copy(eraserRadiusPt = radius) }
    }

    fun setInputMode(mode: InputMode) {
        val prefs = _uiState.value.preferences
        val penType = currentBarPenType()
        val curStab = prefs.stabilizationFor(penType)
        val newStab = when (mode) {
            InputMode.FINGER -> StabilizationConfig.fromLevel(StabilizationLevel.MAX, curStab.velocityWidthDynamics)
            InputMode.STYLUS -> StabilizationConfig.fromLevel(StabilizationLevel.LOW, curStab.velocityWidthDynamics)
            InputMode.AUTO -> curStab
        }
        val updatedMap = prefs.penStabilizations.toMutableMap()
        updatedMap[penType] = newStab
        updatePreferences(prefs.copy(inputMode = mode, stabilization = newStab, penStabilizations = updatedMap))
    }

    fun setStabilizationLevel(level: StabilizationLevel, penType: PenType? = null) {
        val prefs = _uiState.value.preferences
        val targetPen = penType ?: currentBarPenType()
        val curStab = prefs.stabilizationFor(targetPen)
        val newStab = StabilizationConfig.fromLevel(level, curStab.velocityWidthDynamics)
        val updatedMap = prefs.penStabilizations.toMutableMap()
        updatedMap[targetPen] = newStab
        updatePreferences(
            prefs.copy(
                stabilization = if (penType == null) newStab else prefs.stabilization,
                penStabilizations = updatedMap
            )
        )
    }

    fun setStabilizationPercent(percent: Int) {
        val prefs = _uiState.value.preferences
        val targetPen = currentBarPenType()
        val curStab = prefs.stabilizationFor(targetPen)
        val newStab = StabilizationConfig.fromPercent(
            percent = percent,
            velocityDynamics = curStab.velocityWidthDynamics,
            preserveTailFlick = curStab.tailFlickCorrection
        )
        val updatedMap = prefs.penStabilizations.toMutableMap()
        updatedMap[targetPen] = newStab
        updatePreferences(
            prefs.copy(
                stabilization = newStab,
                penStabilizations = updatedMap
            )
        )
    }

    fun updateStabilizationConfig(
        penType: PenType? = null,
        transform: (StabilizationConfig) -> StabilizationConfig
    ) {
        val prefs = _uiState.value.preferences
        val targetPen = penType ?: currentBarPenType()
        val curStab = prefs.stabilizationFor(targetPen)
        val updated = transform(curStab)
        val updatedMap = prefs.penStabilizations.toMutableMap()
        updatedMap[targetPen] = updated
        updatePreferences(
            prefs.copy(
                stabilization = if (penType == null) updated else prefs.stabilization,
                penStabilizations = updatedMap
            )
        )
    }

    fun setAppLanguage(lang: com.usefulnote.app.model.AppLanguage) {
        val prefs = _uiState.value.preferences
        textRecognizer.currentLanguage = lang
        updatePreferences(prefs.copy(appLanguage = lang))
        showBanner("言語 / OCR設定: ${lang.nativeLabel}")
    }

    fun setZoomLockEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        updatePreferences(prefs.copy(zoomLockEnabled = enabled))
        showBanner(if (enabled) "横幅フィット固定（縦スクロール専用）ON" else "ズーム固定を解除しました")
    }

    fun setHoldToSnapEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        updatePreferences(prefs.copy(holdToSnapEnabled = enabled))
    }

    fun setScratchToEraseEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        updatePreferences(prefs.copy(scratchToEraseEnabled = enabled))
    }

    fun setTwoFingerTapAction(action: com.usefulnote.app.model.GestureAction) {
        updatePreferences(_uiState.value.preferences.copy(twoFingerTapAction = action))
    }

    fun setThreeFingerTapAction(action: com.usefulnote.app.model.GestureAction) {
        updatePreferences(_uiState.value.preferences.copy(threeFingerTapAction = action))
    }

    fun setThreeFingerSwipeLeftAction(action: com.usefulnote.app.model.GestureAction) {
        updatePreferences(_uiState.value.preferences.copy(threeFingerSwipeLeftAction = action))
    }

    fun setThreeFingerSwipeRightAction(action: com.usefulnote.app.model.GestureAction) {
        updatePreferences(_uiState.value.preferences.copy(threeFingerSwipeRightAction = action))
    }

    fun performGestureAction(action: com.usefulnote.app.model.GestureAction, onResetZoom: () -> Unit = {}) {
        when (action) {
            com.usefulnote.app.model.GestureAction.NONE -> Unit
            com.usefulnote.app.model.GestureAction.UNDO -> undo()
            com.usefulnote.app.model.GestureAction.REDO -> redo()
            com.usefulnote.app.model.GestureAction.FIT_ZOOM -> {
                onResetZoom()
                showBanner("表示をリセットしました")
            }
            com.usefulnote.app.model.GestureAction.TOGGLE_ERASER -> {
                val cur = _uiState.value.activeTool
                setActiveTool(if (cur == ActiveTool.ERASER) ActiveTool.PEN else ActiveTool.ERASER)
            }
            com.usefulnote.app.model.GestureAction.TOGGLE_LASSO -> {
                val cur = _uiState.value.activeTool
                setActiveTool(if (cur == ActiveTool.LASSO) ActiveTool.PEN else ActiveTool.LASSO)
            }
        }
    }

    fun setHomeItemSize(size: com.usefulnote.app.model.HomeItemSize) {
        val prefs = _uiState.value.preferences
        updatePreferences(prefs.copy(homeItemSize = size))
    }

    fun toggleDarkMode() {
        val prefs = _uiState.value.preferences
        updatePreferences(prefs.copy(darkMode = !prefs.darkMode))
    }

    fun toggleBottomToolbarMode() {
        val prefs = _uiState.value.preferences
        val next = !prefs.bottomToolbarMode
        updatePreferences(prefs.copy(bottomToolbarMode = next))
        showBanner(if (next) "親指操作モード（下部バー）ON" else "標準モード（上部バー）")
    }

    fun toggleHighlighterStraightLine() {
        _uiState.update {
            val next = !it.highlighterSettings.straightLineMode
            it.copy(
                highlighterSettings = it.highlighterSettings.copy(straightLineMode = next),
                statusBanner = if (next) "マーカー直線ロック ON" else "マーカー直線ロック OFF"
            )
        }
    }

    private fun updatePreferences(newPrefs: AppPreferences) {
        _uiState.update { it.copy(preferences = newPrefs) }
        viewModelScope.launch { repository.savePreferences(newPrefs) }
    }

    fun cycleWritingGuide() {
        val entries = WritingGuideStyle.entries
        val next = entries[(_uiState.value.writingGuideStyle.ordinal + 1) % entries.size]
        _uiState.update { it.copy(writingGuideStyle = next) }
        showBanner("補助ガイド: ${next.labelJa}")
    }

    // ---- Drawing, Erasing, TextBox, MaskTape, Undo / Redo ----

    fun addStroke(stroke: Stroke, visualScale: Float = 1f) {
        val curPage = _uiState.value.currentPage
        if (curPage != null &&
            _uiState.value.preferences.scratchToEraseEnabled &&
            !stroke.isShapeSnapped &&
            stroke.penType != PenType.HIGHLIGHTER &&
            com.usefulnote.app.engine.ShapeRecognizer.isScratchOutGesture(stroke.points, visualScale)
        ) {
            val scribbleBounds = stroke.bounds()?.expanded(4f)
            if (scribbleBounds != null) {
                val hitIds = curPage.strokes.filter { existing ->
                    val eb = existing.bounds() ?: return@filter false
                    val overlapsBox = eb.left <= scribbleBounds.right && eb.right >= scribbleBounds.left &&
                        eb.top <= scribbleBounds.bottom && eb.bottom >= scribbleBounds.top
                    if (!overlapsBox) return@filter false
                    existing.points.any { pt -> scribbleBounds.contains(pt.x, pt.y) }
                }.mapTo(HashSet()) { it.id }

                if (hitIds.isNotEmpty()) {
                    mutateCurrentPage("スクラッチ消し") { page ->
                        page.copy(strokes = page.strokes.filterNot { it.id in hitIds })
                    }
                    showBanner("スクラッチ消しで${hitIds.size}本の線を消去しました")
                    return
                }
            }
        }
        mutateCurrentPage("ストローク追加") { page ->
            page.copy(strokes = page.strokes + stroke)
        }
    }

    fun addTextBox(
        text: String,
        x: Float,
        y: Float,
        fontSizePt: Float,
        colorArgb: Int,
        isVertical: Boolean = false,
        linkUrl: String? = null
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val page = _uiState.value.currentPage ?: return
        val cleanLink = linkUrl?.trim()?.takeIf { it.isNotEmpty() }
        val tb = com.usefulnote.app.model.TextBoxItem(
            text = trimmed,
            x = x.coerceIn(12f, (page.widthPt - 60f).coerceAtLeast(12f)),
            y = y.coerceIn(12f, (page.heightPt - 32f).coerceAtLeast(12f)),
            width = min(220f, (page.widthPt - x - 12f).coerceAtLeast(100f)),
            fontSizePt = fontSizePt,
            colorArgb = colorArgb,
            isVertical = isVertical,
            linkUrl = cleanLink
        )
        mutateCurrentPage("テキスト追加") { p -> p.copy(textBoxes = p.textBoxes + tb) }
        _uiState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                lassoSelection = LassoSelection(
                    textBoxIds = setOf(tb.id),
                    bounds = tb.bounds().expanded(6f)
                )
            )
        }
    }

    fun addMaskTape(rect: RectBounds, colorArgb: Int = 0xFFEF4444.toInt()) {
        val tape = com.usefulnote.app.model.MaskTapeItem(
            x = rect.left,
            y = rect.top,
            width = rect.width.coerceAtLeast(16f),
            height = rect.height.coerceAtLeast(16f),
            colorArgb = colorArgb,
            isRevealed = false
        )
        mutateCurrentPage("暗記テープ追加") { p -> p.copy(maskTapes = p.maskTapes + tape) }
    }

    fun toggleMaskTapeReveal(tapeId: String) {
        val page = _uiState.value.currentPage ?: return
        val updatedTapes = page.maskTapes.map { t ->
            if (t.id == tapeId) t.copy(isRevealed = !t.isRevealed) else t
        }
        replaceCurrentPage(page.copy(maskTapes = updatedTapes), persist = true)
    }

    fun setAllMaskTapesRevealed(revealed: Boolean) {
        val page = _uiState.value.currentPage ?: return
        if (page.maskTapes.isEmpty()) return
        val updatedTapes = page.maskTapes.map { it.copy(isRevealed = revealed) }
        replaceCurrentPage(page.copy(maskTapes = updatedTapes), persist = true)
        showBanner(if (revealed) "暗記テープをすべて表示しました" else "暗記テープをすべて隠しました")
    }

    fun eraseAt(pageX: Float, pageY: Float, radiusPt: Float, mode: EraserMode) {
        val page = _uiState.value.currentPage ?: return
        val newStrokes = mutableListOf<Stroke>()
        var changed = false

        for (stroke in page.strokes) {
            val canEraseStroke = mode != EraserMode.HIGHLIGHTER_ONLY || stroke.penType == PenType.HIGHLIGHTER
            val hitRadius = when (mode) {
                EraserMode.PARTIAL_EXACT -> (radiusPt - stroke.baseWidth * 0.45f).coerceAtLeast(radiusPt * 0.5f)
                else -> radiusPt
            }
            if (canEraseStroke && LassoEngine.doesEraserHitStroke(stroke, pageX, pageY, hitRadius)) {
                changed = true
                when (mode) {
                    EraserMode.PARTIAL_EXACT ->
                        newStrokes.addAll(LassoEngine.eraseStrokePartially(stroke, pageX, pageY, radiusPt, exactInsideOnly = true))
                    EraserMode.PARTIAL_ROUNDED ->
                        newStrokes.addAll(LassoEngine.eraseStrokePartially(stroke, pageX, pageY, radiusPt, exactInsideOnly = false))
                    EraserMode.STROKE, EraserMode.HIGHLIGHTER_ONLY -> Unit
                }
            } else {
                newStrokes.add(stroke)
            }
        }

        // Also allow erasing study mask tapes when not in HIGHLIGHTER_ONLY mode
        val newTapes = if (mode != EraserMode.HIGHLIGHTER_ONLY) {
            val filtered = page.maskTapes.filterNot { it.bounds().expanded(radiusPt * 0.5f).contains(pageX, pageY) }
            if (filtered.size != page.maskTapes.size) changed = true
            filtered
        } else {
            page.maskTapes
        }

        if (changed) {
            if (!eraseGestureRecordedUndo) {
                recordUndoSnapshot("消しゴム")
                eraseGestureRecordedUndo = true
            }
            replaceCurrentPage(page.copy(strokes = newStrokes, maskTapes = newTapes), persist = false)
        }
    }

    fun finishEraseGesture() {
        if (eraseGestureRecordedUndo) {
            eraseGestureRecordedUndo = false
            persistCurrentNotebook()
        }
        if (_uiState.value.activeTool == ActiveTool.ERASER) {
            _uiState.update { it.copy(activeTool = previousToolBeforeEraser) }
        }
    }

    fun undo() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val currentSnap = PageSnapshot(state.currentPageIndex, page.strokes, page.images, page.textBoxes, page.maskTapes)
        val prev = undoHistory.undo(currentSnap) ?: return
        applySnapshot(prev)
    }

    fun redo() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val currentSnap = PageSnapshot(state.currentPageIndex, page.strokes, page.images, page.textBoxes, page.maskTapes)
        val next = undoHistory.redo(currentSnap) ?: return
        applySnapshot(next)
    }

    private fun applySnapshot(snap: PageSnapshot) {
        val nb = _uiState.value.currentNotebook ?: return
        val idx = snap.pageIndex.coerceIn(nb.pages.indices)
        val updatedPages = nb.pages.toMutableList()
        updatedPages[idx] = updatedPages[idx].copy(
            strokes = snap.strokes,
            images = snap.images,
            textBoxes = snap.textBoxes,
            maskTapes = snap.maskTapes
        )
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = updatedPages),
                currentPageIndex = idx,
                lassoSelection = LassoSelection(),
                canUndo = undoHistory.canUndo,
                canRedo = undoHistory.canRedo
            )
        }
        persistCurrentNotebook()
    }

    private fun recordUndoSnapshot(desc: String) {
        val state = _uiState.value
        val page = state.currentPage ?: return
        undoHistory.recordBeforeChange(
            PageSnapshot(state.currentPageIndex, page.strokes, page.images, page.textBoxes, page.maskTapes, desc)
        )
    }

    private fun mutateCurrentPage(desc: String, transform: (PageData) -> PageData) {
        val page = _uiState.value.currentPage ?: return
        recordUndoSnapshot(desc)
        replaceCurrentPage(transform(page), persist = true)
    }

    private fun replaceCurrentPage(newPage: PageData, persist: Boolean) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val pages = nb.pages.toMutableList()
        if (state.currentPageIndex !in pages.indices) return
        pages[state.currentPageIndex] = newPage
        _uiState.update {
            it.copy(
                currentNotebook = nb.copy(pages = pages),
                canUndo = undoHistory.canUndo,
                canRedo = undoHistory.canRedo
            )
        }
        if (persist) persistCurrentNotebook()
    }

    private fun persistCurrentNotebook() {
        val nb = _uiState.value.currentNotebook ?: return
        viewModelScope.launch { repository.saveNotebook(nb) }
    }

    // ---- Lasso Operations ----

    fun setLassoMode(mode: com.usefulnote.app.model.LassoMode) {
        _uiState.update { it.copy(activeTool = ActiveTool.LASSO, lassoMode = mode) }
        showBanner("選択モード: ${mode.labelJa}")
    }

    fun setLassoRequireFullEnclosure(requireFull: Boolean) {
        updatePreferences(_uiState.value.preferences.copy(lassoRequireFullEnclosure = requireFull))
        showBanner(if (requireFull) "投げ縄: 全体を囲んだもののみ選択" else "投げ縄: 一部囲いでも選択")
    }

    fun completeLassoPolygon(polygon: List<Pair<Float, Float>>) {
        val page = _uiState.value.currentPage ?: return
        val requireFull = _uiState.value.preferences.lassoRequireFullEnclosure
        val selection = LassoEngine.selectInPolygon(page, polygon, requireFull)
        _uiState.update { it.copy(lassoSelection = selection) }
        if (!selection.isEmpty) {
            val count = selection.strokeIds.size + selection.imageIds.size + selection.textBoxIds.size
            if (count > 0) {
                showBanner("${count}件を選択しました（移動・拡大縮小・回転・色変更可）")
            } else {
                showBanner("範囲を選択しました（PDF/背景を含めて高画質スクショ・切り抜き貼付可）")
            }
        }
    }

    fun completeLassoRect(rect: RectBounds) {
        val page = _uiState.value.currentPage ?: return
        val requireFull = _uiState.value.preferences.lassoRequireFullEnclosure
        val selection = LassoEngine.selectInRect(page, rect, requireFull)
        _uiState.update { it.copy(lassoSelection = selection) }
        if (!selection.isEmpty) {
            val count = selection.strokeIds.size + selection.imageIds.size + selection.textBoxIds.size
            if (count > 0) {
                showBanner("${count}件を選択しました（移動・拡大縮小・回転・色変更可）")
            } else {
                showBanner("範囲を選択しました（PDF/背景を含めて高画質スクショ・切り抜き貼付可）")
            }
        }
    }

    fun moveLassoSelection(dx: Float, dy: Float) {
        val sel = _uiState.value.lassoSelection
        if (sel.isEmpty) return
        val shiftedRegion = sel.regionBounds?.let { r ->
            RectBounds(r.left + dx, r.top + dy, r.right + dx, r.bottom + dy)
        }
        if (sel.hasElements) {
            mutateCurrentPage("投げ縄移動") { page ->
                page.copy(
                    strokes = page.strokes.map { s -> if (s.id in sel.strokeIds) s.translated(dx, dy) else s },
                    images = page.images.map { img -> if (img.id in sel.imageIds) img.translated(dx, dy) else img },
                    textBoxes = page.textBoxes.map { tb -> if (tb.id in sel.textBoxIds) tb.translated(dx, dy) else tb }
                )
            }
            val page = _uiState.value.currentPage ?: return
            val newBounds = LassoEngine.computeSelectionBounds(page, sel.strokeIds, sel.imageIds, sel.textBoxIds)
            _uiState.update { it.copy(lassoSelection = sel.copy(bounds = newBounds, regionBounds = shiftedRegion)) }
        } else if (shiftedRegion != null) {
            _uiState.update { it.copy(lassoSelection = sel.copy(bounds = shiftedRegion, regionBounds = shiftedRegion)) }
        }
    }

    fun scaleLassoSelection(pivotX: Float, pivotY: Float, scale: Float) {
        val page = _uiState.value.currentPage
        val sel = _uiState.value.lassoSelection
        val rectOnly = page != null &&
            sel.imageIds.isEmpty() &&
            sel.textBoxIds.isEmpty() &&
            sel.strokeIds.isNotEmpty() &&
            page.strokes.filter { it.id in sel.strokeIds }.all { it.isRectangleStroke() }
        scaleLassoSelectionXY(pivotX, pivotY, scale, scale, preserveStrokeWidth = rectOnly)
    }

    fun scaleLassoSelectionXY(
        pivotX: Float,
        pivotY: Float,
        scaleX: Float,
        scaleY: Float,
        preserveStrokeWidth: Boolean
    ) {
        val sel = _uiState.value.lassoSelection
        if (sel.isEmpty) return
        val sx = scaleX.coerceIn(0.15f, 6.0f)
        val sy = scaleY.coerceIn(0.15f, 6.0f)
        if (kotlin.math.abs(sx - 1f) < 0.01f && kotlin.math.abs(sy - 1f) < 0.01f) return
        val scaledRegion = sel.regionBounds?.let { r ->
            RectBounds(
                left = pivotX + (r.left - pivotX) * sx,
                top = pivotY + (r.top - pivotY) * sy,
                right = pivotX + (r.right - pivotX) * sx,
                bottom = pivotY + (r.bottom - pivotY) * sy
            )
        }
        val uniformAvg = (sx + sy) * 0.5f
        if (sel.hasElements) {
            mutateCurrentPage("投げ縄リサイズ") { page ->
                page.copy(
                    strokes = page.strokes.map { s ->
                        if (s.id in sel.strokeIds) s.scaledXY(pivotX, pivotY, sx, sy, preserveStrokeWidth) else s
                    },
                    images = page.images.map { img ->
                        if (img.id in sel.imageIds) img.scaled(pivotX, pivotY, uniformAvg) else img
                    },
                    textBoxes = page.textBoxes.map { tb ->
                        if (tb.id in sel.textBoxIds) tb.scaled(pivotX, pivotY, uniformAvg) else tb
                    }
                )
            }
            val page = _uiState.value.currentPage ?: return
            val newBounds = LassoEngine.computeSelectionBounds(page, sel.strokeIds, sel.imageIds, sel.textBoxIds)
            _uiState.update { it.copy(lassoSelection = sel.copy(bounds = newBounds, regionBounds = scaledRegion)) }
        } else if (scaledRegion != null) {
            _uiState.update { it.copy(lassoSelection = sel.copy(bounds = scaledRegion, regionBounds = scaledRegion)) }
        }
    }

    fun rotateLassoSelection(pivotX: Float, pivotY: Float, angleDeg: Float) {
        val sel = _uiState.value.lassoSelection
        if (!sel.hasElements || kotlin.math.abs(angleDeg) < 1f) return
        mutateCurrentPage("投げ縄回転") { page ->
            page.copy(
                strokes = page.strokes.map { s -> if (s.id in sel.strokeIds) s.rotated(pivotX, pivotY, angleDeg) else s },
                images = page.images.map { img -> if (img.id in sel.imageIds) img.rotated(pivotX, pivotY, angleDeg) else img },
                textBoxes = page.textBoxes.map { tb -> if (tb.id in sel.textBoxIds) tb.rotated(pivotX, pivotY, angleDeg) else tb }
            )
        }
        val page = _uiState.value.currentPage ?: return
        val newBounds = LassoEngine.computeSelectionBounds(page, sel.strokeIds, sel.imageIds, sel.textBoxIds)
        _uiState.update { it.copy(lassoSelection = sel.copy(bounds = newBounds)) }
    }

    fun recolorLassoSelection(colorArgb: Int) {
        val sel = _uiState.value.lassoSelection
        if (sel.strokeIds.isEmpty() && sel.textBoxIds.isEmpty()) return
        mutateCurrentPage("色変更") { page ->
            page.copy(
                strokes = page.strokes.map { s -> if (s.id in sel.strokeIds) s.copy(colorArgb = colorArgb) else s },
                textBoxes = page.textBoxes.map { tb -> if (tb.id in sel.textBoxIds) tb.copy(colorArgb = colorArgb) else tb }
            )
        }
        showBanner("選択中の色を変更しました")
    }

    fun restyleLassoSelectionWidth(newWidthPt: Float) {
        val sel = _uiState.value.lassoSelection
        if (sel.strokeIds.isEmpty()) return
        val targetW = newWidthPt.coerceIn(0.5f, 36f)
        mutateCurrentPage("線の太さ変更") { page ->
            page.copy(
                strokes = page.strokes.map { s ->
                    if (s.id in sel.strokeIds) {
                        val ratio = targetW / s.baseWidth.coerceAtLeast(0.5f)
                        s.copy(
                            baseWidth = targetW,
                            points = s.points.map { p ->
                                p.copy(width = (p.width * ratio).coerceIn(0.4f, 48f))
                            }
                        )
                    } else {
                        s
                    }
                }
            )
        }
        showBanner("線の太さを ${"%.1f".format(targetW)} pt に変更しました")
    }

    /**
     * Captures the lassoed region (including PDF diagrams/text + ink) at ultra-HD and pastes it
     * right onto the current page as a movable/resizable image!
     */
    fun cropSelectionAndPasteAsImage() {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = state.currentPage ?: return
        val sel = state.lassoSelection
        val cropBounds = sel.screenshotBounds ?: return

        viewModelScope.launch {
            val pdfFn = page.pdfFileName
            val pdfIdx = page.pdfPageIndex
            val pdfCropRenderer: ((RectBounds, Int, Int) -> Bitmap?)? =
                if (pdfFn != null && pdfIdx != null) {
                    { rect, w, h -> pdfImporter.renderPdfCropSync(nb.id, pdfFn, pdfIdx, rect, w, h) }
                } else {
                    null
                }
            val bmp = LassoEngine.captureSelectionBitmap(
                page = page,
                selection = sel,
                pdfBackground = null,
                imageProvider = { repository.getImageBitmapSync(nb.id, it) },
                includePaperBackground = true,
                scaleFactor = null,
                pdfCropRenderer = pdfCropRenderer
            )
            if (bmp == null) {
                showBanner("切り抜きに失敗しました")
                return@launch
            }
            val fileName = repository.saveImageBitmap(nb.id, bmp)
            val pasted = PastedImage(
                fileName = fileName,
                x = (cropBounds.left + 16f).coerceIn(0f, max(0f, page.widthPt - cropBounds.width)),
                y = (cropBounds.top + 16f).coerceIn(0f, max(0f, page.heightPt - cropBounds.height)),
                width = cropBounds.width.coerceAtLeast(24f),
                height = cropBounds.height.coerceAtLeast(24f)
            )
            mutateCurrentPage("切り抜き貼付") { p -> p.copy(images = p.images + pasted) }
            _uiState.update {
                it.copy(
                    activeTool = ActiveTool.LASSO,
                    lassoSelection = LassoSelection(
                        imageIds = setOf(pasted.id),
                        bounds = pasted.bounds().expanded(6f)
                    )
                )
            }
            showBanner("切り抜いた画像をノートに貼り付けました")
        }
    }

    fun scaleLassoSelectionByFactor(factor: Float) {
        val bounds = _uiState.value.lassoSelection.bounds ?: return
        scaleLassoSelection(bounds.centerX, bounds.centerY, factor)
    }

    fun duplicateLassoSelection() {
        val sel = _uiState.value.lassoSelection
        if (!sel.hasElements) return
        val newStrokeIds = mutableSetOf<String>()
        val newImageIds = mutableSetOf<String>()
        val newTextIds = mutableSetOf<String>()
        val remappedGroups = mutableMapOf<String, String>()
        fun remapGroup(gid: String?): String? = gid?.let { remappedGroups.getOrPut(it) { UUID.randomUUID().toString() } }

        mutateCurrentPage("複製") { page ->
            val clonedStrokes = page.strokes.filter { it.id in sel.strokeIds }.map { s ->
                val nid = UUID.randomUUID().toString()
                newStrokeIds.add(nid)
                s.copy(id = nid, groupId = remapGroup(s.groupId)).translated(18f, 18f)
            }
            val clonedImages = page.images.filter { it.id in sel.imageIds }.map { img ->
                val nid = UUID.randomUUID().toString()
                newImageIds.add(nid)
                img.copy(id = nid, groupId = remapGroup(img.groupId)).translated(18f, 18f)
            }
            val clonedTexts = page.textBoxes.filter { it.id in sel.textBoxIds }.map { tb ->
                val nid = UUID.randomUUID().toString()
                newTextIds.add(nid)
                tb.copy(id = nid, groupId = remapGroup(tb.groupId)).translated(18f, 18f)
            }
            page.copy(
                strokes = page.strokes + clonedStrokes,
                images = page.images + clonedImages,
                textBoxes = page.textBoxes + clonedTexts
            )
        }
        val page = _uiState.value.currentPage ?: return
        val newBounds = LassoEngine.computeSelectionBounds(page, newStrokeIds, newImageIds, newTextIds)
        _uiState.update { it.copy(lassoSelection = LassoSelection(newStrokeIds, newImageIds, newTextIds, newBounds)) }
    }

    fun groupLassoSelection() {
        val sel = _uiState.value.lassoSelection
        val total = sel.strokeIds.size + sel.imageIds.size + sel.textBoxIds.size
        if (total < 2) {
            showBanner("グループ化するには2つ以上の要素を選択してください")
            return
        }
        val newGroupId = UUID.randomUUID().toString()
        mutateCurrentPage("グループ化") { page ->
            page.copy(
                strokes = page.strokes.map { if (it.id in sel.strokeIds) it.copy(groupId = newGroupId) else it },
                images = page.images.map { if (it.id in sel.imageIds) it.copy(groupId = newGroupId) else it },
                textBoxes = page.textBoxes.map { if (it.id in sel.textBoxIds) it.copy(groupId = newGroupId) else it }
            )
        }
        showBanner("${total}個の要素をグループ化しました")
    }

    fun ungroupLassoSelection() {
        val sel = _uiState.value.lassoSelection
        if (!sel.hasElements) return
        mutateCurrentPage("グループ解除") { page ->
            page.copy(
                strokes = page.strokes.map { if (it.id in sel.strokeIds) it.copy(groupId = null) else it },
                images = page.images.map { if (it.id in sel.imageIds) it.copy(groupId = null) else it },
                textBoxes = page.textBoxes.map { if (it.id in sel.textBoxIds) it.copy(groupId = null) else it }
            )
        }
        showBanner("グループ化を解除しました")
    }

    fun cropSelectedImage(
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = state.currentPage ?: return
        val imgId = state.lassoSelection.imageIds.singleOrNull() ?: return
        val img = page.images.firstOrNull { it.id == imgId } ?: return

        val lf = leftFrac.coerceIn(0f, 0.95f)
        val tf = topFrac.coerceIn(0f, 0.95f)
        val rf = rightFrac.coerceIn((lf + 0.05f).coerceAtMost(1f), 1f)
        val bf = bottomFrac.coerceIn((tf + 0.05f).coerceAtMost(1f), 1f)

        viewModelScope.launch {
            val src = repository.getImageBitmapSync(nb.id, img.fileName)
            if (src == null) {
                showBanner("画像データの読み込みに失敗しました")
                return@launch
            }
            val pxL = (src.width * lf).toInt().coerceIn(0, (src.width - 2).coerceAtLeast(0))
            val pxT = (src.height * tf).toInt().coerceIn(0, (src.height - 2).coerceAtLeast(0))
            val pxW = (src.width * (rf - lf)).toInt().coerceIn(2, src.width - pxL)
            val pxH = (src.height * (bf - tf)).toInt().coerceIn(2, src.height - pxT)

            val cropped = runCatching { Bitmap.createBitmap(src, pxL, pxT, pxW, pxH) }.getOrNull()
            if (cropped == null) {
                showBanner("画像のトリミングに失敗しました")
                return@launch
            }
            val newFileName = repository.saveImageBitmap(nb.id, cropped)
            val updatedImg = img.copy(
                fileName = newFileName,
                x = img.x + img.width * lf,
                y = img.y + img.height * tf,
                width = (img.width * (rf - lf)).coerceAtLeast(20f),
                height = (img.height * (bf - tf)).coerceAtLeast(20f)
            )
            mutateCurrentPage("画像をトリミング") { p ->
                p.copy(images = p.images.map { if (it.id == img.id) updatedImg else it })
            }
            _uiState.update {
                it.copy(
                    lassoSelection = LassoSelection(
                        imageIds = setOf(updatedImg.id),
                        bounds = updatedImg.bounds().expanded(6f)
                    )
                )
            }
            showBanner("画像をトリミングしました")
        }
    }

    fun selectImageById(imageId: String) {
        val page = _uiState.value.currentPage ?: return
        val img = page.images.firstOrNull { it.id == imageId } ?: return
        val strokeIds = mutableSetOf<String>()
        val imageIds = mutableSetOf(img.id)
        val textBoxIds = mutableSetOf<String>()
        img.groupId?.let { gid ->
            page.strokes.filter { it.groupId == gid }.forEach { strokeIds.add(it.id) }
            page.images.filter { it.groupId == gid }.forEach { imageIds.add(it.id) }
            page.textBoxes.filter { it.groupId == gid }.forEach { textBoxIds.add(it.id) }
        }
        val bounds = LassoEngine.computeSelectionBounds(page, strokeIds, imageIds, textBoxIds)
        _uiState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                lassoSelection = LassoSelection(strokeIds, imageIds, textBoxIds, bounds)
            )
        }
    }

    fun selectTextBoxById(textBoxId: String) {
        val page = _uiState.value.currentPage ?: return
        val tb = page.textBoxes.firstOrNull { it.id == textBoxId } ?: return
        val strokeIds = mutableSetOf<String>()
        val imageIds = mutableSetOf<String>()
        val textBoxIds = mutableSetOf(tb.id)
        tb.groupId?.let { gid ->
            page.strokes.filter { it.groupId == gid }.forEach { strokeIds.add(it.id) }
            page.images.filter { it.groupId == gid }.forEach { imageIds.add(it.id) }
            page.textBoxes.filter { it.groupId == gid }.forEach { textBoxIds.add(it.id) }
        }
        val bounds = LassoEngine.computeSelectionBounds(page, strokeIds, imageIds, textBoxIds)
        _uiState.update {
            it.copy(
                lassoSelection = LassoSelection(strokeIds, imageIds, textBoxIds, bounds)
            )
        }
    }

    fun reorderSelectionLayer(action: com.usefulnote.app.model.LayerOrderAction) {
        val sel = _uiState.value.lassoSelection
        if (sel.imageIds.isEmpty() && sel.textBoxIds.isEmpty()) return
        reorderLayer(sel.imageIds, sel.textBoxIds, action)
    }

    fun reorderTextBoxLayer(textBoxId: String, action: com.usefulnote.app.model.LayerOrderAction) {
        reorderLayer(emptySet(), setOf(textBoxId), action)
    }

    private fun reorderLayer(
        imageIds: Set<String>,
        textBoxIds: Set<String>,
        action: com.usefulnote.app.model.LayerOrderAction
    ) {
        val page = _uiState.value.currentPage ?: return
        val allZ = page.images.map { it.zIndex } + page.textBoxes.map { it.zIndex }
        val maxZ = (allZ.maxOrNull() ?: 0).coerceAtLeast(0)
        val minZ = (allZ.minOrNull() ?: 0).coerceAtMost(0)

        mutateCurrentPage(action.labelJa) { p ->
            fun nextZ(cur: Int): Int = when (action) {
                com.usefulnote.app.model.LayerOrderAction.BRING_TO_FRONT -> maxZ + 1
                com.usefulnote.app.model.LayerOrderAction.SEND_TO_BACK -> minZ - 1
                com.usefulnote.app.model.LayerOrderAction.BRING_FORWARD -> cur + 1
                com.usefulnote.app.model.LayerOrderAction.SEND_BACKWARD -> cur - 1
            }
            p.copy(
                images = p.images.map { img ->
                    if (img.id in imageIds) img.copy(zIndex = nextZ(img.zIndex)) else img
                },
                textBoxes = p.textBoxes.map { tb ->
                    if (tb.id in textBoxIds) tb.copy(zIndex = nextZ(tb.zIndex)) else tb
                }
            )
        }
        showBanner("レイヤーを${action.labelJa}移動しました")
    }

    // ---- Stickers (Handwriting + Text) ----

    fun saveSelectionAsSticker(name: String, category: String = "マイステッカー") {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val sel = state.lassoSelection
        val selectedStrokes = page.strokes.filter { it.id in sel.strokeIds }
        val selectedTexts = page.textBoxes.filter { it.id in sel.textBoxIds }
        if (selectedStrokes.isEmpty() && selectedTexts.isEmpty()) {
            showBanner("手書きまたはテキストを選択してください")
            return
        }
        val bounds = LassoEngine.computeSelectionBounds(page, sel.strokeIds, emptySet(), sel.textBoxIds)
            ?: return
        val pad = 4f
        val ox = bounds.left - pad
        val oy = bounds.top - pad
        val normStrokes = selectedStrokes.map { s ->
            s.copy(id = UUID.randomUUID().toString(), groupId = null).translated(-ox, -oy)
        }
        val normTexts = selectedTexts.map { tb ->
            tb.copy(id = UUID.randomUUID().toString(), groupId = null).translated(-ox, -oy)
        }
        val sticker = com.usefulnote.app.model.StickerItem(
            name = name.trim().ifEmpty { "ステッカー" },
            category = category.trim().ifEmpty { "マイステッカー" },
            widthPt = (bounds.width + pad * 2f).coerceAtLeast(24f),
            heightPt = (bounds.height + pad * 2f).coerceAtLeast(24f),
            strokes = normStrokes,
            textBoxes = normTexts
        )
        val updated = listOf(sticker) + state.stickers
        _uiState.update { it.copy(stickers = updated) }
        viewModelScope.launch { repository.saveStickers(updated) }
        showBanner("ステッカー「${sticker.name}」を登録しました")
    }

    fun createTextSticker(
        name: String,
        text: String,
        fontSizePt: Float,
        colorArgb: Int,
        isVertical: Boolean,
        category: String = "マイステッカー"
    ) {
        val trimmedText = text.trim()
        if (trimmedText.isEmpty()) return
        val tb = com.usefulnote.app.model.TextBoxItem(
            text = trimmedText,
            x = 4f,
            y = 4f,
            width = 180f,
            fontSizePt = fontSizePt,
            colorArgb = colorArgb,
            isVertical = isVertical
        )
        val b = tb.tightTextBounds()
        val sticker = com.usefulnote.app.model.StickerItem(
            name = name.trim().ifEmpty { trimmedText.take(10) },
            category = category.trim().ifEmpty { "マイステッカー" },
            widthPt = (b.width + 8f).coerceAtLeast(28f),
            heightPt = (b.height + 8f).coerceAtLeast(28f),
            textBoxes = listOf(tb)
        )
        val updated = listOf(sticker) + _uiState.value.stickers
        _uiState.update { it.copy(stickers = updated) }
        viewModelScope.launch { repository.saveStickers(updated) }
        showBanner("テキストステッカー「${sticker.name}」を作成しました")
    }

    fun deleteSticker(stickerId: String) {
        val updated = _uiState.value.stickers.filterNot { it.id == stickerId }
        _uiState.update { it.copy(stickers = updated) }
        viewModelScope.launch { repository.saveStickers(updated) }
        showBanner("ステッカーを削除しました")
    }

    fun insertStickerToPage(sticker: com.usefulnote.app.model.StickerItem) {
        val page = _uiState.value.currentPage ?: return
        val targetX = ((page.widthPt - sticker.widthPt) * 0.5f).coerceAtLeast(16f)
        val targetY = ((page.heightPt - sticker.heightPt) * 0.38f).coerceAtLeast(24f)
        val totalElems = sticker.strokes.size + sticker.textBoxes.size
        val sharedGroupId = if (totalElems >= 2) UUID.randomUUID().toString() else null

        val newStrokeIds = mutableSetOf<String>()
        val newTextIds = mutableSetOf<String>()

        mutateCurrentPage("ステッカー配置: ${sticker.name}") { p ->
            val placedStrokes = sticker.strokes.map { s ->
                val nid = UUID.randomUUID().toString()
                newStrokeIds.add(nid)
                s.copy(id = nid, groupId = sharedGroupId).translated(targetX, targetY)
            }
            val placedTexts = sticker.textBoxes.map { tb ->
                val nid = UUID.randomUUID().toString()
                newTextIds.add(nid)
                tb.copy(id = nid, groupId = sharedGroupId).translated(targetX, targetY)
            }
            p.copy(
                strokes = p.strokes + placedStrokes,
                textBoxes = p.textBoxes + placedTexts
            )
        }
        val updatedPage = _uiState.value.currentPage ?: return
        val bounds = LassoEngine.computeSelectionBounds(updatedPage, newStrokeIds, emptySet(), newTextIds)
        _uiState.update {
            it.copy(
                activeTool = ActiveTool.LASSO,
                lassoSelection = LassoSelection(
                    strokeIds = newStrokeIds,
                    textBoxIds = newTextIds,
                    bounds = bounds
                )
            )
        }
        showBanner("ステッカー「${sticker.name}」を配置しました")
    }

    // ---- Smart Paste (Auto-link selected text & URL Title Card) ----

    fun smartPasteFromClipboard() {
        val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        if (clip == null || clip.itemCount == 0) {
            showBanner("クリップボードが空です")
            return
        }
        val rawText = clip.getItemAt(0).coerceToText(getApplication())?.toString()?.trim().orEmpty()
        if (rawText.isEmpty()) {
            if (!pasteImageFromClipboard()) {
                showBanner("クリップボードに貼り付け可能なデータがありません")
            }
            return
        }

        val urlMatch = Regex("""^https?://[^\s]+$""", RegexOption.IGNORE_CASE).matches(rawText)
        val sel = _uiState.value.lassoSelection

        if (urlMatch && sel.textBoxIds.isNotEmpty()) {
            // Smart Auto-Link: attach URL as hyperlink without overwriting the selected text!
            mutateCurrentPage("自動ハイパーリンク化") { page ->
                page.copy(
                    textBoxes = page.textBoxes.map { tb ->
                        if (tb.id in sel.textBoxIds) tb.copy(linkUrl = rawText) else tb
                    }
                )
            }
            showBanner("選択中のテキストにURLリンクを設定しました")
            return
        }

        val page = _uiState.value.currentPage ?: return
        if (urlMatch) {
            // Standalone URL: fetch web page title asynchronously and create a Link Card!
            showBanner("ページタイトルを取得中...")
            viewModelScope.launch {
                val (title, host) = fetchUrlTitleAndHost(rawText)
                val cardW = min(240f, (page.widthPt - 32f).coerceAtLeast(160f))
                val cx = ((page.widthPt - cardW) * 0.5f).coerceAtLeast(16f)
                val cy = (page.heightPt * 0.35f).coerceAtLeast(32f)
                val card = com.usefulnote.app.model.TextBoxItem(
                    text = title,
                    x = cx,
                    y = cy,
                    width = cardW,
                    fontSizePt = 13f,
                    colorArgb = 0xFF0F172A.toInt(),
                    linkUrl = rawText,
                    isLinkCard = true,
                    linkSubtitle = host
                )
                mutateCurrentPage("URLカード貼り付け") { p ->
                    p.copy(textBoxes = p.textBoxes + card)
                }
                _uiState.update {
                    it.copy(
                        activeTool = ActiveTool.LASSO,
                        lassoSelection = LassoSelection(
                            textBoxIds = setOf(card.id),
                            bounds = card.bounds().expanded(6f)
                        )
                    )
                }
                showBanner("リンクカード「$title」を貼り付けました")
            }
        } else {
            // Regular plain text paste
            val cx = (page.widthPt * 0.2f).coerceAtLeast(24f)
            val cy = (page.heightPt * 0.3f).coerceAtLeast(36f)
            addTextBox(rawText, cx, cy, 14f, _uiState.value.penSettings.colorArgb)
            showBanner("テキストを貼り付けました")
        }
    }

    private suspend fun fetchUrlTitleAndHost(urlStr: String): Pair<String, String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val host = runCatching { Uri.parse(urlStr).host.orEmpty().removePrefix("www.") }.getOrDefault("")
            val fallbackTitle = host.ifBlank { urlStr.take(40) }
            val fetched = runCatching {
                val conn = (java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 3000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 UfulNote")
                }
                try {
                    val stream = conn.inputStream
                    val buf = ByteArray(32768)
                    var total = 0
                    while (total < buf.size) {
                        val n = stream.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    val html = String(buf, 0, total, Charsets.UTF_8)
                    val m = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(html)
                    m?.groupValues?.getOrNull(1)
                        ?.replace(Regex("""\s+"""), " ")
                        ?.replace("&amp;", "&")
                        ?.replace("&lt;", "<")
                        ?.replace("&gt;", ">")
                        ?.replace("&quot;", "\"")
                        ?.replace("&#39;", "'")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            (fetched ?: fallbackTitle) to host.ifBlank { urlStr }
        }

    fun deleteLassoSelection() {
        val sel = _uiState.value.lassoSelection
        if (!sel.hasElements) return
        mutateCurrentPage("選択削除") { page ->
            page.copy(
                strokes = page.strokes.filterNot { it.id in sel.strokeIds },
                images = page.images.filterNot { it.id in sel.imageIds },
                textBoxes = page.textBoxes.filterNot { it.id in sel.textBoxIds }
            )
        }
        _uiState.update { it.copy(lassoSelection = LassoSelection()) }
    }

    fun clearLassoSelection() {
        _uiState.update { it.copy(lassoSelection = LassoSelection()) }
    }

    // ---- Image Paste / Insert ----

    fun insertImageFromUri(uri: Uri) {
        val nb = _uiState.value.currentNotebook ?: return
        val page = _uiState.value.currentPage ?: return
        viewModelScope.launch {
            val imported = repository.importImageFromUri(nb.id, uri)
            if (imported == null) {
                showBanner("画像を読み込めませんでした")
                return@launch
            }
            val (fileName, bmp) = imported
            val maxW = page.widthPt * 0.55f
            val aspect = bmp.height.toFloat() / max(1, bmp.width).toFloat()
            val w = min(maxW, bmp.width.toFloat().coerceAtLeast(120f))
            val h = (w * aspect).coerceAtMost(page.heightPt * 0.55f)
            val pasted = PastedImage(
                fileName = fileName,
                x = (page.widthPt - w) * 0.5f,
                y = (page.heightPt - h) * 0.3f,
                width = w,
                height = h
            )
            mutateCurrentPage("画像貼付") { p -> p.copy(images = p.images + pasted) }
            // Auto-select pasted image with Lasso so user can immediately drag it into place!
            _uiState.update {
                it.copy(
                    activeTool = ActiveTool.LASSO,
                    lassoSelection = LassoSelection(
                        imageIds = setOf(pasted.id),
                        bounds = pasted.bounds().expanded(6f)
                    )
                )
            }
            showBanner("画像を貼り付けました（ドラッグで移動できます）")
        }
    }

    fun pasteImageFromClipboard(): Boolean {
        val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return false
        for (i in 0 until clip.itemCount) {
            val uri = clip.getItemAt(i).uri
            if (uri != null) {
                insertImageFromUri(uri)
                return true
            }
        }
        return false
    }

    // ---- Zoom Writing Box ----

    fun toggleZoomBox() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val nextVisible = !state.isZoomBoxVisible
        val rect = computeZoomRectForPreset(
            pageWidth = page.widthPt,
            pageHeight = page.heightPt,
            preset = state.zoomBoxScalePreset,
            left = state.zoomBoxTargetRect.left,
            top = state.zoomBoxTargetRect.top
        )
        _uiState.update {
            it.copy(
                isZoomBoxVisible = nextVisible,
                zoomBoxTargetRect = rect
            )
        }
    }

    fun toggleZoomBoxAutoAdvance() {
        _uiState.update { it.copy(zoomBoxAutoAdvance = !it.zoomBoxAutoAdvance) }
    }

    fun cycleZoomBoxScale() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val nextPreset = (state.zoomBoxScalePreset + 1) % 4
        val rect = computeZoomRectForPreset(
            pageWidth = page.widthPt,
            pageHeight = page.heightPt,
            preset = nextPreset,
            left = state.zoomBoxTargetRect.left,
            top = state.zoomBoxTargetRect.top
        )
        _uiState.update { it.copy(zoomBoxScalePreset = nextPreset, zoomBoxTargetRect = rect) }
    }

    fun updateZoomBoxTarget(rect: RectBounds) {
        _uiState.update { it.copy(zoomBoxTargetRect = rect) }
    }

    fun stepZoomBoxRight() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val zr = state.zoomBoxTargetRect
        val step = zr.width * 0.65f
        val margin = 16f
        if (zr.right + step * 0.35f <= page.widthPt - margin) {
            val newLeft = (zr.left + step).coerceAtMost(page.widthPt - zr.width)
            _uiState.update { it.copy(zoomBoxTargetRect = RectBounds(newLeft, zr.top, newLeft + zr.width, zr.bottom)) }
        } else {
            stepZoomBoxNewLine()
        }
    }

    fun stepZoomBoxLeft() {
        val state = _uiState.value
        val zr = state.zoomBoxTargetRect
        val step = zr.width * 0.65f
        val newLeft = (zr.left - step).coerceAtLeast(12f)
        _uiState.update { it.copy(zoomBoxTargetRect = RectBounds(newLeft, zr.top, newLeft + zr.width, zr.bottom)) }
    }

    fun stepZoomBoxNewLine() {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val zr = state.zoomBoxTargetRect
        val lineStep = (zr.height * 0.78f).coerceAtLeast(18f)
        val newTop = (zr.top + lineStep).coerceAtMost(max(0f, page.heightPt - zr.height))
        val newLeft = 24f
        _uiState.update {
            it.copy(zoomBoxTargetRect = RectBounds(newLeft, newTop, newLeft + zr.width, newTop + zr.height))
        }
    }

    private fun computeZoomRectForPreset(
        pageWidth: Float,
        pageHeight: Float,
        preset: Int,
        left: Float,
        top: Float
    ): RectBounds {
        // High-magnification target slices (approx 4x, 6x, 8x, 10x on a smartphone screen)
        val w = when (preset) {
            0 -> min(pageWidth * 0.25f, 132f) // 4x
            1 -> min(pageWidth * 0.17f, 92f)  // 6x (default)
            2 -> min(pageWidth * 0.125f, 68f) // 8x
            else -> min(pageWidth * 0.095f, 52f) // 10x
        }.coerceAtLeast(36f)
        // Match the wide ZoomBoxCanvasView aspect ratio (~2.0:1) so it fills edge-to-edge
        val h = (w * 0.50f).coerceAtLeast(22f)
        val clampedL = left.coerceIn(0f, max(0f, pageWidth - w))
        val clampedT = top.coerceIn(0f, max(0f, pageHeight - h))
        return RectBounds(clampedL, clampedT, clampedL + w, clampedT + h)
    }

    // ---- Export ----

    fun exportNote(
        format: ExportFormat,
        scope: ExportScope,
        action: ExportAction,
        includePaperBackground: Boolean,
        includeAnnotations: Boolean = true,
        packAsZip: Boolean = false,
        selectedPageIndices: Set<Int> = emptySet(),
        customFileName: String? = null,
        pdfFlattened: Boolean = true,
        includeSearchableOcr: Boolean = true,
        onResult: (ExportResult) -> Unit
    ) {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val result = exportManager.export(
                notebook = nb,
                currentPageIndex = state.currentPageIndex,
                format = format,
                scope = scope,
                action = action,
                lassoSelection = if (scope == ExportScope.LASSO_SELECTION) state.lassoSelection else null,
                selectedPageIndices = selectedPageIndices,
                includePaperBackground = includePaperBackground,
                includeAnnotations = includeAnnotations,
                packAsZip = packAsZip,
                customFileName = customFileName,
                pdfFlattened = pdfFlattened,
                includeSearchableOcr = includeSearchableOcr
            )
            _uiState.update { it.copy(isExporting = false) }
            showBanner(result.message)
            onResult(result)
        }
    }

    // ---- Batch Page Operations (Sidebar Multi-Select) ----

    fun duplicatePages(indices: Set<Int>) {
        val nb = _uiState.value.currentNotebook ?: return
        val sorted = indices.filter { it in nb.pages.indices }.sorted()
        if (sorted.isEmpty()) return
        val copies = sorted.map { idx ->
            val src = nb.pages[idx]
            src.copy(
                id = UUID.randomUUID().toString(),
                strokes = src.strokes.map { it.copy(id = UUID.randomUUID().toString()) },
                images = src.images.map { it.copy(id = UUID.randomUUID().toString()) },
                textBoxes = src.textBoxes.map { it.copy(id = UUID.randomUUID().toString()) },
                maskTapes = src.maskTapes.map { it.copy(id = UUID.randomUUID().toString()) }
            )
        }
        val insertAt = (sorted.last() + 1).coerceAtMost(nb.pages.size)
        val newPages = nb.pages.toMutableList().apply { addAll(insertAt, copies) }
        val updated = nb.copy(pages = newPages, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(currentNotebook = updated, currentPageIndex = insertAt) }
        loadCurrentPagePdfBitmap()
        viewModelScope.launch {
            repository.saveNotebook(updated)
            refreshNotebooks()
        }
        showBanner("${copies.size}ページをコピーしました")
    }

    fun rotatePages90(indices: Set<Int>) {
        val nb = _uiState.value.currentNotebook ?: return
        val valid = indices.filter { it in nb.pages.indices }.toSet()
        if (valid.isEmpty()) return
        val newPages = nb.pages.mapIndexed { idx, p ->
            if (idx in valid) p.rotated90Clockwise() else p
        }
        val updated = nb.copy(pages = newPages, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(currentNotebook = updated) }
        viewModelScope.launch {
            repository.saveNotebook(updated)
            refreshNotebooks()
        }
        showBanner("${valid.size}ページを90°回転しました")
    }

    fun deletePages(indices: Set<Int>) {
        val nb = _uiState.value.currentNotebook ?: return
        val valid = indices.filter { it in nb.pages.indices }.toSet()
        if (valid.isEmpty()) return
        if (valid.size >= nb.pages.size) {
            showBanner("最低1ページは残す必要があります")
            return
        }
        val newPages = nb.pages.filterIndexed { idx, _ -> idx !in valid }
        val newCurIdx = _uiState.value.currentPageIndex.coerceIn(0, newPages.lastIndex)
        val updated = nb.copy(pages = newPages, updatedAt = System.currentTimeMillis())
        undoHistory.clear()
        _uiState.update {
            it.copy(
                currentNotebook = updated,
                currentPageIndex = newCurIdx,
                currentPdfBitmap = null,
                lassoSelection = LassoSelection(),
                canUndo = false,
                canRedo = false
            )
        }
        loadCurrentPagePdfBitmap()
        viewModelScope.launch {
            repository.saveNotebook(updated)
            refreshNotebooks()
        }
        showBanner("${valid.size}ページを削除しました")
    }

    fun clearCurrentPage() {
        val page = _uiState.value.currentPage ?: return
        if (page.strokes.isEmpty() && page.images.isEmpty() && page.textBoxes.isEmpty() && page.maskTapes.isEmpty()) {
            showBanner("クリアする内容がありません")
            return
        }
        mutateCurrentPage("ページクリア") { p ->
            p.copy(
                strokes = emptyList(),
                images = emptyList(),
                textBoxes = emptyList(),
                maskTapes = emptyList()
            )
        }
        _uiState.update { it.copy(lassoSelection = LassoSelection()) }
        showBanner("ページをクリアしました（↩で元に戻せます）")
    }

    // ---- Lifecycle Autosave, TextBox Edit/Delete, Notebook Duplicate ----

    fun saveCurrentNotebookNow() {
        persistCurrentNotebook()
    }

    fun updateTextBox(
        id: String,
        text: String,
        fontSizePt: Float,
        colorArgb: Int,
        isVertical: Boolean = false,
        linkUrl: String? = null
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            deleteTextBox(id)
            return
        }
        val cleanLink = linkUrl?.trim()?.takeIf { it.isNotEmpty() }
        mutateCurrentPage("テキスト編集") { page ->
            page.copy(
                textBoxes = page.textBoxes.map { tb ->
                    if (tb.id == id) {
                        tb.copy(
                            text = trimmed,
                            fontSizePt = fontSizePt,
                            colorArgb = colorArgb,
                            isVertical = isVertical,
                            linkUrl = cleanLink
                        )
                    } else {
                        tb
                    }
                }
            )
        }
        showBanner("テキストを更新しました")
    }

    fun saveTextBoxItem(item: com.usefulnote.app.model.TextBoxItem) {
        val trimmed = item.text.trim()
        val page = _uiState.value.currentPage ?: return
        val exists = page.textBoxes.any { it.id == item.id }
        if (trimmed.isEmpty()) {
            if (exists) deleteTextBox(item.id)
            return
        }
        val cleanLink = item.linkUrl?.trim()?.takeIf { it.isNotEmpty() }
        val normalized = item.copy(
            text = trimmed,
            x = item.x.coerceIn(12f, (page.widthPt - 60f).coerceAtLeast(12f)),
            y = item.y.coerceIn(12f, (page.heightPt - 32f).coerceAtLeast(12f)),
            width = item.width.coerceIn(100f, (page.widthPt - 24f).coerceAtLeast(100f)),
            linkUrl = cleanLink
        )
        if (exists) {
            mutateCurrentPage("テキスト編集") { p ->
                p.copy(textBoxes = p.textBoxes.map { if (it.id == normalized.id) normalized else it })
            }
        } else {
            mutateCurrentPage("テキスト追加") { p ->
                p.copy(textBoxes = p.textBoxes + normalized)
            }
        }
    }

    fun deleteTextBox(id: String) {
        mutateCurrentPage("テキスト削除") { page ->
            page.copy(textBoxes = page.textBoxes.filterNot { it.id == id })
        }
        showBanner("テキストを削除しました")
    }

    fun duplicateNotebook(id: String) {
        viewModelScope.launch {
            val copy = repository.duplicateNotebook(id)
            if (copy != null) {
                refreshNotebooks()
                showBanner("「${copy.title}」を作成しました")
            }
        }
    }

    // ---- Page Bookmarks (しおり) ----

    fun setPageBookmark(pageIndex: Int, bookmarked: Boolean, title: String = "") {
        val nb = _uiState.value.currentNotebook ?: return
        if (pageIndex !in nb.pages.indices) return
        val pages = nb.pages.toMutableList()
        pages[pageIndex] = pages[pageIndex].copy(
            isBookmarked = bookmarked,
            bookmarkTitle = if (bookmarked) title.trim() else ""
        )
        val updated = nb.copy(pages = pages, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(currentNotebook = updated) }
        viewModelScope.launch {
            repository.saveNotebook(updated)
            refreshNotebooks()
        }
        showBanner(
            if (bookmarked) {
                val label = title.trim().ifEmpty { "P.${pageIndex + 1}" }
                "しおり「$label」を追加しました"
            } else {
                "P.${pageIndex + 1} のしおりを解除しました"
            }
        )
    }

    // ---- Folders ----

    fun addFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val prefs = _uiState.value.preferences
        if (trimmed in prefs.customFolders) {
            showBanner("フォルダ「$trimmed」は既に存在します")
            return
        }
        val updated = prefs.copy(customFolders = (prefs.customFolders + trimmed).distinct().sorted())
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
        showBanner("フォルダ「$trimmed」を作成しました")
    }

    fun deleteFolder(name: String) {
        val prefs = _uiState.value.preferences
        val updatedPrefs = prefs.copy(customFolders = prefs.customFolders.filterNot { it == name })
        _uiState.update { it.copy(preferences = updatedPrefs) }
        viewModelScope.launch {
            repository.savePreferences(updatedPrefs)
            // Clear folderName from any notebooks that were inside this folder
            val all = repository.listNotebooks()
            all.filter { it.folderName == name }.forEach { nb ->
                repository.setNotebookFolder(nb.id, "")
            }
            refreshNotebooks()
        }
        showBanner("フォルダ「$name」を削除しました")
    }

    fun setFolderColor(name: String, colorArgb: Int) {
        val prefs = _uiState.value.preferences
        val updated = prefs.copy(folderColors = prefs.folderColors + (name to colorArgb))
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun renameFolder(oldName: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == oldName) return
        val prefs = _uiState.value.preferences
        val newFolders = prefs.customFolders.map { if (it == oldName) trimmed else it }.let { list ->
            if (trimmed in list) list.distinct() else list + trimmed
        }
        val newColors = prefs.folderColors.toMutableMap()
        val oldCol = newColors.remove(oldName)
        if (oldCol != null) newColors[trimmed] = oldCol
        val updatedPrefs = prefs.copy(customFolders = newFolders, folderColors = newColors)
        _uiState.update { it.copy(preferences = updatedPrefs) }
        viewModelScope.launch {
            repository.savePreferences(updatedPrefs)
            val all = repository.listNotebooks()
            for (nb in all) {
                if (nb.folderName == oldName) {
                    repository.saveNotebook(nb.copy(folderName = trimmed, updatedAt = System.currentTimeMillis()))
                }
            }
            refreshNotebooks()
        }
        showBanner("フォルダ名を「$trimmed」に変更しました")
    }

    // ---- Global Settings & Tool Order ----

    fun setHoldToSnapDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(250L, 900L)
        val updated = _uiState.value.preferences.copy(holdToSnapDelayMs = clamped)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun updateDefaultPaper(size: PaperSize, template: PaperTemplate, bg: PaperBackgroundColor) {
        val updated = _uiState.value.preferences.copy(
            defaultPaperSize = size,
            defaultPaperTemplate = template,
            defaultPaperBg = bg
        )
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun moveToolInOrder(fromIndex: Int, toIndex: Int) {
        val order = _uiState.value.preferences.normalizedToolOrder().toMutableList()
        if (fromIndex !in order.indices || toIndex !in order.indices || fromIndex == toIndex) return
        val item = order.removeAt(fromIndex)
        order.add(toIndex, item)
        val updated = _uiState.value.preferences.copy(toolOrder = order)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun toggleToolVisibility(tool: ActiveTool) {
        if (tool == ActiveTool.PEN) return
        val cur = _uiState.value.preferences.hiddenTools.toMutableSet()
        if (!cur.add(tool)) cur.remove(tool)
        val updated = _uiState.value.preferences.copy(hiddenTools = cur)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun setPageScrollDirection(direction: com.usefulnote.app.model.PageScrollDirection) {
        val updated = _uiState.value.preferences.copy(pageScrollDirection = direction)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun resetToolOrder() {
        val updated = _uiState.value.preferences.copy(
            toolOrder = ActiveTool.entries,
            hiddenTools = emptySet()
        )
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
        showBanner("ツールバー設定を初期設定に戻しました")
    }

    fun reorderNotebook(fromId: String, toId: String) {
        if (fromId == toId) return
        val nbs = _uiState.value.notebooks
        val order = _uiState.value.preferences.notebookOrder
            .filter { id -> nbs.any { it.id == id } }
            .toMutableList()
        nbs.sortedByDescending { it.updatedAt }.forEach { nb ->
            if (nb.id !in order) order.add(nb.id)
        }
        val fromIdx = order.indexOf(fromId)
        val toIdx = order.indexOf(toId)
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return
        val moved = order.removeAt(fromIdx)
        order.add(toIdx, moved)
        val updated = _uiState.value.preferences.copy(notebookOrder = order)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun reorderFolder(fromName: String, toName: String) {
        if (fromName == toName) return
        val order = _uiState.value.preferences.customFolders.toMutableList()
        _uiState.value.notebooks
            .map { it.folderName.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
            .forEach { f -> if (f !in order) order.add(f) }
        val fromIdx = order.indexOf(fromName)
        val toIdx = order.indexOf(toName)
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return
        val moved = order.removeAt(fromIdx)
        order.add(toIdx, moved)
        val updated = _uiState.value.preferences.copy(customFolders = order)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    // ---- Cloud Sync (Google Drive / OneDrive / SAF / future Web & iCloud) ----

    fun selectCloudProvider(provider: com.usefulnote.app.model.CloudSyncProvider) {
        val prefs = _uiState.value.preferences
        val updated = prefs.copy(cloudSync = prefs.cloudSync.copy(provider = provider))
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun connectCloudFolder(treeUri: Uri) {
        val contentResolver = getApplication<Application>().contentResolver
        runCatching {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val displayName = cloudSyncManager.resolveFolderDisplayName(treeUri)
        val prefs = _uiState.value.preferences
        val currentProvider = if (prefs.cloudSync.provider == com.usefulnote.app.model.CloudSyncProvider.NONE ||
            prefs.cloudSync.provider == com.usefulnote.app.model.CloudSyncProvider.ICLOUD_WEB
        ) {
            com.usefulnote.app.model.CloudSyncProvider.GOOGLE_DRIVE
        } else {
            prefs.cloudSync.provider
        }
        val updated = prefs.copy(
            cloudSync = prefs.cloudSync.copy(
                provider = currentProvider,
                folderUri = treeUri.toString(),
                folderDisplayName = displayName,
                isSingleFileSync = false
            )
        )
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch {
            repository.savePreferences(updated)
            syncCloudNow(silentIfNotConfigured = false)
        }
    }

    fun connectCloudSyncFile(fileUri: Uri) {
        val contentResolver = getApplication<Application>().contentResolver
        runCatching {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            contentResolver.takePersistableUriPermission(fileUri, flags)
        }
        val displayName = cloudSyncManager.resolveSingleFileDisplayName(fileUri)
        val prefs = _uiState.value.preferences
        val currentProvider = if (prefs.cloudSync.provider == com.usefulnote.app.model.CloudSyncProvider.NONE) {
            com.usefulnote.app.model.CloudSyncProvider.GOOGLE_DRIVE
        } else {
            prefs.cloudSync.provider
        }
        val updated = prefs.copy(
            cloudSync = prefs.cloudSync.copy(
                provider = currentProvider,
                folderUri = fileUri.toString(),
                folderDisplayName = displayName,
                isSingleFileSync = true
            )
        )
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch {
            repository.savePreferences(updated)
            syncCloudNow(silentIfNotConfigured = false)
        }
    }

    fun setCloudAutoSync(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        val updated = prefs.copy(cloudSync = prefs.cloudSync.copy(autoSyncEnabled = enabled))
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun disconnectCloudSync() {
        val prefs = _uiState.value.preferences
        val updated = prefs.copy(
            cloudSync = com.usefulnote.app.model.CloudSyncConfig()
        )
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
        showBanner("クラウド同期の連携を解除しました")
    }

    fun syncCloudNow(silentIfNotConfigured: Boolean = false) {
        val state = _uiState.value
        val uriStr = state.preferences.cloudSync.folderUri
        if (uriStr.isNullOrBlank()) {
            if (!silentIfNotConfigured) showBanner("先に同期先クラウドフォルダまたは同期ファイルを選択してください")
            return
        }
        if (state.isCloudSyncing) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCloudSyncing = true) }
            val result = if (_uiState.value.preferences.cloudSync.isSingleFileSync) {
                cloudSyncManager.syncWithSingleFileUri(
                    fileUri = Uri.parse(uriStr),
                    localFolders = _uiState.value.preferences.customFolders,
                    lastSyncedAtMap = _uiState.value.preferences.cloudSync.lastSyncedAtMap,
                    localDeletedNotebooks = _uiState.value.preferences.deletedNotebookIds
                )
            } else {
                cloudSyncManager.syncWithTreeUri(
                    treeUri = Uri.parse(uriStr),
                    localFolders = _uiState.value.preferences.customFolders,
                    lastSyncedAtMap = _uiState.value.preferences.cloudSync.lastSyncedAtMap,
                    localDeletedNotebooks = _uiState.value.preferences.deletedNotebookIds
                )
            }
            val latestPrefs = _uiState.value.preferences
            val updatedPrefs = if (result.success) {
                latestPrefs.copy(
                    customFolders = result.mergedFolders,
                    deletedNotebookIds = result.mergedDeletedNotebooks,
                    cloudSync = latestPrefs.cloudSync.copy(
                        lastSyncEpochMs = System.currentTimeMillis(),
                        lastSyncSummary = result.message.removePrefix("同期完了: "),
                        lastSyncedAtMap = result.updatedSyncedAtMap
                    )
                )
            } else {
                latestPrefs
            }
            if (result.success) {
                repository.savePreferences(updatedPrefs)
            }
            val notebooks = repository.listNotebooks()
            val validIds = notebooks.mapTo(HashSet()) { it.id }
            val refreshedCurrent = _uiState.value.currentNotebook?.let { cur ->
                notebooks.firstOrNull { it.id == cur.id }
            }
            _uiState.update {
                it.copy(
                    notebooks = notebooks,
                    currentNotebook = refreshedCurrent,
                    openTabs = it.openTabs.filter { tab -> tab.notebookId in validIds },
                    preferences = updatedPrefs,
                    isCloudSyncing = false
                )
            }
            showBanner(result.message)
        }
    }

    // ---- On-Device OCR (PDF + Handwriting Search Indexing & Lasso Handwriting-to-Text) ----

    fun recognizeCurrentNotebookAllPages() {
        val nb = _uiState.value.currentNotebook ?: return
        if (_uiState.value.isRecognizingText) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRecognizingText = true, ocrProgressLabel = "文字認識を準備中...") }
            val updatedPages = nb.pages.toMutableList()
            var recognizedCount = 0
            for (idx in updatedPages.indices) {
                _uiState.update {
                    it.copy(ocrProgressLabel = "${idx + 1} / ${updatedPages.size} ページ文字認識中...")
                }
                val page = updatedPages[idx]
                val text = textRecognizer.recognizePage(
                    notebookId = nb.id,
                    page = page,
                    pdfImporter = pdfImporter,
                    repository = repository
                )
                if (text.isNotBlank()) recognizedCount++
                updatedPages[idx] = page.copy(recognizedText = text)
            }
            val latestNb = _uiState.value.currentNotebook?.takeIf { it.id == nb.id } ?: nb
            val finalPages = latestNb.pages.mapIndexed { idx, p ->
                val ocrText = updatedPages.getOrNull(idx)?.recognizedText ?: p.recognizedText
                p.copy(recognizedText = ocrText)
            }
            val updatedNb = latestNb.copy(pages = finalPages, updatedAt = System.currentTimeMillis())
            repository.saveNotebook(updatedNb)
            val allNotebooks = repository.listNotebooks()
            _uiState.update {
                it.copy(
                    currentNotebook = if (it.currentNotebook?.id == updatedNb.id) updatedNb else it.currentNotebook,
                    notebooks = allNotebooks,
                    isRecognizingText = false,
                    ocrProgressLabel = null
                )
            }
            showBanner("文字認識完了（${recognizedCount}/${finalPages.size}ページから文字を検出）")
        }
    }

    fun recognizeAllNotebooksForSearch() {
        if (_uiState.value.isRecognizingText) return
        viewModelScope.launch {
            val list = repository.listNotebooks()
            val totalPages = list.sumOf { it.pages.size }
            if (totalPages == 0) {
                showBanner("文字認識対象のノートがありません")
                return@launch
            }
            _uiState.update { it.copy(isRecognizingText = true, ocrProgressLabel = "全ノート文字認識を開始...") }
            var processedPages = 0
            var detectedPages = 0
            for (nb in list) {
                val newPages = nb.pages.toMutableList()
                var changed = false
                for (i in newPages.indices) {
                    processedPages++
                    _uiState.update {
                        it.copy(ocrProgressLabel = "一括文字認識中 ($processedPages / $totalPages ページ)...")
                    }
                    val page = newPages[i]
                    val text = textRecognizer.recognizePage(
                        notebookId = nb.id,
                        page = page,
                        pdfImporter = pdfImporter,
                        repository = repository
                    )
                    if (text.isNotBlank()) detectedPages++
                    if (text != page.recognizedText) {
                        newPages[i] = page.copy(recognizedText = text)
                        changed = true
                    }
                }
                if (changed) {
                    repository.saveNotebook(nb.copy(pages = newPages, updatedAt = System.currentTimeMillis()))
                }
            }
            val refreshed = repository.listNotebooks()
            _uiState.update {
                it.copy(
                    notebooks = refreshed,
                    isRecognizingText = false,
                    ocrProgressLabel = null
                )
            }
            showBanner("全ノートの文字認識完了（${detectedPages}ページから文字を検出）")
        }
    }

    fun recognizeLassoToText() {
        val state = _uiState.value
        val nb = state.currentNotebook ?: return
        val page = state.currentPage ?: return
        val sel = state.lassoSelection
        if (sel.isEmpty || state.isRecognizingText) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRecognizingText = true, ocrProgressLabel = "選択範囲を文字認識中...") }
            val text = textRecognizer.recognizeLassoSelection(
                notebookId = nb.id,
                page = page,
                selection = sel,
                pdfImporter = pdfImporter,
                repository = repository
            )
            _uiState.update { it.copy(isRecognizingText = false, ocrProgressLabel = null) }
            if (text.isBlank()) {
                showBanner("選択範囲から文字を認識できませんでした")
            } else {
                _uiState.update { it.copy(pendingOcrConvertText = text) }
            }
        }
    }

    fun dismissOcrConvertDialog() {
        _uiState.update { it.copy(pendingOcrConvertText = null) }
    }

    fun applyOcrTextToPage(text: String, replaceSelection: Boolean) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            dismissOcrConvertDialog()
            return
        }
        val state = _uiState.value
        val page = state.currentPage ?: return
        val sel = state.lassoSelection
        val bounds = sel.bounds ?: sel.screenshotBounds ?: RectBounds(40f, 80f, 260f, 120f)

        val lineCount = trimmed.lines().size.coerceAtLeast(1)
        val estimatedFontPt = (bounds.height / (lineCount * 1.45f)).coerceIn(11f, 24f)
        val boxWidth = max(bounds.width, 140f).coerceAtMost((page.widthPt - bounds.left - 12f).coerceAtLeast(100f))
        val textColor = if (page.backgroundColor == PaperBackgroundColor.DARK) 0xFFF8FAFC.toInt() else 0xFF1E293B.toInt()
        val tb = com.usefulnote.app.model.TextBoxItem(
            text = trimmed,
            x = bounds.left.coerceIn(12f, (page.widthPt - 80f).coerceAtLeast(12f)),
            y = bounds.top.coerceIn(12f, (page.heightPt - 32f).coerceAtLeast(12f)),
            width = boxWidth,
            fontSizePt = estimatedFontPt,
            colorArgb = textColor
        )
        mutateCurrentPage(if (replaceSelection) "手書きをテキストに置換" else "認識テキストを配置") { p ->
            val nextStrokes = if (replaceSelection && sel.strokeIds.isNotEmpty()) {
                p.strokes.filterNot { it.id in sel.strokeIds }
            } else {
                p.strokes
            }
            p.copy(
                strokes = nextStrokes,
                textBoxes = p.textBoxes + tb
            )
        }
        _uiState.update {
            it.copy(
                pendingOcrConvertText = null,
                activeTool = ActiveTool.LASSO,
                lassoSelection = LassoSelection(
                    textBoxIds = setOf(tb.id),
                    bounds = tb.bounds().expanded(6f)
                )
            )
        }
        showBanner(if (replaceSelection) "手書きをテキストに置換しました" else "認識テキストをページに配置しました")
    }

    // ---- In-App Update (GitHub Releases) ----

    fun setGithubUpdateToken(token: String) {
        val updated = _uiState.value.preferences.copy(githubUpdateToken = token.trim())
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repository.savePreferences(updated) }
    }

    fun checkForAppUpdate(silentIfUpToDate: Boolean = false) {
        if (!com.usefulnote.app.BuildConfig.ENABLE_SELF_UPDATE) return
        if (_uiState.value.isCheckingUpdate || _uiState.value.isDownloadingUpdate) return
        val token = _uiState.value.preferences.githubUpdateToken
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true) }
            val result = updateManager.checkForUpdate(token)
            _uiState.update { it.copy(isCheckingUpdate = false, updateCheckResult = result) }
            if (!silentIfUpToDate) {
                when {
                    result.errorMessage != null -> showBanner(result.errorMessage)
                    result.hasUpdate -> showBanner("新しいバージョン v${result.latestVersionName} が利用可能です")
                    else -> showBanner("お使いのアプリ (v${result.currentVersionName}) は最新です")
                }
            }
        }
    }

    fun downloadAndInstallUpdate(onInstallIntent: (com.usefulnote.app.data.InstallIntentResult) -> Unit) {
        if (!com.usefulnote.app.BuildConfig.ENABLE_SELF_UPDATE) return
        val state = _uiState.value
        val info = state.updateCheckResult ?: return
        if (state.isDownloadingUpdate) return
        val token = state.preferences.githubUpdateToken

        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingUpdate = true, updateDownloadProgress = 0f) }
            val dl = updateManager.downloadApk(info, token) { progress ->
                _uiState.update { it.copy(updateDownloadProgress = progress) }
            }
            _uiState.update { it.copy(isDownloadingUpdate = false) }
            dl.onSuccess { apkFile ->
                val intentRes = updateManager.buildInstallIntent(apkFile)
                onInstallIntent(intentRes)
            }.onFailure { err ->
                showBanner(err.localizedMessage ?: "アップデートのダウンロードに失敗しました")
            }
        }
    }

    fun showBanner(msg: String) {
        _uiState.update { it.copy(statusBanner = msg) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    override fun onCleared() {
        super.onCleared()
        textRecognizer.close()
    }
}
