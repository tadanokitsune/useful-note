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
import com.usefulnote.app.ui.editor.EditorScreen
import com.usefulnote.app.ui.editor.NoteAppViewModel
import com.usefulnote.app.ui.home.HomeScreen
import com.usefulnote.app.ui.theme.UsefulNoteTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: NoteAppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Support opening a PDF directly via Android "Open with UsefulNote"
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            viewModel.importPdf(intent.data!!)
        }

        setContent {
            val state by viewModel.uiState.collectAsState()

            UsefulNoteTheme(darkTheme = state.preferences.darkMode) {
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

                if (state.currentNotebook == null) {
                    HomeScreen(
                        notebooks = state.notebooks,
                        darkMode = state.preferences.darkMode,
                        statusBanner = state.statusBanner,
                        onOpenNotebook = { viewModel.openNotebook(it) },
                        onCreateNotebook = { title, size, ori, tmpl, bg ->
                            viewModel.createNotebook(title, size, ori, tmpl, bg)
                        },
                        onImportPdfClick = {
                            pdfPickerLauncher.launch(arrayOf("application/pdf"))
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
                        onDeleteNotebook = { id ->
                            viewModel.deleteNotebook(id)
                        },
                        onToggleDarkMode = { viewModel.toggleDarkMode() },
                        onExportBackupClick = {
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            backupExportLauncher.launch("UsefulNote_backup_$ts.zip")
                        },
                        onRestoreBackupClick = {
                            backupRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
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
                        onUpdateStabilization = { viewModel.updateStabilizationConfig(it) },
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
                        onEraseAt = { x, y, r, m -> viewModel.eraseAt(x, y, r, m) },
                        onEraseFinished = { viewModel.finishEraseGesture() },
                        onLassoCompleted = { viewModel.completeLassoPolygon(it) },
                        onLassoRectCompleted = { viewModel.completeLassoRect(it) },
                        onSelectLassoMode = { viewModel.setLassoMode(it) },
                        onSelectionMoved = { dx, dy -> viewModel.moveLassoSelection(dx, dy) },
                        onSelectionScaled = { px, py, s -> viewModel.scaleLassoSelection(px, py, s) },
                        onSelectionRotated = { px, py, a -> viewModel.rotateLassoSelection(px, py, a) },
                        onQuickScaleSelection = { factor -> viewModel.scaleLassoSelectionByFactor(factor) },
                        onRecolorSelection = { color -> viewModel.recolorLassoSelection(color) },
                        onCropAndPasteSelection = { viewModel.cropSelectionAndPasteAsImage() },
                        onSelectionCleared = { viewModel.clearLassoSelection() },
                        onDuplicateSelection = { viewModel.duplicateLassoSelection() },
                        onDeleteSelection = { viewModel.deleteLassoSelection() },
                        onAddTextBox = { txt, x, y, sz, col -> viewModel.addTextBox(txt, x, y, sz, col) },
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
                        onExport = { fmt, scope, action, includeBg ->
                            viewModel.exportNote(fmt, scope, action, includeBg) { result ->
                                result.shareIntent?.let { startActivity(it) }
                            }
                        }
                    )
                }
            }
        }
    }
}
