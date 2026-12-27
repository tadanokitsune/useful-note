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

class MainActivity : ComponentActivity() {

    private val viewModel: NoteAppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Support opening a PDF directly via Android "Open with UsefulNote"
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            viewModel.importPdf(intent.data!!)
        }

        setContent {
            UsefulNoteTheme {
                val state by viewModel.uiState.collectAsState()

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

                if (state.currentNotebook == null) {
                    HomeScreen(
                        notebooks = state.notebooks,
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
                        onDeleteNotebook = { id ->
                            viewModel.deleteNotebook(id)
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
                        onSelectEraserMode = { viewModel.setEraserMode(it) },
                        onChangeEraserRadius = { viewModel.setEraserRadius(it) },
                        onSelectInputMode = { viewModel.setInputMode(it) },
                        onSelectStabilizationLevel = { viewModel.setStabilizationLevel(it) },
                        onUpdateStabilization = { viewModel.updateStabilizationConfig(it) },
                        onToggleHoldToSnap = { viewModel.setHoldToSnapEnabled(it) },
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
                        onQuickScaleSelection = { factor -> viewModel.scaleLassoSelectionByFactor(factor) },
                        onSelectionCleared = { viewModel.clearLassoSelection() },
                        onDuplicateSelection = { viewModel.duplicateLassoSelection() },
                        onDeleteSelection = { viewModel.deleteLassoSelection() },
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
