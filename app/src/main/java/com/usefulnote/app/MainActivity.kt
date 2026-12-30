package com.usefulnote.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.usefulnote.app.ui.editor.EditorScreen
import com.usefulnote.app.ui.editor.NoteAppViewModel
import com.usefulnote.app.ui.home.HomeScreen
import com.usefulnote.app.ui.settings.GlobalSettingsDialog
import com.usefulnote.app.ui.theme.UsefulNoteTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: NoteAppViewModel by viewModels()
    private val pendingWidgetFolder = mutableStateOf<String?>(null)

    override fun onStop() {
        super.onStop()
        viewModel.saveCurrentNotebookNow()
        com.usefulnote.app.widget.UsefulNoteWidgetProvider.requestRefreshAll(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val nbId = intent.getStringExtra(com.usefulnote.app.widget.UsefulNoteWidgetProvider.EXTRA_OPEN_NOTEBOOK_ID)
        val folderName = intent.getStringExtra(com.usefulnote.app.widget.UsefulNoteWidgetProvider.EXTRA_OPEN_FOLDER_NAME)
        when {
            !nbId.isNullOrBlank() -> viewModel.openNotebookById(nbId)
            !folderName.isNullOrBlank() -> {
                if (viewModel.uiState.value.currentNotebook != null) {
                    viewModel.closeNotebook()
                }
                pendingWidgetFolder.value = folderName
            }
            intent.action == Intent.ACTION_VIEW && intent.data != null -> {
                viewModel.importPdf(intent.data!!)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            var showGlobalSettings by remember { mutableStateOf(false) }
            var globalSettingsTab by remember { mutableIntStateOf(0) }
            val widgetFolderFilter by pendingWidgetFolder

            UsefulNoteTheme(
                darkTheme = state.preferences.darkMode,
                appLanguage = state.preferences.appLanguage
            ) {
                val pdfPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importPdf(uri)
                    }
                }

                val imagePickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        viewModel.insertImageFromUri(uri)
                    }
                }

                val backupExportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/zip")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportBackup(uri)
                    }
                }

                val backupRestoreLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.restoreBackup(uri)
                    }
                }

                val cloudFolderPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        viewModel.connectCloudFolder(uri)
                    }
                }

                val cloudSyncFileOpenLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.connectCloudSyncFile(uri)
                    }
                }

                val cloudSyncFileCreateLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) {
                        viewModel.connectCloudSyncFile(uri)
                    }
                }

                if (state.currentNotebook == null) {
                    HomeScreen(
                        notebooks = state.notebooks,
                        preferences = state.preferences,
                        isCloudSyncing = state.isCloudSyncing,
                        statusBanner = state.statusBanner,
                        imageProvider = { nbId, fileName ->
                            viewModel.repository.getImageBitmapSync(nbId, fileName)
                        },
                        pdfThumbnailLoader = { nbId, pdfName, pageIdx ->
                            viewModel.pdfImporter.renderPdfPage(nbId, pdfName, pageIdx, scale = 0.45f)
                        },
                        onOpenNotebook = { nb, pageIdx -> viewModel.openNotebook(nb, pageIdx) },
                        onCreateNotebook = { title, size, ori, tmpl, bg, folder, cover, coverUri ->
                            viewModel.createNotebook(title, size, ori, tmpl, bg, folder, cover, coverUri)
                        },
                        onSetNotebookCover = { id, cover, coverUri ->
                            viewModel.setNotebookCover(id, cover, coverUri)
                        },
                        onImportPdfClick = {
                            pdfPickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "image/*",
                                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                )
                            )
                        },
                        onRenameNotebook = { id, newTitle ->
                            viewModel.renameNotebook(id, newTitle)
                        },
                        onTogglePinNotebook = { id ->
                            viewModel.togglePinNotebook(id)
                        },
                        onSetNotebookFolder = { id, folder ->
                            viewModel.setNotebookFolder(id, folder)
                        },
                        onReorderNotebook = { fromId, toId -> viewModel.reorderNotebook(fromId, toId) },
                        onReorderFolder = { fromName, toName -> viewModel.reorderFolder(fromName, toName) },
                        onAddFolder = { name -> viewModel.addFolder(name) },
                        onDeleteFolder = { name -> viewModel.deleteFolder(name) },
                        onSetFolderColor = { name, argb -> viewModel.setFolderColor(name, argb) },
                        onRenameFolder = { oldName, newName -> viewModel.renameFolder(oldName, newName) },
                        onSelectHomeItemSize = { sz -> viewModel.setHomeItemSize(sz) },
                        onDuplicateNotebook = { id -> viewModel.duplicateNotebook(id) },
                        onDeleteNotebook = { id ->
                            viewModel.deleteNotebook(id)
                        },
                        onToggleDarkMode = { viewModel.toggleDarkMode() },
                        onSelectAppLanguage = { viewModel.setAppLanguage(it) },
                        onOpenGlobalSettings = { tab ->
                            globalSettingsTab = tab
                            showGlobalSettings = true
                        },
                        onSyncCloudNow = { viewModel.syncCloudNow() },
                        onExportBackupClick = {
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            backupExportLauncher.launch("UfulNote_backup_$ts.zip")
                        },
                        onRestoreBackupClick = {
                            backupRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        },
                        isRecognizingText = state.isRecognizingText,
                        ocrProgressLabel = state.ocrProgressLabel,
                        onRecognizeAllNotebooks = { viewModel.recognizeAllNotebooksForSearch() },
                        initialFolderFilter = widgetFolderFilter,
                        updateCheckResult = state.updateCheckResult,
                        isDownloadingUpdate = state.isDownloadingUpdate,
                        updateDownloadProgress = state.updateDownloadProgress,
                        onDownloadAndInstallUpdate = {
                            viewModel.downloadAndInstallUpdate { res ->
                                when (res) {
                                    is com.usefulnote.app.data.InstallIntentResult.LaunchInstaller -> {
                                        runCatching { startActivity(res.intent) }.onFailure { err ->
                                            viewModel.showBanner("インストーラ起動失敗: ${err.localizedMessage ?: "ブラウザから更新してください"}")
                                        }
                                    }
                                    is com.usefulnote.app.data.InstallIntentResult.RequestInstallPermission -> {
                                        viewModel.showBanner("「この提供元のアプリを許可」をONにして戻ってから、もう一度更新をタップしてください")
                                        runCatching { startActivity(res.intent) }
                                    }
                                    is com.usefulnote.app.data.InstallIntentResult.Error -> viewModel.showBanner(res.message)
                                }
                            }
                        }
                    )
                } else {
                    BackHandler {
                        viewModel.closeNotebook()
                    }
                    EditorScreen(
                        state = state,
                        imageProvider = { fileName ->
                            val nbId = state.currentNotebook?.id ?: return@EditorScreen null
                            viewModel.repository.getImageBitmapSync(nbId, fileName)
                        },
                        pdfThumbnailLoader = { pdfName, pageIdx ->
                            val nbId = state.currentNotebook?.id ?: return@EditorScreen null
                            viewModel.pdfImporter.renderPdfPage(nbId, pdfName, pageIdx, scale = 0.45f)
                        },
                        pdfCropProvider = { pdfName, pageIdx, cropRect, outW, outH ->
                            val nbId = state.currentNotebook?.id ?: return@EditorScreen null
                            viewModel.pdfImporter.renderPdfCropSync(nbId, pdfName, pageIdx, cropRect, outW, outH)
                        },
                        onOpenGlobalSettings = {
                            globalSettingsTab = 0
                            showGlobalSettings = true
                        },
                        onSetPageBookmark = { idx, bookmarked, title ->
                            viewModel.setPageBookmark(idx, bookmarked, title)
                        },
                        onBack = { viewModel.closeNotebook() },
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        onSelectPage = { viewModel.selectPage(it) },
                        onAddPage = { viewModel.addNewPage() },
                        onInsertPageAfter = { viewModel.insertPageAfter(it) },
                        onDuplicatePage = { viewModel.duplicatePage(it) },
                        onDeletePage = { viewModel.deletePage(it) },
                        onMovePage = { from, to -> viewModel.movePage(from, to) },
                        onChangePageTemplate = { idx, t, bg -> viewModel.changePageTemplate(idx, t, bg) },
                        onSetActiveTool = { viewModel.setActiveTool(it) },
                        onSelectPenType = { viewModel.setPenType(it) },
                        onSelectColor = { viewModel.setPenColor(it) },
                        onAddCustomColor = { viewModel.addCustomColor(it) },
                        onSelectQuickWidthSlot = { viewModel.selectQuickWidthPreset(it) },
                        onUpdateQuickWidthSlot = { idx, w -> viewModel.updateQuickWidthPreset(idx, w) },
                        onAddPaletteColor = { viewModel.addColorToCurrentPenPalette(it) },
                        onRemovePaletteColor = { viewModel.removeColorFromCurrentPenPalette(it) },
                        onChangeWidth = { viewModel.setPenWidth(it) },
                        onChangeAlpha = { viewModel.setPenAlpha(it) },
                        onToggleHighlighterStraightLine = { viewModel.toggleHighlighterStraightLine() },
                        onSelectEraserMode = { viewModel.setEraserMode(it) },
                        onChangeEraserRadius = { viewModel.setEraserRadius(it) },
                        onSelectInputMode = { viewModel.setInputMode(it) },
                        onSelectStabilizationLevel = { viewModel.setStabilizationLevel(it) },
                        onUpdateStabilization = { viewModel.updateStabilizationConfig(transform = it) },
                        onToggleHoldToSnap = { viewModel.setHoldToSnapEnabled(it) },
                        onToggleDarkMode = { viewModel.toggleDarkMode() },
                        onToggleBottomToolbar = { viewModel.toggleBottomToolbarMode() },
                        onCycleWritingGuide = { viewModel.cycleWritingGuide() },
                        onToggleZoomBox = { viewModel.toggleZoomBox() },
                        onToggleZoomAutoAdvance = { viewModel.toggleZoomBoxAutoAdvance() },
                        onCycleZoomScale = { viewModel.cycleZoomBoxScale() },
                        onZoomStepLeft = { viewModel.stepZoomBoxLeft() },
                        onZoomStepRight = { viewModel.stepZoomBoxRight() },
                        onZoomNewLine = { viewModel.stepZoomBoxNewLine() },
                        onZoomTargetMoved = { viewModel.updateZoomBoxTarget(it) },
                        onStrokeCompleted = { viewModel.addStroke(it) },
                        onStrokeCompletedWithScale = { stroke, scale -> viewModel.addStroke(stroke, scale) },
                        onGestureAction = { action, resetZoom -> viewModel.performGestureAction(action, resetZoom) },
                        onEraseAt = { x, y, r, m -> viewModel.eraseAt(x, y, r, m) },
                        onEraseFinished = { viewModel.finishEraseGesture() },
                        onLassoCompleted = { viewModel.completeLassoPolygon(it) },
                        onLassoRectCompleted = { viewModel.completeLassoRect(it) },
                        onSelectLassoMode = { viewModel.setLassoMode(it) },
                        onToggleLassoFullEnclosure = { viewModel.setLassoRequireFullEnclosure(it) },
                        onSelectionMoved = { dx, dy -> viewModel.moveLassoSelection(dx, dy) },
                        onSelectionScaled = { px, py, s -> viewModel.scaleLassoSelection(px, py, s) },
                        onSelectionScaledXY = { px, py, sx, sy, preserveW ->
                            viewModel.scaleLassoSelectionXY(px, py, sx, sy, preserveW)
                        },
                        onSelectionRotated = { px, py, a -> viewModel.rotateLassoSelection(px, py, a) },
                        onQuickScaleSelection = { factor -> viewModel.scaleLassoSelectionByFactor(factor) },
                        onRecolorSelection = { color -> viewModel.recolorLassoSelection(color) },
                        onRestyleSelectionWidth = { widthPt -> viewModel.restyleLassoSelectionWidth(widthPt) },
                        onSmartPaste = { viewModel.smartPasteFromClipboard() },
                        onCropAndPasteSelection = { viewModel.cropSelectionAndPasteAsImage() },
                        onSelectionCleared = { viewModel.clearLassoSelection() },
                        onDuplicateSelection = { viewModel.duplicateLassoSelection() },
                        onDeleteSelection = { viewModel.deleteLassoSelection() },
                        onDuplicateSelectedPages = { indices -> viewModel.duplicatePages(indices) },
                        onRotateSelectedPages = { indices -> viewModel.rotatePages90(indices) },
                        onDeleteSelectedPages = { indices -> viewModel.deletePages(indices) },
                        onClearCurrentPage = { viewModel.clearCurrentPage() },
                        onAddTextBox = { txt, x, y, sz, col, vert, link ->
                            viewModel.addTextBox(txt, x, y, sz, col, vert, link)
                        },
                        onUpdateTextBox = { id, txt, sz, col, vert, link ->
                            viewModel.updateTextBox(id, txt, sz, col, vert, link)
                        },
                        onSaveTextBoxItem = { item -> viewModel.saveTextBoxItem(item) },
                        onDeleteTextBox = { id -> viewModel.deleteTextBox(id) },
                        onOpenHyperlink = { link ->
                            val trimmed = link.trim()
                            if (trimmed.startsWith("page:", ignoreCase = true)) {
                                val pageNum = trimmed.substringAfter(':').trim().toIntOrNull()
                                val totalPages = state.currentNotebook?.pages?.size ?: 0
                                if (pageNum != null && pageNum in 1..totalPages) {
                                    viewModel.selectPage(pageNum - 1)
                                    viewModel.showBanner("P.${pageNum} へ移動しました")
                                } else {
                                    viewModel.showBanner("指定されたページ（$trimmed）が見つかりません")
                                }
                            } else {
                                val normalized = if (
                                    trimmed.startsWith("http://", ignoreCase = true) ||
                                    trimmed.startsWith("https://", ignoreCase = true) ||
                                    trimmed.startsWith("mailto:", ignoreCase = true)
                                ) {
                                    trimmed
                                } else {
                                    "https://$trimmed"
                                }
                                runCatching {
                                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(normalized)))
                                }.onFailure {
                                    viewModel.showBanner("リンクを開けませんでした: $normalized")
                                }
                            }
                        },
                        onGroupSelection = { viewModel.groupLassoSelection() },
                        onUngroupSelection = { viewModel.ungroupLassoSelection() },
                        onCropSelectedImage = { l, t, r, b -> viewModel.cropSelectedImage(l, t, r, b) },
                        onMaskTapeCreated = { rect -> viewModel.addMaskTape(rect) },
                        onMaskTapeToggle = { id -> viewModel.toggleMaskTapeReveal(id) },
                        onSetAllMaskTapesRevealed = { rev -> viewModel.setAllMaskTapesRevealed(rev) },
                        onPickImageFromGallery = { imagePickerLauncher.launch("image/*") },
                        onPasteImageFromClipboard = {
                            if (!viewModel.pasteImageFromClipboard()) {
                                viewModel.showBanner("クリップボードに画像が見つかりませんでした")
                            }
                        },
                        onShapeSnappedFeedback = { viewModel.showBanner(it) },
                        onDismissBanner = { viewModel.dismissBanner() },
                        onRecognizeNotebookText = { viewModel.recognizeCurrentNotebookAllPages() },
                        onRecognizeLassoToText = { viewModel.recognizeLassoToText() },
                        onApplyOcrText = { txt, replace -> viewModel.applyOcrTextToPage(txt, replace) },
                        onDismissOcrDialog = { viewModel.dismissOcrConvertDialog() },
                        onCopyOcrText = { txt ->
                            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("UfulNote OCR", txt))
                            viewModel.showBanner("認識テキストをコピーしました")
                        },
                        onSelectLineStyle = { style -> viewModel.setPenLineStyle(style) },
                        onExpandMargins = { t, b, l, r -> viewModel.expandCurrentPageMargins(t, b, l, r) },
                        onSwitchTab = { id -> viewModel.switchToTab(id) },
                        onOpenNotebookInTab = { id -> viewModel.openNotebookInNewTab(id) },
                        onCloseTab = { id -> viewModel.closeTab(id) },
                        onImageTapped = { id -> viewModel.selectImageById(id) },
                        onSelectTextBoxById = { id -> viewModel.selectTextBoxById(id) },
                        onReorderSelectionLayer = { act -> viewModel.reorderSelectionLayer(act) },
                        onReorderTextBoxLayer = { id, act -> viewModel.reorderTextBoxLayer(id, act) },
                        onInsertSticker = { st -> viewModel.insertStickerToPage(st) },
                        onSaveSelectionAsSticker = { name, cat -> viewModel.saveSelectionAsSticker(name, cat) },
                        onCreateTextSticker = { name, txt, sz, col, vert, cat ->
                            viewModel.createTextSticker(name, txt, sz, col, vert, cat)
                        },
                        onDeleteSticker = { id -> viewModel.deleteSticker(id) },
                        onStylusSideButtonClicked = { isDouble -> viewModel.onStylusSideButtonClicked(isDouble) },
                        onSelectStylusSideButton = { act -> viewModel.setStylusSideButtonAction(act) },
                        onSelectStylusDoubleTap = { act -> viewModel.setStylusDoubleTapAction(act) },
                        onSelectFingerRole = { role -> viewModel.setFingerRole(role) },
                        onToggleAutoFillClosedShapes = { enabled -> viewModel.setAutoFillClosedShapes(enabled) },
                        onToggleZoomLock = { enabled -> viewModel.setZoomLockEnabled(enabled) },
                        onUpdateQuickPresetSlot = { idx, w, col, style -> viewModel.updateQuickPenPreset(idx, w, col, style) },
                        onSaveCurrentToQuickPreset = { idx -> viewModel.saveCurrentPenToQuickPreset(idx) },
                        onSelectStabilizationLevelForPen = { pt, lvl -> viewModel.setStabilizationLevel(lvl, pt) },
                        onUpdateStabilizationForPen = { pt, fn -> viewModel.updateStabilizationConfig(pt, fn) },
                        onStrokeUpdated = { updated -> viewModel.updateStroke(updated) },
                        onToggleDualView = { viewModel.toggleDualView() },
                        onSelectSecondaryPage = { idx -> viewModel.selectSecondaryPage(idx) },
                        onSecondaryStrokeCompleted = { stroke -> viewModel.addStrokeToSecondaryPage(stroke) },
                        onSecondaryEraseAt = { x, y, r, m -> viewModel.eraseAtSecondaryPage(x, y, r, m) },
                        onPdfTextRegionSelected = { region -> viewModel.onPdfTextRegionSelected(region) },
                        onDismissPdfGesture = { viewModel.dismissPdfGestureDialog() },
                        onApplyPdfHighlight = { viewModel.applyPdfGestureHighlight() },
                        onApplyPdfUnderline = { viewModel.applyPdfGestureUnderline() },
                        onSearchPdfTextWeb = { query ->
                            val encoded = android.net.Uri.encode(query.trim())
                            val url = "https://www.google.com/search?q=$encoded+%E6%84%8F%E5%91%B3"
                            runCatching {
                                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                            }.onFailure {
                                viewModel.showBanner("辞書・Web検索を開けませんでした")
                            }
                        },
                        onExport = { fmt, scope, action, includeBg, includeAnn, asZip, selectedPages, customFileName, pdfFlattened, includeSearchableOcr ->
                            viewModel.exportNote(
                                format = fmt,
                                scope = scope,
                                action = action,
                                includePaperBackground = includeBg,
                                includeAnnotations = includeAnn,
                                packAsZip = asZip,
                                selectedPageIndices = selectedPages,
                                customFileName = customFileName,
                                pdfFlattened = pdfFlattened,
                                includeSearchableOcr = includeSearchableOcr
                            ) { result ->
                                result.shareIntent?.let { startActivity(it) }
                                result.printFile?.let { file ->
                                    val pm = getSystemService(android.content.Context.PRINT_SERVICE) as? android.print.PrintManager
                                    val jobName = result.printJobName ?: "UfulNote"
                                    pm?.print(jobName, object : android.print.PrintDocumentAdapter() {
                                        override fun onLayout(
                                            oldAttributes: android.print.PrintAttributes?,
                                            newAttributes: android.print.PrintAttributes?,
                                            cancellationSignal: android.os.CancellationSignal?,
                                            callback: LayoutResultCallback?,
                                            extras: android.os.Bundle?
                                        ) {
                                            if (cancellationSignal?.isCanceled == true) {
                                                callback?.onLayoutCancelled()
                                                return
                                            }
                                            val info = android.print.PrintDocumentInfo.Builder("$jobName.pdf")
                                                .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                                                .setPageCount(android.print.PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                                                .build()
                                            callback?.onLayoutFinished(info, true)
                                        }

                                        override fun onWrite(
                                            pages: Array<out android.print.PageRange>?,
                                            destination: android.os.ParcelFileDescriptor?,
                                            cancellationSignal: android.os.CancellationSignal?,
                                            callback: WriteResultCallback?
                                        ) {
                                            try {
                                                file.inputStream().use { input ->
                                                    java.io.FileOutputStream(destination?.fileDescriptor).use { output ->
                                                        input.copyTo(output)
                                                    }
                                                }
                                                callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                                            } catch (e: Exception) {
                                                callback?.onWriteFailed(e.message)
                                            }
                                        }
                                    }, null)
                                }
                            }
                        }
                    )
                }

                if (showGlobalSettings) {
                    GlobalSettingsDialog(
                        preferences = state.preferences,
                        isSyncing = state.isCloudSyncing,
                        currentVersionName = viewModel.updateManager.currentVersionName(),
                        isCheckingUpdate = state.isCheckingUpdate,
                        isDownloadingUpdate = state.isDownloadingUpdate,
                        updateDownloadProgress = state.updateDownloadProgress,
                        updateCheckResult = state.updateCheckResult,
                        initialTab = globalSettingsTab,
                        onDismiss = { showGlobalSettings = false },
                        onSelectAppLanguage = { viewModel.setAppLanguage(it) },
                        onToggleDarkMode = { viewModel.toggleDarkMode() },
                        onToggleBottomToolbar = { viewModel.toggleBottomToolbarMode() },
                        onSelectPageScrollDirection = { viewModel.setPageScrollDirection(it) },
                        onSelectInputMode = { viewModel.setInputMode(it) },
                        onSelectStabilizationLevel = { viewModel.setStabilizationLevel(it) },
                        onSelectStabilizationPercent = { viewModel.setStabilizationPercent(it) },
                        onToggleHoldToSnap = { viewModel.setHoldToSnapEnabled(it) },
                        onChangeHoldToSnapDelay = { viewModel.setHoldToSnapDelay(it) },
                        onToggleScratchToErase = { viewModel.setScratchToEraseEnabled(it) },
                        onSelectTwoFingerTapAction = { viewModel.setTwoFingerTapAction(it) },
                        onSelectThreeFingerTapAction = { viewModel.setThreeFingerTapAction(it) },
                        onSelectThreeFingerSwipeLeftAction = { viewModel.setThreeFingerSwipeLeftAction(it) },
                        onSelectThreeFingerSwipeRightAction = { viewModel.setThreeFingerSwipeRightAction(it) },
                        onSelectHomeItemSize = { viewModel.setHomeItemSize(it) },
                        onUpdateDefaultPaper = { sz, tmpl, bg -> viewModel.updateDefaultPaper(sz, tmpl, bg) },
                        onMoveToolInOrder = { from, to -> viewModel.moveToolInOrder(from, to) },
                        onToggleToolVisibility = { viewModel.toggleToolVisibility(it) },
                        onResetToolOrder = { viewModel.resetToolOrder() },
                        onSelectCloudProvider = { viewModel.selectCloudProvider(it) },
                        onPickCloudFolder = { cloudFolderPickerLauncher.launch(null) },
                        onPickCloudSyncFile = { cloudSyncFileOpenLauncher.launch(arrayOf("application/json", "*/*")) },
                        onCreateCloudSyncFile = { cloudSyncFileCreateLauncher.launch("UfulNoteSync.json") },
                        onSyncNow = { viewModel.syncCloudNow() },
                        onToggleAutoSync = { viewModel.setCloudAutoSync(it) },
                        onDisconnectCloud = { viewModel.disconnectCloudSync() },
                        onExportBackupClick = {
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            backupExportLauncher.launch("UfulNote_backup_$ts.zip")
                        },
                        onRestoreBackupClick = {
                            backupRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        },
                        onSaveGithubToken = { token -> viewModel.setGithubUpdateToken(token) },
                        onCheckForUpdate = { viewModel.checkForAppUpdate(silentIfUpToDate = false) },
                        onDownloadAndInstallUpdate = {
                            viewModel.downloadAndInstallUpdate { res ->
                                when (res) {
                                    is com.usefulnote.app.data.InstallIntentResult.LaunchInstaller -> {
                                        runCatching { startActivity(res.intent) }.onFailure { err ->
                                            viewModel.showBanner("インストーラ起動失敗: ${err.localizedMessage ?: "ブラウザから更新してください"}")
                                        }
                                    }
                                    is com.usefulnote.app.data.InstallIntentResult.RequestInstallPermission -> {
                                        viewModel.showBanner("「この提供元のアプリを許可」をONにして戻ってから、もう一度更新をタップしてください")
                                        runCatching { startActivity(res.intent) }
                                    }
                                    is com.usefulnote.app.data.InstallIntentResult.Error -> viewModel.showBanner(res.message)
                                }
                            }
                        },
                        onOpenReleasesInBrowser = {
                            startActivity(viewModel.updateManager.openReleasesInBrowserIntent())
                        }
                    )
                }
            }
        }
    }
}
