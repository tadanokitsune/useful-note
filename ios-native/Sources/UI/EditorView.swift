import SwiftUI
import UIKit
import PhotosUI

struct EditorView: View {
    @ObservedObject var store: AppStore

    @State private var showPenPopover = false
    @State private var showEraserPopover = false
    @State private var showStickerPopover = false
    @State private var showExportMenuSheet = false
    @State private var showExportSheet = false
    @State private var showPresentationSheet = false
    @State private var showMarginSheet = false
    @State private var exportScopeAll = true
    @State private var exportIsPdf = true
    @State private var exportImageAsJpeg = false
    @State private var exportPdfFlattened = true
    @State private var exportPdfSearchableOcr = true
    @State private var exportShowOptions = true
    @State private var exportFileName = ""
    @State private var exportIncludePaper = true
    @State private var sharePayload: SharePayload? = nil
    @State private var pendingExportMenuAction: (() -> Void)? = nil
    @State private var pendingShareAfterExport: SharePayload? = nil
    @State private var showPhotoPicker = false
    @State private var showSettingsSheet = false
    @State private var showLassoPopover = false
    @State private var showTextPopover = false
    @State private var textSelectedRange = NSRange(location: 0, length: 0)
    @State private var textFormatRevision: Int = 0
    @State private var textBarOffset: CGSize = .zero
    @State private var textBarDragBase: CGSize = .zero
    @State private var shapeBarOffset: CGSize = .zero
    @State private var shapeBarDragBase: CGSize = .zero
    @State private var showShapeOptionsPopover = false
    @State private var showCurvePresetPopover = false
    @State private var showShapeWidthPopover = false
    @State private var undoBarOffset: CGSize = .zero
    @State private var undoBarDragBase: CGSize = .zero
    @State private var tbMoveStart: (x: Double, y: Double, vr: CGRect)? = nil
    @State private var tbResizeStart: (w: Double, vr: CGRect)? = nil
    @State private var showPageTemplateSheet = false
    @State private var showClearPageConfirm = false
    @State private var showSaveStickerAlert = false
    @State private var stickerNameInput = ""
    @State private var newTextStickerInput = ""
    @State private var showBookmarksOnly = false
    @State private var bookmarkRenamePageIdx: Int? = nil
    @State private var bookmarkTitleInput = ""
    @State private var exportRangeStart: Int = 1
    @State private var exportRangeEnd: Int = 1
    @State private var exportIncludeAnnotations: Bool = true
    @State private var exportImagesAsZip: Bool = false

    // Page Sidebar multi-select
    @State private var isSidebarSelectMode = false
    @State private var selectedPageIndices: Set<Int> = []

    private var hideEditorChrome: Bool {
        store.isPresentation && store.presentationMirrorMode != .fullScreen
    }

    var body: some View {
        ZStack {
            VStack(spacing: 0) {
                if !hideEditorChrome {
                    editorHeader
                    if !store.preferences.bottomToolbarMode {
                        editorToolbar
                    }
                }

                // Main Canvas Area (Single or Dual Split View)
                ZStack(alignment: .topLeading) {
                    if store.isDualView, let nb = store.currentNotebook, nb.pages.count > 1 {
                        HStack(spacing: 2) {
                            NativeCanvasView(store: store)
                            Divider()
                            VStack(spacing: 0) {
                                HStack {
                                    Text("参照ページ P.\(store.dualSecondaryPageIndex + 1)/\(nb.pages.count)")
                                        .font(.caption.bold())
                                    Spacer()
                                    Button {
                                        store.dualSecondaryPageIndex = max(0, store.dualSecondaryPageIndex - 1)
                                    } label: { Image(systemName: "chevron.left") }
                                    Button {
                                        store.dualSecondaryPageIndex = min(nb.pages.count - 1, store.dualSecondaryPageIndex + 1)
                                    } label: { Image(systemName: "chevron.right") }
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(Color(.secondarySystemBackground))
                                NativeCanvasView(
                                    store: store,
                                    pageOverride: nb.pages[min(store.dualSecondaryPageIndex, nb.pages.count - 1)],
                                    readOnlyOverride: true
                                )
                            }
                        }
                    } else {
                        NativeCanvasView(store: store)
                    }

                    // Circular iOS-style Page Sidebar button (top-left below toolbar)
                    if !store.isPresentation {
                        Button {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                store.showPageSidebar.toggle()
                            }
                        } label: {
                            Image(systemName: "sidebar.left")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.primary)
                                .frame(width: 38, height: 38)
                                .background(.ultraThinMaterial)
                                .clipShape(Circle())
                                .shadow(color: .black.opacity(0.14), radius: 5, y: 2)
                        }
                        .padding(.top, 12)
                        .padding(.leading, 12)
                    }

                    // Floating Study Timer (top-right)
                    if store.isStudyTimerVisible && !store.isPresentation {
                        VStack {
                            HStack {
                                Spacer()
                                StudyTimerWidgetView(onClose: { store.isStudyTimerVisible = false })
                                    .padding(.top, 12)
                                    .padding(.trailing, 12)
                            }
                            Spacer()
                        }
                        .zIndex(16)
                    }

                    // Page List Sidebar overlay (always strictly ABOVE floating pen/shape/undo/text bars!)
                    if store.showPageSidebar, let nb = store.currentNotebook {
                        pageSidebarView(notebook: nb)
                            .transition(.move(edge: .leading))
                            .zIndex(60)
                    }

                    // Movable Floating Undo / Redo Bar (placed below toolbar, draggable)
                    if !store.isReadOnly && !hideEditorChrome {
                        VStack {
                            HStack {
                                Spacer()
                                floatingUndoRedoBar
                                    .padding(.top, 10)
                                    .padding(.trailing, 12)
                            }
                            Spacer()
                        }
                        .zIndex(18)
                    }

                    // Movable Floating Pen Bar
                    if !store.isReadOnly && !store.isPresentation && (store.activeTool == .PEN || store.activeTool == .HIGHLIGHTER) {
                        VStack {
                            HStack {
                                Spacer()
                                FloatingPenBarView(store: store)
                                Spacer()
                            }
                            Spacer()
                        }
                        .zIndex(15)
                    }

                    // Movable Floating Shape Bar
                    if !store.isReadOnly && !store.isPresentation && store.activeTool == .SHAPE {
                        VStack {
                            HStack {
                                Spacer()
                                floatingShapeBar
                                    .padding(.top, 10)
                                Spacer()
                            }
                            Spacer()
                        }
                        .zIndex(15)
                    }

                    // Ruler Quick Angle Bar (when Ruler is visible)
                    if store.isRulerVisible && !store.isPresentation {
                        VStack {
                            Spacer()
                            HStack(spacing: 10) {
                                Text("定規 \(Int(round(store.rulerAngleDeg)))°").font(.caption.bold())
                                Button("0°") { store.rulerAngleDeg = 0 }
                                Button("45°") { store.rulerAngleDeg = 45 }
                                Button("90°") { store.rulerAngleDeg = 90 }
                                Button("-15°") { store.rulerAngleDeg -= 15 }
                                Button("+15°") { store.rulerAngleDeg += 15 }
                                Button { store.isRulerVisible = false } label: { Image(systemName: "xmark") }
                            }
                            .font(.caption.bold())
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(.ultraThinMaterial)
                            .clipShape(Capsule())
                            .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
                            .padding(.bottom, store.isZoomBoxOpen ? 245 : 14)
                        }
                        .frame(maxWidth: .infinity)
                        .zIndex(17)
                    }

                    // Lasso Selection Action Bar (positioned right near selection bounds!)
                    if !store.selection.isEmpty && !store.isPresentation {
                        GeometryReader { geo in
                            let barW: CGFloat = min(640, geo.size.width - 24)
                            if let vr = store.lassoSelectionViewRect {
                                let cx = min(max(barW * 0.5 + 12, vr.midX), max(barW * 0.5 + 12, geo.size.width - barW * 0.5 - 12))
                                let preferAbove = vr.minY > 70
                                let cy = preferAbove ? max(32, vr.minY - 30) : min(geo.size.height - 32, vr.maxY + 32)
                                lassoActionBar
                                    .position(x: cx, y: cy)
                            } else {
                                VStack {
                                    Spacer()
                                    lassoActionBar
                                        .padding(.bottom, store.isZoomBoxOpen ? 240 : 18)
                                }
                                .frame(maxWidth: .infinity)
                            }
                        }
                        .zIndex(18)
                    }

                    // Pen-mode PDF Text Gesture Annotation Bar (Highlight / Underline / Copy / Dictionary)
                    if let pdfSel = store.pdfTextSelection, !store.isPresentation {
                        VStack {
                            Spacer()
                            HStack(spacing: 10) {
                                Text(pdfSel.text)
                                    .font(.caption.bold())
                                    .lineLimit(1)
                                    .frame(maxWidth: 110)
                                Divider().frame(height: 16)
                                Button {
                                    store.applyPdfGestureHighlight()
                                } label: { Label("ハイライト", systemImage: "highlighter") }
                                Button {
                                    store.applyPdfGestureUnderline()
                                } label: { Label("下線", systemImage: "underline") }
                                Button {
                                    UIPasteboard.general.string = pdfSel.text
                                    store.pdfTextSelection = nil
                                    store.showBanner("テキストをコピーしました")
                                } label: { Label("コピー", systemImage: "doc.on.doc") }
                                Button {
                                    store.dictionaryLookupWord = pdfSel.text
                                    store.pdfTextSelection = nil
                                } label: { Label("辞書", systemImage: "book") }
                                Button { store.pdfTextSelection = nil } label: { Image(systemName: "xmark") }
                            }
                            .font(.caption.bold())
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .background(.ultraThinMaterial)
                            .clipShape(Capsule())
                            .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
                            .padding(.bottom, store.isZoomBoxOpen ? 240 : 18)
                        }
                        .frame(maxWidth: .infinity)
                        .zIndex(19)
                    }

                    // Movable & Resizable Zoom Writing Box
                    if store.isZoomBoxOpen && !store.isReadOnly && !store.isPresentation {
                        VStack {
                            Spacer()
                            HStack {
                                Spacer()
                                ZoomWritingBoxView(store: store)
                                Spacer()
                            }
                            .padding(.bottom, 10)
                        }
                        .zIndex(25)
                    }

                    // Apple Pencil Pro Squeeze Mini Palette at Pencil location!
                    if store.isSqueezePaletteVisible && !store.isPresentation {
                        GeometryReader { geo in
                            let pw: CGFloat = 250
                            let ph: CGFloat = 136
                            let cx = min(max(pw * 0.5 + 12, store.squeezePalettePos.x), max(pw * 0.5 + 12, geo.size.width - pw * 0.5 - 12))
                            let cy = min(max(ph * 0.5 + 12, store.squeezePalettePos.y), max(ph * 0.5 + 12, geo.size.height - ph * 0.5 - 12))
                            ApplePencilSqueezePaletteView(store: store)
                                .frame(width: pw)
                                .position(x: cx, y: cy)
                                .transition(.scale(scale: 0.85).combined(with: .opacity))
                        }
                        .zIndex(28)
                    }

                    // Selected TextBox Nearby Option Bar (only when not inline-editing)
                    if store.editingTextBox == nil,
                       let selTbId = store.selectedTextBoxId,
                       let page = store.currentPage,
                       let tb = page.textBoxes.first(where: { $0.id == selTbId }),
                       !store.isPresentation {
                        GeometryReader { geo in
                            let vr = store.selectedTextBoxViewRect ?? CGRect(x: geo.size.width * 0.5 - 80, y: geo.size.height * 0.4, width: 160, height: 40)
                            let barW: CGFloat = min(310, geo.size.width - 24)
                            let cx = min(max(barW * 0.5 + 12, vr.midX), max(barW * 0.5 + 12, geo.size.width - barW * 0.5 - 12))
                            let preferAbove = vr.minY > 64
                            let cy = preferAbove ? max(30, vr.minY - 26) : min(geo.size.height - 30, vr.maxY + 28)
                            HStack(spacing: 12) {
                                Button {
                                    store.textSettings.fontFamily = tb.fontFamily
                                    store.textSettings.fontSizePt = tb.fontSizePt
                                    store.textSettings.colorArgb = tb.colorArgb
                                    store.textSettings.isBold = tb.isBold
                                    store.textSettings.isItalic = tb.isItalic
                                    store.textSettings.isUnderline = tb.isUnderline
                                    store.textSettings.textAlign = tb.textAlign
                                    store.textSettings.listStyle = tb.listStyle
                                    store.textSettings.isVertical = tb.isVertical
                                    store.editingTextBox = tb
                                } label: { Image(systemName: "pencil") }
                                    .accessibilityLabel("編集")
                                if let urlStr = tb.linkUrl, let url = URL(string: urlStr) {
                                    Button {
                                        UIApplication.shared.open(url)
                                    } label: { Image(systemName: "link") }
                                        .accessibilityLabel("リンクを開く")
                                }
                                Button {
                                    store.reorderTextBoxLayer(tb.id, action: .BRING_TO_FRONT)
                                } label: { Image(systemName: "square.2.layers.3d.top.filled") }
                                    .accessibilityLabel("最前面")
                                Button {
                                    store.reorderTextBoxLayer(tb.id, action: .SEND_TO_BACK)
                                } label: { Image(systemName: "square.2.layers.3d.bottom.filled") }
                                    .accessibilityLabel("最背面")
                                Button(role: .destructive) {
                                    store.deleteTextBox(tb.id)
                                } label: { Image(systemName: "trash") }
                                    .accessibilityLabel("削除")
                                Button {
                                    store.selectedTextBoxId = nil
                                    store.selectedTextBoxViewRect = nil
                                } label: { Image(systemName: "xmark") }
                                    .accessibilityLabel("閉じる")
                            }
                            .font(.system(size: 15, weight: .semibold))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .background(.ultraThinMaterial)
                            .clipShape(Capsule())
                            .shadow(color: .black.opacity(0.2), radius: 8, y: 3)
                            .position(x: cx, y: cy)
                        }
                        .zIndex(27)
                    }

                    // Word-style In-Place TextBox Editor (transparent, exact canvas position & zoom scale!)
                    if store.editingTextBox != nil && !store.isPresentation {
                        GeometryReader { geo in
                            Color.black.opacity(0.001)
                                .contentShape(Rectangle())
                                .onTapGesture {
                                    textSelectedRange = NSRange(location: 0, length: 0)
                                    store.commitEditingTextBox()
                                }
                            let sc = max(0.4, store.canvasViewScale)
                            let vr = store.selectedTextBoxViewRect ?? CGRect(x: geo.size.width * 0.5 - 110, y: geo.size.height * 0.3, width: 220 * sc, height: 60 * sc)
                            let boxW = max(80, vr.width)
                            let boxH = max(36, vr.height)
                            inlineTextEditorCard(width: boxW, minHeight: boxH, zoomScale: sc)
                                .position(x: vr.minX + boxW * 0.5, y: vr.minY + boxH * 0.5)
                        }
                        .zIndex(28)
                    }

                    // Movable Floating Text Formatting Bar (shown in Text tool, inline editing, or when a TextBox is selected!)
                    if (store.activeTool == .TEXT || store.editingTextBox != nil || store.selectedTextBoxId != nil) && !store.isPresentation && !store.isReadOnly {
                        VStack {
                            floatingTextBar
                                .padding(.top, 8)
                                .offset(textBarOffset)
                            Spacer()
                        }
                        .frame(maxWidth: .infinity)
                        .zIndex(29)
                    }

                    // Empty-Area Long-Press Context Menu (Paste / Text Input / Image)
                    if let ctx = store.emptyLongPressMenu, !store.isPresentation && !store.isReadOnly {
                        GeometryReader { geo in
                            Color.black.opacity(0.001)
                                .contentShape(Rectangle())
                                .onTapGesture { store.emptyLongPressMenu = nil }
                            let cx = min(max(130, ctx.viewPos.x), max(130, geo.size.width - 130))
                            let cy = min(max(44, ctx.viewPos.y - 26), max(44, geo.size.height - 44))
                            HStack(spacing: 10) {
                                Button {
                                    store.emptyLongPressMenu = nil
                                    store.smartPasteFromClipboard()
                                } label: {
                                    Label("ペースト", systemImage: "doc.on.clipboard")
                                }
                                Divider().frame(height: 18)
                                Button {
                                    store.startInlineTextBox(at: ctx.pagePt, viewPos: ctx.viewPos)
                                } label: {
                                    Label("テキスト入力", systemImage: "textformat")
                                }
                                Divider().frame(height: 18)
                                Button {
                                    store.emptyLongPressMenu = nil
                                    showPhotoPicker = true
                                } label: {
                                    Image(systemName: "photo")
                                }
                                .accessibilityLabel("画像貼付")
                            }
                            .font(.caption.bold())
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .background(.ultraThinMaterial)
                            .clipShape(Capsule())
                            .shadow(color: .black.opacity(0.24), radius: 10, y: 4)
                            .position(x: cx, y: cy)
                        }
                        .zIndex(35)
                    }

                    // Presentation Mode Exit Pill + Mirror Mode Switcher
                    if store.isPresentation {
                        VStack {
                            Spacer()
                            HStack {
                                Spacer()
                                HStack(spacing: 12) {
                                    Button {
                                        showPresentationSheet = true
                                    } label: {
                                        Image(systemName: store.presentationMirrorMode.systemImage)
                                    }
                                    Divider().frame(height: 16)
                                    Button {
                                        store.selectPage(max(0, store.currentPageIndex - 1))
                                    } label: { Image(systemName: "chevron.left") }
                                    Text("\(store.currentPageIndex + 1)/\(store.currentNotebook?.pages.count ?? 1)")
                                        .font(.caption.bold())
                                    Button {
                                        if let c = store.currentNotebook?.pages.count {
                                            store.selectPage(min(c - 1, store.currentPageIndex + 1))
                                        }
                                    } label: { Image(systemName: "chevron.right") }
                                    Divider().frame(height: 16)
                                    Button("終了") { store.isPresentation = false }
                                        .font(.caption.bold())
                                }
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(Color.black.opacity(0.75))
                                .clipShape(Capsule())
                                .padding(16)
                            }
                        }
                        .zIndex(30)
                    }
                }
                .clipped()

                if !hideEditorChrome && store.preferences.bottomToolbarMode {
                    editorToolbar
                }
            }
        }
        .sheet(isPresented: $showExportMenuSheet, onDismiss: {
            if let action = pendingExportMenuAction {
                pendingExportMenuAction = nil
                action()
            }
        }) { exportMenuSheetView }
        .sheet(isPresented: $showExportSheet, onDismiss: {
            if let payload = pendingShareAfterExport {
                pendingShareAfterExport = nil
                sharePayload = payload
            }
        }) { exportSheetView }
        .sheet(isPresented: $showPresentationSheet) { presentationModeSheetView }
        .sheet(isPresented: $showMarginSheet) { MarginExpandSheet(store: store) }
        .sheet(isPresented: $showPhotoPicker) {
            PhotoLibraryPicker { img in
                store.pasteImageToCurrentPage(img)
            }
        }
        .sheet(item: $sharePayload) { payload in
            ShareActivityView(items: payload.items)
        }
        .sheet(isPresented: $showSettingsSheet) {
            SettingsSheet(store: store)
        }
        .sheet(isPresented: $store.showOcrConvertSheet) {
            OcrConvertSheet(store: store)
        }
        .sheet(isPresented: $showPageTemplateSheet) {
            PageTemplateChangeSheet(store: store)
        }
        .sheet(item: $store.croppingImageItem) { imgItem in
            ImageCropSheet(store: store, item: imgItem)
        }
        .sheet(item: Binding<DictionaryWordItem?>(
            get: { store.dictionaryLookupWord.map { DictionaryWordItem(term: $0) } },
            set: { if $0 == nil { store.dictionaryLookupWord = nil } }
        )) { item in
            DictionaryLookupSheet(term: item.term)
        }
        .alert("マイステッカーとして保存", isPresented: $showSaveStickerAlert) {
            TextField("ステッカー名", text: $stickerNameInput)
            Button("保存") {
                store.saveSelectionAsSticker(name: stickerNameInput)
                stickerNameInput = ""
            }
            Button("キャンセル", role: .cancel) { stickerNameInput = "" }
        }
        .alert("しおりのタイトルを設定", isPresented: Binding(
            get: { bookmarkRenamePageIdx != nil },
            set: { if !$0 { bookmarkRenamePageIdx = nil } }
        )) {
            TextField("例: 第3章 まとめ", text: $bookmarkTitleInput)
            Button("保存") {
                if let idx = bookmarkRenamePageIdx {
                    store.togglePageBookmark(at: idx, label: bookmarkTitleInput)
                }
                bookmarkRenamePageIdx = nil
                bookmarkTitleInput = ""
            }
            Button("キャンセル", role: .cancel) { bookmarkRenamePageIdx = nil }
        }
        .alert("現在のページをクリアしますか？", isPresented: $showClearPageConfirm) {
            Button("クリア", role: .destructive) { store.clearCurrentPage() }
            Button("キャンセル", role: .cancel) {}
        } message: {
            Text("このページの手書き・画像・テキスト・暗記シートをすべて消去します（戻るボタンで復元可能）。")
        }
    }

    // MARK: - Header Bar (with Direct Export Button & Zoom% Reset)

    private var editorHeader: some View {
        HStack(spacing: 8) {
            Button {
                store.closeCurrentNotebook()
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 17, weight: .semibold))
            }

            // Prominent Notebook Tab Strip (clearer switching now that Undo/Redo moved below toolbar)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(store.openTabs) { tab in
                        let isActive = tab.notebookId == store.currentNotebook?.id
                        HStack(spacing: 4) {
                            Button {
                                if let nb = store.notebooks.first(where: { $0.id == tab.notebookId }) {
                                    store.openNotebook(nb, pageIndex: tab.pageIndex)
                                }
                            } label: {
                                Text(tab.title)
                                    .font(.caption.weight(isActive ? .bold : .medium))
                                    .lineLimit(1)
                                    .foregroundStyle(isActive ? Color.accentColor : .secondary)
                            }
                            .buttonStyle(.plain)

                            if store.openTabs.count > 1 && isActive {
                                Button {
                                    store.closeTab(tab.notebookId)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 9, weight: .bold))
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            Capsule()
                                .fill(isActive ? Color.accentColor.opacity(0.14) : Color(.secondarySystemBackground))
                        )
                        .overlay(
                            Capsule()
                                .stroke(isActive ? Color.accentColor.opacity(0.45) : Color.clear, lineWidth: 1)
                        )
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            // Zoom % badge (tap to reset fit)
            Button {
                store.fitResetTrigger += 1
            } label: {
                Text("\(store.currentZoomPercent)%")
                    .font(.caption2.monospacedDigit().bold())
                    .padding(.horizontal, 7).padding(.vertical, 3)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(Capsule())
            }

            // Page navigation
            if let nb = store.currentNotebook {
                HStack(spacing: 4) {
                    Button { store.selectPage(max(0, store.currentPageIndex - 1)) } label: { Image(systemName: "chevron.left") }
                        .disabled(store.currentPageIndex == 0)
                    Text("\(store.currentPageIndex + 1)/\(nb.pages.count)")
                        .font(.caption.monospacedDigit().bold())
                    Button { store.selectPage(min(nb.pages.count - 1, store.currentPageIndex + 1)) } label: { Image(systemName: "chevron.right") }
                        .disabled(store.currentPageIndex >= nb.pages.count - 1)
                    Button { store.addBlankPage() } label: { Image(systemName: "plus.rectangle.on.rectangle") }
                }
            }

            // Direct Export Button (opens 2-step Export / Print menu)
            Button {
                showExportMenuSheet = true
            } label: {
                Image(systemName: "square.and.arrow.up")
                    .font(.system(size: 16, weight: .semibold))
            }

            // Overflow actions
            Menu {
                Button { store.isZoomBoxOpen.toggle() } label: {
                    Label(store.tr("zoom_box"), systemImage: "plus.magnifyingglass")
                }
                Button { store.isDualView.toggle() } label: {
                    Label(store.tr("dual_view"), systemImage: "rectangle.split.2x1")
                }
                Button { showMarginSheet = true } label: {
                    Label("余白を拡張", systemImage: "arrow.up.left.and.arrow.down.right")
                }
                Button { store.isStudyTimerVisible.toggle() } label: {
                    Label("勉強タイマー", systemImage: "timer")
                }
                Button { store.runOcrOnCurrentPage() } label: {
                    Label(store.isRecognizingText ? "文字認識中..." : store.tr("ocr_search"), systemImage: "text.viewfinder")
                }
                Button { store.isReadOnly.toggle() } label: {
                    Label(store.isReadOnly ? "編集モードに戻る" : store.tr("read_only"), systemImage: "eye")
                }
                Button { showPresentationSheet = true } label: {
                    Label(store.tr("presentation"), systemImage: "play.rectangle")
                }
                Menu {
                    ForEach(WritingGuideStyle.allCases) { style in
                        Button {
                            store.updatePreferences { $0.writingGuideStyle = style }
                            store.showBanner("書き込みガイド: \(style.labelJa)")
                        } label: {
                            HStack {
                                Text(style.labelJa)
                                if store.preferences.writingGuideStyle == style { Image(systemName: "checkmark") }
                            }
                        }
                    }
                } label: {
                    Label("書き込みガイド", systemImage: "square.grid.3x3")
                }
                Button { showPageTemplateSheet = true } label: {
                    Label("このページの用紙を変更", systemImage: "doc.plaintext")
                }
                Button(role: .destructive) { showClearPageConfirm = true } label: {
                    Label("現在のページをクリア", systemImage: "trash")
                }
                Divider()
                Button { showSettingsSheet = true } label: {
                    Label(store.tr("settings"), systemImage: "gearshape")
                }
            } label: {
                Image(systemName: "ellipsis.circle")
                    .font(.system(size: 18))
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(Color(.systemBackground))
        .overlay(Divider(), alignment: .bottom)
    }

    // MARK: - Movable Floating Undo / Redo Bar (below toolbar, no 6-dot grip icon)

    private var floatingUndoRedoBar: some View {
        HStack(spacing: 4) {
            Button {
                store.undo()
            } label: {
                Image(systemName: "arrow.uturn.backward")
                    .font(.system(size: 15, weight: .semibold))
                    .frame(width: 32, height: 32)
            }
            .disabled(!store.canUndo)
            .opacity(store.canUndo ? 1.0 : 0.35)

            Divider().frame(height: 18)

            Button {
                store.redo()
            } label: {
                Image(systemName: "arrow.uturn.forward")
                    .font(.system(size: 15, weight: .semibold))
                    .frame(width: 32, height: 32)
            }
            .disabled(!store.canRedo)
            .opacity(store.canRedo ? 1.0 : 0.35)
        }
        .foregroundStyle(.primary)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.16), radius: 6, y: 2)
        .offset(undoBarOffset)
        .gesture(
            DragGesture()
                .onChanged { v in
                    let screenW = UIScreen.main.bounds.width
                    let screenH = UIScreen.main.bounds.height
                    let nx = min(0, max(-(screenW - 110), undoBarDragBase.width + v.translation.width))
                    let ny = min(max(160, screenH - 220), max(0, undoBarDragBase.height + v.translation.height))
                    undoBarOffset = CGSize(width: nx, height: ny)
                }
                .onEnded { _ in
                    undoBarDragBase = undoBarOffset
                }
        )
    }

    // MARK: - Movable Floating Shape Tool Bar (Line/Curve/Arrow, Rectangle, Circle)

    private var floatingShapeBar: some View {
        let quickColors: [Int32] = [
            .argb(0xFF1A1C20), .argb(0xFF1D4ED8), .argb(0xFFDC2626), .argb(0xFF15803D), .argb(0xFFD97706)
        ]
        return HStack(spacing: 8) {
            Image(systemName: "line.3.horizontal")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(.secondary)
                .padding(.leading, 4)

            // 1. Line / Curve / Arrow mode (icon reflects current arrow setting!)
            Button {
                if store.shapeToolMode == .LINE_CURVE_ARROW {
                    showShapeOptionsPopover = true
                } else {
                    store.shapeToolMode = .LINE_CURVE_ARROW
                }
            } label: {
                Image(systemName: store.shapeArrowMode.sfSymbol)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(store.shapeToolMode == .LINE_CURVE_ARROW ? .white : .primary)
                    .frame(width: 34, height: 32)
                    .background(store.shapeToolMode == .LINE_CURVE_ARROW ? Color.accentColor : Color.clear)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)

            // 2. Curve-specialized mode (math graph curves)
            Button {
                if store.shapeToolMode == .CURVE {
                    showCurvePresetPopover = true
                } else {
                    store.shapeToolMode = .CURVE
                }
            } label: {
                Image(systemName: "waveform.path")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(store.shapeToolMode == .CURVE ? .white : .primary)
                    .frame(width: 34, height: 32)
                    .background(store.shapeToolMode == .CURVE ? Color.accentColor : Color.clear)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)

            // 3. Rectangle mode
            Button {
                if store.shapeToolMode == .RECTANGLE {
                    showShapeOptionsPopover = true
                } else {
                    store.shapeToolMode = .RECTANGLE
                }
            } label: {
                Image(systemName: "square")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(store.shapeToolMode == .RECTANGLE ? .white : .primary)
                    .frame(width: 34, height: 32)
                    .background(store.shapeToolMode == .RECTANGLE ? Color.accentColor : Color.clear)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)

            // 4. Circle / Ellipse mode
            Button {
                if store.shapeToolMode == .ELLIPSE {
                    showShapeOptionsPopover = true
                } else {
                    store.shapeToolMode = .ELLIPSE
                }
            } label: {
                Image(systemName: "circle")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(store.shapeToolMode == .ELLIPSE ? .white : .primary)
                    .frame(width: 34, height: 32)
                    .background(store.shapeToolMode == .ELLIPSE ? Color.accentColor : Color.clear)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)

            // Curve name selector in the pen-slot area when CURVE mode is active
            if store.shapeToolMode == .CURVE {
                Divider().frame(height: 20)
                Button {
                    showCurvePresetPopover = true
                } label: {
                    HStack(spacing: 4) {
                        Text(store.shapeCurvePreset.shortLabelJa)
                            .font(.system(size: 12, weight: .semibold))
                            .lineLimit(1)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 9, weight: .bold))
                    }
                    .foregroundStyle(Color.accentColor)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 6)
                    .background(Color.accentColor.opacity(0.14))
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .popover(isPresented: $showCurvePresetPopover) {
                    curvePresetPopover
                }
            }

            Divider().frame(height: 20)

            // Numeric width readout (left of color dots; tap for meter-style width slider)
            Button {
                showShapeWidthPopover = true
            } label: {
                Text(String(format: "%.1fpt", store.penSettings.widthPt))
                    .font(.system(size: 11, weight: .semibold, design: .monospaced))
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .background(Color(.secondarySystemFill))
                    .clipShape(Capsule())
            }
            .buttonStyle(.plain)
            .popover(isPresented: $showShapeWidthPopover) {
                shapeWidthPopover
            }

            // Quick color dots
            ForEach(quickColors, id: \.self) { argb in
                let isSel = store.penSettings.colorArgb == argb
                Button {
                    store.penSettings.colorArgb = argb
                } label: {
                    Circle()
                        .fill(argb.swiftUIColor)
                        .frame(width: 20, height: 20)
                        .overlay(
                            Circle()
                                .stroke(isSel ? Color.accentColor : Color.primary.opacity(0.18), lineWidth: isSel ? 2.5 : 1)
                                .padding(-2)
                        )
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.16), radius: 8, y: 3)
        .popover(isPresented: $showShapeOptionsPopover) {
            shapeSettingsPopover
        }
        .offset(shapeBarOffset)
        .gesture(
            DragGesture()
                .onChanged { v in
                    let screenW = UIScreen.main.bounds.width
                    let screenH = UIScreen.main.bounds.height
                    let maxW = max(120, screenW * 0.44)
                    let maxH = max(160, screenH - 220)
                    let nx = min(maxW, max(-maxW, shapeBarDragBase.width + v.translation.width))
                    let ny = min(maxH, max(0, shapeBarDragBase.height + v.translation.height))
                    shapeBarOffset = CGSize(width: nx, height: ny)
                }
                .onEnded { _ in
                    shapeBarDragBase = shapeBarOffset
                }
        )
    }

    private var curvePresetPopover: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("変換する曲線を選択")
                .font(.caption.bold())
                .foregroundStyle(.secondary)
                .padding(.horizontal, 4)
            ScrollView {
                VStack(spacing: 4) {
                    ForEach(MathCurvePreset.allCases) { preset in
                        let isSel = store.shapeCurvePreset == preset
                        Button {
                            store.shapeCurvePreset = preset
                            showCurvePresetPopover = false
                        } label: {
                            HStack(spacing: 8) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(preset.shortLabelJa)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(isSel ? Color.accentColor : .primary)
                                    Text(preset.detailJa)
                                        .font(.system(size: 10))
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                if isSel {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(Color.accentColor)
                                }
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .background(isSel ? Color.accentColor.opacity(0.14) : Color(.secondarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .frame(maxHeight: 340)
        }
        .padding(12)
        .frame(width: 240)
    }

    private var shapeWidthPopover: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("線の太さ")
                    .font(.caption.bold())
                    .foregroundStyle(.secondary)
                Spacer()
                Text(String(format: "%.1f pt", store.penSettings.widthPt))
                    .font(.system(size: 13, weight: .bold, design: .monospaced))
                    .foregroundStyle(Color.accentColor)
            }
            // Live stroke width preview line
            RoundedRectangle(cornerRadius: store.penSettings.widthPt * 0.5)
                .fill(store.penSettings.colorArgb.swiftUIColor)
                .frame(height: max(1.5, min(16.0, store.penSettings.widthPt)))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)

            Slider(
                value: Binding(
                    get: { store.penSettings.widthPt },
                    set: { store.penSettings.widthPt = (round($0 * 2.0) / 2.0) }
                ),
                in: 0.5...16.0,
                step: 0.5
            )
            HStack {
                Text("0.5").font(.system(size: 10)).foregroundStyle(.secondary)
                Spacer()
                Text("4").font(.system(size: 10)).foregroundStyle(.secondary)
                Spacer()
                Text("8").font(.system(size: 10)).foregroundStyle(.secondary)
                Spacer()
                Text("12").font(.system(size: 10)).foregroundStyle(.secondary)
                Spacer()
                Text("16pt").font(.system(size: 10)).foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .frame(width: 230)
    }

    private var shapeSettingsPopover: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("図形ツール設定").font(.caption.bold()).foregroundStyle(.secondary)

            if store.shapeToolMode == .LINE_CURVE_ARROW {
                Text("矢印").font(.caption.bold()).foregroundStyle(.secondary)
                HStack(spacing: 8) {
                    ForEach(ShapeArrowMode.allCases) { am in
                        Button {
                            store.shapeArrowMode = am
                        } label: {
                            VStack(spacing: 4) {
                                Image(systemName: am.sfSymbol)
                                    .font(.system(size: 16, weight: .semibold))
                                Text(am.labelJa)
                                    .font(.system(size: 10, weight: .medium))
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(store.shapeArrowMode == am ? Color.accentColor.opacity(0.16) : Color(.secondarySystemBackground))
                            .foregroundStyle(store.shapeArrowMode == am ? Color.accentColor : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(store.shapeArrowMode == am ? Color.accentColor : Color.clear, lineWidth: 1.5)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            Toggle("閉じた図形を半透明で塗りつぶす", isOn: Binding(
                get: { store.preferences.autoFillClosedShapes },
                set: { v in store.updatePreferences { $0.autoFillClosedShapes = v } }
            ))
            .font(.subheadline)

            Divider()

            Text("線の種類").font(.caption.bold()).foregroundStyle(.secondary)
            Picker("", selection: $store.penSettings.lineStyle) {
                ForEach(StrokeLineStyle.allCases) { ls in Text(ls.labelJa).tag(ls) }
            }
            .pickerStyle(.segmented)

            Text("太さ: \(String(format: "%.1f", store.penSettings.widthPt)) pt").font(.caption.bold())
            Slider(value: $store.penSettings.widthPt, in: 0.5...12.0, step: 0.5)
        }
        .padding()
        .frame(width: 300)
    }

    // MARK: - Tool Bar (Pen, Highlighter, Eraser, Lasso, Text, Tape, Laser, Hand + Ruler, Image, Eyedropper, Sticker, ZoomBox)

    private var editorToolbar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(store.preferences.visibleToolOrder()) { tool in
                    let isSel = store.activeTool == tool
                    Button {
                        if tool == .PEN {
                            if isSel { showPenPopover = true } else { store.activeTool = .PEN }
                        } else if tool == .ERASER {
                            if isSel { showEraserPopover = true }
                            else { store.prevToolBeforeEraser = store.activeTool; store.activeTool = .ERASER }
                        } else if tool == .LASSO {
                            if isSel {
                                showLassoPopover = true
                            } else {
                                store.activeTool = .LASSO
                            }
                        } else if tool == .TEXT {
                            if isSel {
                                showTextPopover = true
                            } else {
                                store.activeTool = .TEXT
                            }
                        } else {
                            store.activeTool = tool
                        }
                    } label: {
                        HStack(spacing: 5) {
                            if tool == .TEXT {
                                HStack(alignment: .lastTextBaseline, spacing: -1) {
                                    Text("T").font(.system(size: 15, weight: .bold))
                                    Text("T").font(.system(size: 10, weight: .bold))
                                }
                            } else {
                                Image(systemName: tool.sfSymbol)
                                    .font(.system(size: 15, weight: .semibold))
                            }
                            if isSel {
                                Text(toolLabel(tool))
                                    .font(.caption.bold())
                            }
                        }
                        .padding(.horizontal, isSel ? 11 : 9)
                        .padding(.vertical, 7)
                        .background(isSel ? Color.accentColor : Color(.secondarySystemBackground))
                        .foregroundStyle(isSel ? Color.white : Color.primary)
                        .clipShape(Capsule())
                    }
                    .popover(
                        isPresented: tool == .PEN
                            ? $showPenPopover
                            : (tool == .ERASER
                                ? $showEraserPopover
                                : (tool == .LASSO
                                    ? $showLassoPopover
                                    : (tool == .TEXT ? $showTextPopover : .constant(false))))
                    ) {
                        if tool == .PEN { penSettingsPopover }
                        else if tool == .ERASER { eraserSettingsPopover }
                        else if tool == .LASSO { lassoSettingsPopover }
                        else { textSettingsPopover }
                    }

                    // Mask tape reveal-all / hide-all pills
                    if tool == .TAPE && isSel, let page = store.currentPage, !page.maskTapes.isEmpty {
                        Button {
                            store.setAllMaskTapesRevealed(true)
                        } label: {
                            Text("全開").font(.caption2.bold()).padding(.horizontal, 8).padding(.vertical, 6)
                                .background(Color(.secondarySystemBackground)).clipShape(Capsule())
                        }
                        Button {
                            store.setAllMaskTapesRevealed(false)
                        } label: {
                            Text("全隠").font(.caption2.bold()).padding(.horizontal, 8).padding(.vertical, 6)
                                .background(Color(.secondarySystemBackground)).clipShape(Capsule())
                        }
                    }
                }

                Divider().frame(height: 22)

                // Ruler Tool
                Button {
                    store.isRulerVisible.toggle()
                } label: {
                    Image(systemName: "ruler")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(store.isRulerVisible ? Color.accentColor : Color(.secondarySystemBackground))
                        .foregroundStyle(store.isRulerVisible ? Color.white : Color.primary)
                        .clipShape(Capsule())
                }

                // Image Insert Tool
                Button {
                    showPhotoPicker = true
                } label: {
                    Image(systemName: "photo.badge.plus")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(Color(.secondarySystemBackground))
                        .foregroundStyle(Color.primary)
                        .clipShape(Capsule())
                }

                // Smart Paste Tool (Auto-Link / URL Card / Image / Text)
                Button {
                    store.smartPasteFromClipboard()
                } label: {
                    Image(systemName: "doc.on.clipboard")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(Color(.secondarySystemBackground))
                        .foregroundStyle(Color.primary)
                        .clipShape(Capsule())
                }

                // Eyedropper Tool
                Button {
                    store.isEyedropperActive.toggle()
                    if store.isEyedropperActive { store.showBanner("ページ上の色したい場所をタップ") }
                } label: {
                    Image(systemName: "eyedropper")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(store.isEyedropperActive ? Color.accentColor : Color(.secondarySystemBackground))
                        .foregroundStyle(store.isEyedropperActive ? Color.white : Color.primary)
                        .clipShape(Capsule())
                }

                // Stickers Popover
                Button {
                    showStickerPopover = true
                } label: {
                    Image(systemName: "sparkles")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(Color(.secondarySystemBackground))
                        .foregroundStyle(Color.primary)
                        .clipShape(Capsule())
                }
                .popover(isPresented: $showStickerPopover) {
                    stickerPopoverView
                }

                // Zoom Writing Box Toggle
                Button {
                    store.isZoomBoxOpen.toggle()
                } label: {
                    Image(systemName: "plus.magnifyingglass")
                        .font(.system(size: 15, weight: .semibold))
                        .padding(.horizontal, 9).padding(.vertical, 7)
                        .background(store.isZoomBoxOpen ? Color.accentColor : Color(.secondarySystemBackground))
                        .foregroundStyle(store.isZoomBoxOpen ? Color.white : Color.primary)
                        .clipShape(Capsule())
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
        }
        .background(Color(.systemBackground))
        .overlay(Divider(), alignment: .bottom)
    }

    private func toolLabel(_ tool: ActiveTool) -> String {
        if tool == .PEN { return store.tr("pen_\(store.penSettings.penType.rawValue)") }
        if tool == .LASSO && store.lassoMode == .RECTANGLE { return "四角選択" }
        return store.tr("tool_\(tool.rawValue)")
    }

    // MARK: - Popovers (Pen, Eraser, Stickers)

    private var stickerPopoverView: some View {
        let presets: [(String, Int32)] = [
            ("★ 重要", .argb(0xFFDC2626)),
            ("✓ OK", .argb(0xFF15803D)),
            ("テストに出る!", .argb(0xFFEA580C)),
            ("復習", .argb(0xFF2563EB)),
            ("ポイント", .argb(0xFF7C3AED)),
            ("※注意", .argb(0xFFD97706)),
            ("？質問", .argb(0xFF0F766E)),
            ("◎ 完璧", .argb(0xFFDB2777)),
        ]
        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if !store.preferences.customStickers.isEmpty {
                    Text("マイステッカー").font(.caption.bold()).foregroundStyle(.secondary)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 95), spacing: 8)], spacing: 8) {
                        ForEach(store.preferences.customStickers) { st in
                            Button {
                                store.insertCustomSticker(st)
                                showStickerPopover = false
                            } label: {
                                Text(st.name)
                                    .font(.caption.bold())
                                    .lineLimit(1)
                                    .padding(.horizontal, 8).padding(.vertical, 7)
                                    .frame(maxWidth: .infinity)
                                    .background(Color.accentColor.opacity(0.14))
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                            .contextMenu {
                                Button(role: .destructive) {
                                    store.deleteCustomSticker(st.id)
                                } label: {
                                    Label("削除", systemImage: "trash")
                                }
                            }
                        }
                    }
                    Divider()
                }

                Text("テキストステッカー作成").font(.caption.bold()).foregroundStyle(.secondary)
                HStack(spacing: 6) {
                    TextField("文字を入力", text: $newTextStickerInput)
                        .textFieldStyle(.roundedBorder)
                        .font(.caption)
                    Button("追加") {
                        store.createTextSticker(name: newTextStickerInput, text: newTextStickerInput, colorArgb: store.penSettings.colorArgb)
                        newTextStickerInput = ""
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
                    .disabled(newTextStickerInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                Divider()
                Text("プリセット").font(.caption.bold()).foregroundStyle(.secondary)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 95), spacing: 8)], spacing: 8) {
                    ForEach(presets, id: \.0) { label, argb in
                        Button {
                            store.insertPresetSticker(label, colorArgb: argb)
                            showStickerPopover = false
                        } label: {
                            Text(label)
                                .font(.caption.bold())
                                .foregroundStyle(argb.swiftUIColor)
                                .padding(.horizontal, 10).padding(.vertical, 7)
                                .frame(maxWidth: .infinity)
                                .background(argb.swiftUIColor.opacity(0.12))
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                    }
                }
            }
            .padding()
        }
        .frame(width: 270, height: 340)
    }

    private var penSettingsPopover: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("ペン種類").font(.caption.bold()).foregroundStyle(.secondary)
            HStack(spacing: 6) {
                ForEach(PenType.allCases.filter(\.isDrawingPen)) { pt in
                    Button(store.tr("pen_\(pt.rawValue)")) {
                        store.penSettings.penType = pt
                    }
                    .buttonStyle(.bordered)
                    .tint(store.penSettings.penType == pt ? .accentColor : .secondary)
                }
            }

            Text("線の種類").font(.caption.bold()).foregroundStyle(.secondary)
            Picker("", selection: $store.penSettings.lineStyle) {
                ForEach(StrokeLineStyle.allCases) { ls in Text(ls.labelJa).tag(ls) }
            }
            .pickerStyle(.segmented)

            Text("太さ: \(String(format: "%.1f", store.penSettings.widthPt)) pt").font(.caption.bold())
            Slider(value: $store.penSettings.widthPt, in: 0.5...12.0, step: 0.2)

            let curStabCfg = store.preferences.stabilization(for: store.penSettings.penType)
            let stabPct = curStabCfg.percent
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("手ブレ補正（このペン専用）").font(.caption.bold()).foregroundStyle(.secondary)
                    Spacer()
                    Text(stabPct == 0 ? "0% (OFF)" : (stabPct == 100 ? "100% (MAX)" : "\(stabPct)%"))
                        .font(.caption.bold().monospacedDigit())
                        .foregroundStyle(Color.accentColor)
                }
                Slider(
                    value: Binding(
                        get: { Double(stabPct) },
                        set: { v in
                            let p = Int(round(v))
                            let curP = store.preferences.stabilization(for: store.penSettings.penType).pressureSensitivity
                            store.updatePreferences {
                                $0.penStabilizations[store.penSettings.penType.rawValue] = .fromPercent(p, preservingPressure: curP)
                            }
                        }
                    ),
                    in: 0...100,
                    step: 5
                )
                HStack {
                    Text("0%"); Spacer(); Text("25%"); Spacer(); Text("50%"); Spacer(); Text("75%"); Spacer(); Text("100%")
                }
                .font(.system(size: 9))
                .foregroundStyle(.secondary)
            }

            let pressPct = curStabCfg.pressurePercent
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("筆圧検知（このペン専用）").font(.caption.bold()).foregroundStyle(.secondary)
                    Spacer()
                    Text(pressPct == 0 ? "0% (OFF)" : (pressPct == 100 ? "100% (MAX)" : "\(pressPct)%"))
                        .font(.caption.bold().monospacedDigit())
                        .foregroundStyle(Color.accentColor)
                }
                Slider(
                    value: Binding(
                        get: { Double(pressPct) },
                        set: { v in
                            let sens = Double(Int(round(v))) / 100.0
                            store.updatePreferences { prefs in
                                var cfg = prefs.stabilization(for: store.penSettings.penType)
                                cfg.pressureSensitivity = sens
                                prefs.penStabilizations[store.penSettings.penType.rawValue] = cfg
                            }
                        }
                    ),
                    in: 0...100,
                    step: 5
                )
                HStack {
                    Text("0%"); Spacer(); Text("25%"); Spacer(); Text("50%"); Spacer(); Text("75%"); Spacer(); Text("100%")
                }
                .font(.system(size: 9))
                .foregroundStyle(.secondary)
            }

            Divider()
            Toggle("蛍光マーカーを直線に補正", isOn: $store.highlighterSettings.straightLineMode)
                .font(.caption.bold())
        }
        .padding()
        .frame(width: 320)
    }

    private var eraserSettingsPopover: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("消しゴムの種類").font(.caption.bold()).foregroundStyle(.secondary)
            ForEach(EraserMode.allCases) { mode in
                Button {
                    store.eraserMode = mode
                } label: {
                    HStack {
                        Text(mode.labelJa)
                        Spacer()
                        if store.eraserMode == mode { Image(systemName: "checkmark") }
                    }
                }
                .foregroundStyle(.primary)
            }
            Divider()
            Text("消しゴムサイズ: \(Int(store.eraserRadiusPt)) pt").font(.caption.bold())
            Slider(value: $store.eraserRadiusPt, in: 6...42, step: 2)
        }
        .padding()
        .frame(width: 250)
    }

    private var lassoSettingsPopover: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("投げ縄設定").font(.caption.bold()).foregroundStyle(.secondary)
            Picker("選択形状", selection: $store.lassoMode) {
                Text("フリーハンド").tag(LassoMode.FREEHAND)
                Text("四角形").tag(LassoMode.RECTANGLE)
            }
            .pickerStyle(.segmented)
            Divider()
            Toggle("全体を囲んだもののみ選択", isOn: Binding(
                get: { store.preferences.lassoRequireFullEnclosure },
                set: { v in
                    store.updatePreferences { $0.lassoRequireFullEnclosure = v }
                    store.showBanner(v ? "投げ縄: 全体を囲んだもののみ選択" : "投げ縄: 一部囲いでも選択")
                }
            ))
            .font(.subheadline)
        }
        .padding()
        .frame(width: 270)
    }

    private func adjustTextSpans(oldText: String, newText: String, spans: [TextStyleSpan]) -> [TextStyleSpan] {
        guard !spans.isEmpty else { return [] }
        let oldNs = oldText as NSString
        let newNs = newText as NSString
        let oldLen = oldNs.length
        let newLen = newNs.length
        let delta = newLen - oldLen
        var prefix = 0
        let minLen = min(oldLen, newLen)
        while prefix < minLen && oldNs.character(at: prefix) == newNs.character(at: prefix) {
            prefix += 1
        }
        var oldEnd = oldLen
        var newEnd = newLen
        while oldEnd > prefix && newEnd > prefix && oldNs.character(at: oldEnd - 1) == newNs.character(at: newEnd - 1) {
            oldEnd -= 1
            newEnd -= 1
        }
        return spans.compactMap { sp in
            var s = sp.start
            var e = sp.end
            if e <= prefix {
                // completely before edit
            } else if s >= oldEnd {
                s += delta
                e += delta
            } else {
                if s > prefix { s = min(newEnd, s) }
                if e >= oldEnd { e += delta } else { e = min(newEnd, e) }
            }
            s = max(0, min(newLen, s))
            e = max(0, min(newLen, e))
            guard e > s else { return nil }
            var copy = sp
            copy.start = s
            copy.end = e
            return copy
        }
    }

    private func updateTextStyle(_ mutate: (inout TextStyleSettings) -> Void) {
        let before = store.textSettings
        mutate(&store.textSettings)
        let after = store.textSettings

        let fontChanged = before.fontFamily != after.fontFamily
        let sizeChanged = before.fontSizePt != after.fontSizePt
        let colorChanged = before.colorArgb != after.colorArgb
        let boldChanged = before.isBold != after.isBold
        let italicChanged = before.isItalic != after.isItalic
        let underlineChanged = before.isUnderline != after.isUnderline
        let hasCharChange = fontChanged || sizeChanged || colorChanged || boldChanged || italicChanged || underlineChanged

        if var tb = store.editingTextBox {
            let nsLen = (tb.text as NSString).length
            let selStart = max(0, min(nsLen, textSelectedRange.location))
            let selEnd = max(selStart, min(nsLen, textSelectedRange.location + textSelectedRange.length))
            if selEnd > selStart && hasCharChange {
                // Apply ONLY to the blue selected text range!
                let span = TextStyleSpan(
                    start: selStart,
                    end: selEnd,
                    fontFamily: fontChanged ? after.fontFamily : nil,
                    fontSizePt: sizeChanged ? after.fontSizePt : nil,
                    colorArgb: colorChanged ? after.colorArgb : nil,
                    isBold: boldChanged ? after.isBold : nil,
                    isItalic: italicChanged ? after.isItalic : nil,
                    isUnderline: underlineChanged ? after.isUnderline : nil
                )
                tb.spans.append(span)
            } else {
                // No range selected -> apply to the entire text box
                if fontChanged { tb.fontFamily = after.fontFamily }
                if sizeChanged { tb.fontSizePt = after.fontSizePt }
                if colorChanged { tb.colorArgb = after.colorArgb }
                if boldChanged { tb.isBold = after.isBold }
                if italicChanged { tb.isItalic = after.isItalic }
                if underlineChanged { tb.isUnderline = after.isUnderline }
                tb.textAlign = after.textAlign
                tb.listStyle = after.listStyle
                tb.isVertical = after.isVertical
                if before.isVertical != after.isVertical {
                    let lines = tb.text.components(separatedBy: "\n")
                    if after.isVertical {
                        let maxChars = max(4, lines.map(\.count).max() ?? 4)
                        tb.height = max(tb.height, Double(maxChars) * tb.fontSizePt * 1.2 + 24)
                        tb.width = max(tb.width, Double(max(1, lines.count)) * tb.fontSizePt * 1.55 + 24)
                    }
                }
                if hasCharChange && !tb.spans.isEmpty {
                    tb.spans = tb.spans.compactMap { sp in
                        var s = sp
                        if fontChanged { s.fontFamily = nil }
                        if sizeChanged { s.fontSizePt = nil }
                        if colorChanged { s.colorArgb = nil }
                        if boldChanged { s.isBold = nil }
                        if italicChanged { s.isItalic = nil }
                        if underlineChanged { s.isUnderline = nil }
                        let hasAny = s.fontFamily != nil || s.fontSizePt != nil || s.colorArgb != nil || s.isBold != nil || s.isItalic != nil || s.isUnderline != nil
                        return hasAny ? s : nil
                    }
                }
            }
            store.editingTextBox = tb
            textFormatRevision &+= 1
        } else if let selId = store.selectedTextBoxId {
            // Also allow styling a selected TextBox directly
            store.mutateCurrentPage { p in
                if let idx = p.textBoxes.firstIndex(where: { $0.id == selId }) {
                    if fontChanged { p.textBoxes[idx].fontFamily = after.fontFamily }
                    if sizeChanged { p.textBoxes[idx].fontSizePt = after.fontSizePt }
                    if colorChanged { p.textBoxes[idx].colorArgb = after.colorArgb }
                    if boldChanged { p.textBoxes[idx].isBold = after.isBold }
                    if italicChanged { p.textBoxes[idx].isItalic = after.isItalic }
                    if underlineChanged { p.textBoxes[idx].isUnderline = after.isUnderline }
                    p.textBoxes[idx].textAlign = after.textAlign
                    p.textBoxes[idx].listStyle = after.listStyle
                    p.textBoxes[idx].isVertical = after.isVertical
                }
            }
        }
    }

    private var textSettingsPopover: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("テキスト設定").font(.caption.bold()).foregroundStyle(.secondary)
            Picker("フォント", selection: Binding(
                get: { store.textSettings.fontFamily },
                set: { v in updateTextStyle { $0.fontFamily = v } }
            )) {
                Text("ゴシック").tag("SYSTEM")
                Text("明朝").tag("SERIF")
                Text("丸文字").tag("ROUNDED")
                Text("等幅").tag("MONOSPACE")
            }
            .pickerStyle(.segmented)

            HStack {
                Text("文字サイズ: \(Int(store.textSettings.fontSizePt)) pt").font(.caption.bold())
                Spacer()
            }
            Slider(value: Binding(
                get: { store.textSettings.fontSizePt },
                set: { v in updateTextStyle { $0.fontSizePt = v } }
            ), in: 10...48, step: 1)

            HStack(spacing: 8) {
                Button { updateTextStyle { $0.isBold.toggle() } } label: {
                    Text("B").bold().frame(width: 32, height: 28)
                }
                .buttonStyle(.bordered)
                .tint(store.textSettings.isBold ? .accentColor : .secondary)

                Button { updateTextStyle { $0.isItalic.toggle() } } label: {
                    Text("I").italic().frame(width: 32, height: 28)
                }
                .buttonStyle(.bordered)
                .tint(store.textSettings.isItalic ? .accentColor : .secondary)

                Button { updateTextStyle { $0.isUnderline.toggle() } } label: {
                    Text("U").underline().frame(width: 32, height: 28)
                }
                .buttonStyle(.bordered)
                .tint(store.textSettings.isUnderline ? .accentColor : .secondary)

                Spacer()
                Toggle("縦書き", isOn: Binding(
                    get: { store.textSettings.isVertical },
                    set: { v in updateTextStyle { $0.isVertical = v } }
                ))
                .labelsHidden()
                Text("縦").font(.caption.bold())
            }

            Picker("箇条書き", selection: Binding(
                get: { store.textSettings.listStyle },
                set: { v in updateTextStyle { $0.listStyle = v } }
            )) {
                Text("なし").tag("NONE")
                Text("• 点").tag("BULLET")
                Text("1. 数字").tag("NUMBERED")
                Text("☐ チェック").tag("CHECKLIST")
            }
            .pickerStyle(.segmented)

            HStack(spacing: 8) {
                ForEach([Int32.argb(0xFF1A1C20), .argb(0xFFDC2626), .argb(0xFF2563EB), .argb(0xFF15803D), .argb(0xFF7C3AED), .argb(0xFFD97706)], id: \.self) { c in
                    Circle()
                        .fill(c.swiftUIColor)
                        .frame(width: 24, height: 24)
                        .overlay(Circle().stroke(store.textSettings.colorArgb == c ? Color.accentColor : Color.clear, lineWidth: 2.5))
                        .onTapGesture { updateTextStyle { $0.colorArgb = c } }
                }
            }
        }
        .padding()
        .frame(width: 300)
    }

    private var floatingTextBar: some View {
        HStack(spacing: 4) {
            // Drag handle to freely move the Text Menu Bar anywhere on screen!
            Image(systemName: "line.3.horizontal")
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(.secondary)
                .padding(.leading, 10)
                .padding(.trailing, 4)
                .padding(.vertical, 8)
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 2)
                        .onChanged { val in
                            let screen = UIScreen.main.bounds
                            let maxH = max(0, screen.height - 200)
                            let maxX = max(120, screen.width * 0.45)
                            textBarOffset = CGSize(
                                width: min(max(textBarDragBase.width + val.translation.width, -maxX), maxX),
                                height: min(max(textBarDragBase.height + val.translation.height, 0), maxH)
                            )
                        }
                        .onEnded { _ in
                            textBarDragBase = textBarOffset
                        }
                )
                .onTapGesture(count: 2) {
                    withAnimation(.spring(response: 0.25)) {
                        textBarOffset = .zero
                        textBarDragBase = .zero
                    }
                }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if store.editingTextBox == nil,
                       let selId = store.selectedTextBoxId,
                       let tb = store.currentPage?.textBoxes.first(where: { $0.id == selId }) {
                        Button {
                            store.textSettings.fontFamily = tb.fontFamily
                            store.textSettings.fontSizePt = tb.fontSizePt
                            store.textSettings.colorArgb = tb.colorArgb
                            store.textSettings.isBold = tb.isBold
                            store.textSettings.isItalic = tb.isItalic
                            store.textSettings.isUnderline = tb.isUnderline
                            store.textSettings.textAlign = tb.textAlign
                            store.textSettings.listStyle = tb.listStyle
                            store.textSettings.isVertical = tb.isVertical
                            store.editingTextBox = tb
                        } label: {
                            Image(systemName: "pencil")
                                .padding(5)
                                .background(Color.accentColor.opacity(0.15))
                                .foregroundStyle(Color.accentColor)
                                .clipShape(RoundedRectangle(cornerRadius: 6))
                        }
                        .accessibilityLabel("テキストを編集")
                    }

                    Menu {
                        Button("ゴシック") { updateTextStyle { $0.fontFamily = "SYSTEM" } }
                        Button("明朝") { updateTextStyle { $0.fontFamily = "SERIF" } }
                        Button("丸文字") { updateTextStyle { $0.fontFamily = "ROUNDED" } }
                        Button("等幅") { updateTextStyle { $0.fontFamily = "MONOSPACE" } }
                    } label: {
                        Text(store.textSettings.fontFamily == "SERIF" ? "明朝" : (store.textSettings.fontFamily == "ROUNDED" ? "丸" : (store.textSettings.fontFamily == "MONOSPACE" ? "等幅" : "ゴシック")))
                            .font(.caption.bold())
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(Color(.secondarySystemBackground))
                            .clipShape(Capsule())
                    }

                    Button { updateTextStyle { $0.fontSizePt = max(10, $0.fontSizePt - 2) } } label: {
                        Image(systemName: "minus.circle")
                    }
                    Text("\(Int(store.textSettings.fontSizePt))").font(.caption.bold().monospacedDigit())
                    Button { updateTextStyle { $0.fontSizePt = min(48, $0.fontSizePt + 2) } } label: {
                        Image(systemName: "plus.circle")
                    }

                    Divider().frame(height: 18)

                    Button { updateTextStyle { $0.isBold.toggle() } } label: {
                        Text("B").font(.caption.bold())
                            .padding(.horizontal, 6).padding(.vertical, 4)
                            .background(store.textSettings.isBold ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.isBold ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Button { updateTextStyle { $0.isItalic.toggle() } } label: {
                        Text("I").font(.caption.italic())
                            .padding(.horizontal, 6).padding(.vertical, 4)
                            .background(store.textSettings.isItalic ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.isItalic ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Button { updateTextStyle { $0.isUnderline.toggle() } } label: {
                        Text("U").font(.caption).underline()
                            .padding(.horizontal, 6).padding(.vertical, 4)
                            .background(store.textSettings.isUnderline ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.isUnderline ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Button { updateTextStyle { $0.isVertical.toggle() } } label: {
                        Text("縦").font(.caption.bold())
                            .padding(.horizontal, 6).padding(.vertical, 4)
                            .background(store.textSettings.isVertical ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.isVertical ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }

                    Divider().frame(height: 18)

                    Button { updateTextStyle { $0.listStyle = $0.listStyle == "BULLET" ? "NONE" : "BULLET" } } label: {
                        Image(systemName: "list.bullet")
                            .padding(5)
                            .background(store.textSettings.listStyle == "BULLET" ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.listStyle == "BULLET" ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Button { updateTextStyle { $0.listStyle = $0.listStyle == "NUMBERED" ? "NONE" : "NUMBERED" } } label: {
                        Image(systemName: "list.number")
                            .padding(5)
                            .background(store.textSettings.listStyle == "NUMBERED" ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.listStyle == "NUMBERED" ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Button { updateTextStyle { $0.listStyle = $0.listStyle == "CHECKLIST" ? "NONE" : "CHECKLIST" } } label: {
                        Image(systemName: "checklist")
                            .padding(5)
                            .background(store.textSettings.listStyle == "CHECKLIST" ? Color.accentColor : Color.clear)
                            .foregroundStyle(store.textSettings.listStyle == "CHECKLIST" ? .white : .primary)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }

                    Divider().frame(height: 18)

                    ForEach([Int32.argb(0xFF1A1C20), .argb(0xFFDC2626), .argb(0xFF2563EB), .argb(0xFF15803D), .argb(0xFF7C3AED)], id: \.self) { c in
                        Circle()
                            .fill(c.swiftUIColor)
                            .frame(width: 20, height: 20)
                            .overlay(Circle().stroke(store.textSettings.colorArgb == c ? Color.accentColor : Color.white, lineWidth: 2))
                            .onTapGesture { updateTextStyle { $0.colorArgb = c } }
                    }

                    if store.editingTextBox != nil {
                        if textSelectedRange.length > 0 {
                            Text("選択中")
                                .font(.caption2.bold())
                                .padding(.horizontal, 6)
                                .padding(.vertical, 3)
                                .background(Color.accentColor.opacity(0.18))
                                .foregroundStyle(Color.accentColor)
                                .clipShape(Capsule())
                        }
                        Button {
                            textSelectedRange = NSRange(location: 0, length: 0)
                            store.commitEditingTextBox()
                        } label: {
                            Image(systemName: "checkmark.circle.fill")
                                .foregroundStyle(Color.accentColor)
                        }
                    }
                }
                .font(.system(size: 14, weight: .semibold))
                .padding(.trailing, 12)
                .padding(.vertical, 7)
            }
        }
        .frame(maxWidth: min(640, UIScreen.main.bounds.width - 20))
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
    }

    private func inlineTextEditorCard(width: CGFloat, minHeight: CGFloat, zoomScale: CGFloat) -> some View {
        let tb = store.editingTextBox ?? TextBoxItem(text: "", x: 0, y: 0)
        let lines = tb.text.components(separatedBy: "\n")
        let lineCount = max(1, lines.count)
        let maxChars = max(1, lines.map(\.count).max() ?? 1)
        let estH: CGFloat = tb.isVertical
            ? CGFloat(max(4, maxChars)) * CGFloat(tb.fontSizePt) * zoomScale * 1.18 + 20
            : CGFloat(lineCount) * CGFloat(tb.fontSizePt) * zoomScale * 1.45 + 16
        let editorHeight = max(minHeight, estH)
        return ZStack(alignment: .topLeading) {
            // Live Vertical Text Preview directly inside the box while editing!
            if tb.isVertical && !tb.text.isEmpty {
                let design: Font.Design = tb.fontFamily == "SERIF" ? .serif : (tb.fontFamily == "ROUNDED" ? .rounded : (tb.fontFamily == "MONOSPACE" ? .monospaced : .default))
                HStack(alignment: .top, spacing: CGFloat(tb.fontSizePt * 0.35) * zoomScale) {
                    Spacer(minLength: 0)
                    ForEach(Array(lines.enumerated().reversed()), id: \.offset) { _, colLine in
                        VStack(spacing: CGFloat(tb.fontSizePt * 0.12) * zoomScale) {
                            ForEach(Array(colLine.enumerated()), id: \.offset) { _, ch in
                                Text(String(ch))
                                    .font(.system(size: CGFloat(tb.fontSizePt) * zoomScale, weight: tb.isBold ? .bold : .regular, design: design))
                                    .foregroundStyle(tb.colorArgb.swiftUIColor)
                            }
                        }
                    }
                }
                .frame(width: width, height: editorHeight, alignment: .topTrailing)
                .allowsHitTesting(false)
            }

            RichInlineTextView(
                item: tb,
                fontScale: zoomScale,
                formatRevision: textFormatRevision,
                selectedRange: $textSelectedRange,
                onTextChanged: { newVal in
                    guard var cur = store.editingTextBox else { return }
                    let oldVal = cur.text
                    cur.spans = adjustTextSpans(oldText: oldVal, newText: newVal, spans: cur.spans)
                    cur.text = newVal
                    let newLines = newVal.components(separatedBy: "\n")
                    if cur.isVertical {
                        let mc = max(4, newLines.map(\.count).max() ?? 4)
                        cur.height = max(cur.height, Double(mc) * cur.fontSizePt * 1.2 + 24)
                    } else {
                        cur.height = max(cur.height, Double(max(1, newLines.count)) * cur.fontSizePt * 1.45 + 14)
                    }
                    store.editingTextBox = cur
                }
            )
            .opacity(tb.isVertical && !tb.text.isEmpty ? 0.04 : 1.0)
            .frame(width: width, height: editorHeight)
            .background(Color.clear)
            .overlay(
                Rectangle()
                    .strokeBorder(Color.accentColor, lineWidth: 1.2)
            )

            // Word-style top-center move handle (1:1 smooth anchor drag!)
            Capsule()
                .fill(Color.accentColor)
                .frame(width: 32, height: 6)
                .padding(.vertical, 8)
                .contentShape(Rectangle())
                .position(x: width * 0.5, y: -8)
                .gesture(
                    DragGesture(minimumDistance: 1)
                        .onChanged { val in
                            guard var cur = store.editingTextBox else { return }
                            if tbMoveStart == nil, let vr = store.selectedTextBoxViewRect {
                                tbMoveStart = (cur.x, cur.y, vr)
                            }
                            guard let start = tbMoveStart else { return }
                            let dxPt = Double(val.translation.width / max(0.25, zoomScale))
                            let dyPt = Double(val.translation.height / max(0.25, zoomScale))
                            cur.x = max(0, start.x + dxPt)
                            cur.y = max(0, start.y + dyPt)
                            store.editingTextBox = cur
                            store.selectedTextBoxViewRect = CGRect(
                                x: start.vr.origin.x + val.translation.width,
                                y: start.vr.origin.y + val.translation.height,
                                width: start.vr.width,
                                height: start.vr.height
                            )
                        }
                        .onEnded { _ in tbMoveStart = nil }
                )

            // Word-style right-edge width resize handle (1:1 smooth anchor drag!)
            Circle()
                .fill(Color.white)
                .overlay(Circle().stroke(Color.accentColor, lineWidth: 1.5))
                .frame(width: 12, height: 12)
                .padding(8)
                .contentShape(Rectangle())
                .position(x: width, y: editorHeight * 0.5)
                .gesture(
                    DragGesture(minimumDistance: 1)
                        .onChanged { val in
                            guard var cur = store.editingTextBox else { return }
                            if tbResizeStart == nil, let vr = store.selectedTextBoxViewRect {
                                tbResizeStart = (cur.width, vr)
                            }
                            guard let start = tbResizeStart else { return }
                            let dwPt = Double(val.translation.width / max(0.25, zoomScale))
                            let newW = max(70, min(800, start.w + dwPt))
                            cur.width = newW
                            store.editingTextBox = cur
                            store.selectedTextBoxViewRect = CGRect(
                                x: start.vr.origin.x,
                                y: start.vr.origin.y,
                                width: CGFloat(newW) * zoomScale,
                                height: start.vr.height
                            )
                        }
                        .onEnded { _ in tbResizeStart = nil }
                )

            // Visual Word-style corner dots (non-blocking)
            let corners: [CGPoint] = [
                CGPoint(x: 0, y: 0),
                CGPoint(x: width, y: 0),
                CGPoint(x: 0, y: editorHeight),
                CGPoint(x: width, y: editorHeight)
            ]
            ForEach(0..<corners.count, id: \.self) { idx in
                Circle()
                    .fill(Color.white)
                    .overlay(Circle().stroke(Color.accentColor, lineWidth: 1.3))
                    .frame(width: 8, height: 8)
                    .position(corners[idx])
                    .allowsHitTesting(false)
            }
        }
        .frame(width: width, height: editorHeight)
    }

    // MARK: - Full Lasso Action Bar

    private var lassoActionBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 14) {
                Button {
                    store.cropSelectionAndPasteAsImage()
                } label: { Image(systemName: "camera.viewfinder") }
                    .accessibilityLabel("スクショ貼付")

                Button {
                    store.copyLassoScreenshotToClipboard()
                } label: { Image(systemName: "doc.on.clipboard") }
                    .accessibilityLabel("コピー")

                if store.selection.hasElements {
                    Button {
                        store.duplicateLassoSelection()
                    } label: { Image(systemName: "plus.square.on.square") }
                        .accessibilityLabel("複製")

                    Button {
                        store.scaleLassoSelectionByFactor(0.8)
                    } label: { Image(systemName: "minus.magnifyingglass") }
                        .accessibilityLabel("縮小")

                    Button {
                        store.scaleLassoSelectionByFactor(1.25)
                    } label: { Image(systemName: "plus.magnifyingglass") }
                        .accessibilityLabel("拡大")

                    Button {
                        let sel = store.selection
                        let gid = UUID().uuidString
                        store.mutateCurrentPage(pushUndo: true) { p in
                            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) { p.strokes[i].groupId = gid }
                            for i in p.images.indices where sel.imageIds.contains(p.images[i].id) { p.images[i].groupId = gid }
                            for i in p.textBoxes.indices where sel.textBoxIds.contains(p.textBoxes[i].id) { p.textBoxes[i].groupId = gid }
                        }
                        store.showBanner("グループ化しました")
                    } label: { Image(systemName: "rectangle.3.group") }
                        .accessibilityLabel("グループ化")

                    Button {
                        store.ungroupLassoSelection()
                    } label: { Image(systemName: "rectangle.3.group.bubble.left") }
                        .accessibilityLabel("グループ解除")

                    Button {
                        let sel = store.selection
                        let newColor = store.penSettings.colorArgb
                        store.mutateCurrentPage(pushUndo: true) { p in
                            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) { p.strokes[i].colorArgb = newColor }
                        }
                        store.showBanner("選択中の色を変更しました")
                    } label: { Image(systemName: "paintpalette") }
                        .accessibilityLabel("色変更")

                    if !store.selection.strokeIds.isEmpty {
                        Menu {
                            ForEach([0.8, 1.5, 2.5, 4.0, 6.0], id: \.self) { w in
                                Button("\(String(format: "%.1f", w)) pt") {
                                    store.restyleLassoSelectionWidth(w)
                                }
                            }
                        } label: {
                            Image(systemName: "lineweight")
                        }
                        .accessibilityLabel("太さ")
                    }

                    Menu {
                        ForEach(LayerOrderAction.allCases, id: \.self) { act in
                            Button(act.labelJa) { store.reorderLassoSelectionLayer(act) }
                        }
                    } label: {
                        Image(systemName: "square.3.layers.3d")
                    }
                    .accessibilityLabel("レイヤー順序")

                    Button {
                        store.recognizeLassoToText()
                    } label: { Image(systemName: "text.viewfinder") }
                        .accessibilityLabel("文字変換")

                    if store.selection.imageIds.count == 1,
                       let imgId = store.selection.imageIds.first,
                       let page = store.currentPage,
                       let imgItem = page.images.first(where: { $0.id == imgId }) {
                        Button {
                            store.croppingImageItem = imgItem
                        } label: { Image(systemName: "crop") }
                            .accessibilityLabel("トリミング")
                    }

                    if !store.selection.strokeIds.isEmpty {
                        Button {
                            stickerNameInput = ""
                            showSaveStickerAlert = true
                        } label: { Image(systemName: "sparkles") }
                            .accessibilityLabel("ステッカー登録")
                    }

                    Button(role: .destructive) {
                        let sel = store.selection
                        store.mutateCurrentPage(pushUndo: true) { p in
                            p.strokes.removeAll { sel.strokeIds.contains($0.id) }
                            p.images.removeAll { sel.imageIds.contains($0.id) }
                            p.textBoxes.removeAll { sel.textBoxIds.contains($0.id) }
                        }
                        store.selection = LassoSelection()
                    } label: { Image(systemName: "trash") }
                        .accessibilityLabel("削除")
                }

                Button { store.selection = LassoSelection() } label: { Image(systemName: "xmark") }
                    .accessibilityLabel("選択解除")
            }
            .font(.system(size: 15, weight: .semibold))
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
        }
        .frame(maxWidth: min(560, UIScreen.main.bounds.width - 24))
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
    }

    // MARK: - Page List Sidebar (with Rotate 90°, Reorder, Bookmarks)

    private func pageSidebarView(notebook: Notebook) -> some View {
        let indices: [Int] = notebook.pages.indices.filter { idx in
            !showBookmarksOnly || notebook.pages[idx].isBookmarked
        }
        return VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text("ページ (\(notebook.pages.count))").font(.subheadline.bold())
                Spacer()
                Button {
                    showBookmarksOnly.toggle()
                } label: {
                    Image(systemName: showBookmarksOnly ? "bookmark.fill" : "bookmark")
                        .foregroundStyle(showBookmarksOnly ? Color.orange : Color.secondary)
                }
                Button(isSidebarSelectMode ? "完了" : "選択") {
                    isSidebarSelectMode.toggle()
                    selectedPageIndices.removeAll()
                }
                .font(.caption.bold())
                Button { store.showPageSidebar = false } label: { Image(systemName: "xmark") }
            }
            .padding(12)
            .background(Color(.secondarySystemBackground))

            if isSidebarSelectMode && !selectedPageIndices.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        Button("複製") {
                            store.duplicatePages(at: selectedPageIndices)
                            selectedPageIndices.removeAll()
                            isSidebarSelectMode = false
                        }
                        Button("90°回転") {
                            store.rotatePages90(at: selectedPageIndices)
                        }
                        Button("PDF書き出し") {
                            if let pdfUrl = store.repository.exportNotebookAsPdf(notebook, pageIndices: selectedPageIndices.sorted(), includePaperBackground: exportIncludePaper) {
                                sharePayload = SharePayload(items: [pdfUrl])
                            }
                        }
                        Button("削除", role: .destructive) {
                            store.deletePages(at: selectedPageIndices)
                            selectedPageIndices.removeAll()
                            isSidebarSelectMode = false
                        }
                    }
                    .font(.caption.bold())
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                }
            }

            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(indices, id: \.self) { idx in
                        let page = notebook.pages[idx]
                        let isCur = idx == store.currentPageIndex
                        let isChecked = selectedPageIndices.contains(idx)
                        HStack(spacing: 8) {
                            if isSidebarSelectMode {
                                Image(systemName: isChecked ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(isChecked ? Color.accentColor : .secondary)
                            }
                            if let thumb = store.repository.renderPageImage(notebook, pageIndex: idx, scale: 0.25) {
                                Image(uiImage: thumb)
                                    .resizable()
                                    .scaledToFit()
                                    .frame(width: 52, height: 68)
                                    .clipShape(RoundedRectangle(cornerRadius: 6))
                                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(isCur ? Color.accentColor : Color.gray.opacity(0.3), lineWidth: isCur ? 2 : 1))
                            }
                            VStack(alignment: .leading, spacing: 4) {
                                Text("P.\(idx + 1)")
                                    .font(.subheadline.weight(isCur ? .bold : .regular))
                                if !page.bookmarkTitle.isEmpty {
                                    Text(page.bookmarkTitle).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                                }
                                HStack(spacing: 6) {
                                    Button {
                                        store.togglePageBookmark(at: idx)
                                    } label: {
                                        Image(systemName: page.isBookmarked ? "bookmark.fill" : "bookmark")
                                            .font(.caption)
                                            .foregroundStyle(page.isBookmarked ? Color.orange : Color.secondary)
                                    }
                                    Button {
                                        bookmarkRenamePageIdx = idx
                                        bookmarkTitleInput = page.bookmarkTitle
                                    } label: {
                                        Image(systemName: "tag").font(.caption2)
                                    }
                                    Button {
                                        store.insertPageAfter(idx)
                                    } label: {
                                        Image(systemName: "plus.square").font(.caption2)
                                    }
                                    if idx > 0 {
                                        Button { store.movePage(from: idx, to: idx - 1) } label: {
                                            Image(systemName: "arrow.up").font(.caption2)
                                        }
                                    }
                                    if idx < notebook.pages.count - 1 {
                                        Button { store.movePage(from: idx, to: idx + 1) } label: {
                                            Image(systemName: "arrow.down").font(.caption2)
                                        }
                                    }
                                }
                            }
                            Spacer()
                        }
                        .padding(8)
                        .background(isCur ? Color.accentColor.opacity(0.12) : Color.clear)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .onTapGesture {
                            if isSidebarSelectMode {
                                if isChecked { selectedPageIndices.remove(idx) } else { selectedPageIndices.insert(idx) }
                            } else {
                                store.selectPage(idx)
                                store.showPageSidebar = false
                            }
                        }
                        .onLongPressGesture {
                            isSidebarSelectMode = true
                            selectedPageIndices.insert(idx)
                        }
                    }
                }
                .padding(10)
            }
        }
        .frame(width: 245)
        .background(.regularMaterial)
        .shadow(color: .black.opacity(0.18), radius: 12, x: 4)
    }

    // MARK: - Step 1: Quick Export / Print Menu Sheet

    private var exportMenuSheetView: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("書き出す")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 4)

                    VStack(spacing: 0) {
                        Button {
                            guard let nb = store.currentNotebook else { return }
                            exportScopeAll = false
                            exportFileName = "\(nb.title)_P\(store.currentPageIndex + 1)"
                            pendingExportMenuAction = { showExportSheet = true }
                            showExportMenuSheet = false
                        } label: {
                            HStack(spacing: 14) {
                                Image(systemName: "doc.badge.arrow.up")
                                    .font(.system(size: 19, weight: .medium))
                                    .frame(width: 26)
                                Text("このページを書き出す")
                                    .font(.body)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                            .foregroundStyle(.primary)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 15)
                        }

                        Divider().padding(.leading, 56)

                        Button {
                            guard let nb = store.currentNotebook else { return }
                            exportScopeAll = true
                            exportRangeStart = 1
                            exportRangeEnd = nb.pages.count
                            exportFileName = nb.title
                            pendingExportMenuAction = { showExportSheet = true }
                            showExportMenuSheet = false
                        } label: {
                            HStack(spacing: 14) {
                                Image(systemName: "book.closed")
                                    .font(.system(size: 19, weight: .medium))
                                    .frame(width: 26)
                                Text("すべてを書き出す")
                                    .font(.body)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                            .foregroundStyle(.primary)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 15)
                        }

                        Divider().padding(.leading, 56)

                        Button {
                            guard let nb = store.currentNotebook else { return }
                            pendingExportMenuAction = {
                                let ok = store.repository.printNotebook(
                                    nb,
                                    includePaperBackground: exportIncludePaper,
                                    includeAnnotations: exportIncludeAnnotations
                                )
                                if !ok {
                                    store.showBanner("プリントを開始できませんでした")
                                }
                            }
                            showExportMenuSheet = false
                        } label: {
                            HStack(spacing: 14) {
                                Image(systemName: "printer")
                                    .font(.system(size: 19, weight: .medium))
                                    .frame(width: 26)
                                Text("プリント")
                                    .font(.body)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                            .foregroundStyle(.primary)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 15)
                        }
                    }
                    .background(Color(.secondarySystemGroupedBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
                .padding(18)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("書き出す")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(store.tr("close")) { showExportMenuSheet = false }
                }
            }
        }
    }

    // MARK: - Step 2: Export Detail Sheet (PDF / Image + Options)

    private func executeDetailedExport() {
        guard let nb = store.currentNotebook else { return }
        let maxP = max(1, nb.pages.count)
        let indices: [Int]
        if exportScopeAll {
            let s = max(1, min(maxP, exportRangeStart)) - 1
            let e = max(s, min(maxP, exportRangeEnd) - 1)
            indices = Array(s...e)
        } else {
            indices = [store.currentPageIndex]
        }

        if exportIsPdf {
            if let pdfUrl = store.repository.exportNotebookAsPdf(
                nb,
                pageIndices: indices,
                includePaperBackground: exportIncludePaper,
                includeAnnotations: exportIncludeAnnotations,
                customFileName: exportFileName,
                flattened: exportPdfFlattened,
                includeSearchableOcr: exportPdfSearchableOcr
            ) {
                pendingShareAfterExport = SharePayload(items: [pdfUrl])
                showExportSheet = false
            }
        } else {
            let urls = store.repository.exportPagesAsImages(
                nb,
                pageIndices: indices,
                asJpeg: exportImageAsJpeg,
                packAsZip: indices.count > 1 && exportImagesAsZip,
                scale: indices.count == 1 ? 3.0 : 2.5,
                includePaperBackground: exportIncludePaper,
                includeAnnotations: exportIncludeAnnotations,
                customFileName: exportFileName
            )
            if !urls.isEmpty {
                pendingShareAfterExport = SharePayload(items: urls)
                showExportSheet = false
            }
        }
    }

    private var exportSheetView: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    // Format selector cards (PDF / Image)
                    HStack(spacing: 12) {
                        Button {
                            withAnimation(.easeInOut(duration: 0.15)) { exportIsPdf = true }
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("PDF")
                                    .font(.headline.weight(.bold))
                                    .foregroundStyle(exportIsPdf ? Color(red: 0.78, green: 0.24, blue: 0.16) : .primary)
                                Text(exportPdfFlattened ? "フラット化済み" : "ベクター（編集可）")
                                    .font(.caption)
                                    .foregroundStyle(exportIsPdf ? Color(red: 0.78, green: 0.24, blue: 0.16).opacity(0.85) : .secondary)
                                Spacer(minLength: 10)
                                HStack {
                                    Spacer()
                                    Image(systemName: "doc.richtext")
                                        .font(.system(size: 24))
                                        .foregroundStyle(exportIsPdf ? Color(red: 0.78, green: 0.24, blue: 0.16) : .secondary)
                                }
                            }
                            .padding(14)
                            .frame(maxWidth: .infinity, minHeight: 96, alignment: .topLeading)
                            .background(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .fill(exportIsPdf ? Color(red: 0.78, green: 0.24, blue: 0.16).opacity(0.11) : Color(.secondarySystemGroupedBackground))
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .stroke(exportIsPdf ? Color(red: 0.78, green: 0.24, blue: 0.16) : Color.secondary.opacity(0.22), lineWidth: exportIsPdf ? 1.8 : 1)
                            )
                        }
                        .buttonStyle(.plain)

                        Button {
                            withAnimation(.easeInOut(duration: 0.15)) { exportIsPdf = false }
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("イメージ")
                                    .font(.headline.weight(.bold))
                                    .foregroundStyle(!exportIsPdf ? Color.accentColor : .primary)
                                Text(exportImageAsJpeg ? "JPEG" : "PNG")
                                    .font(.caption)
                                    .foregroundStyle(!exportIsPdf ? Color.accentColor.opacity(0.85) : .secondary)
                                Spacer(minLength: 10)
                                HStack {
                                    Spacer()
                                    Image(systemName: "photo")
                                        .font(.system(size: 24))
                                        .foregroundStyle(!exportIsPdf ? Color.accentColor : .secondary)
                                }
                            }
                            .padding(14)
                            .frame(maxWidth: .infinity, minHeight: 96, alignment: .topLeading)
                            .background(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .fill(!exportIsPdf ? Color.accentColor.opacity(0.11) : Color(.secondarySystemGroupedBackground))
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .stroke(!exportIsPdf ? Color.accentColor : Color.secondary.opacity(0.22), lineWidth: !exportIsPdf ? 1.8 : 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }

                    Text(
                        exportIsPdf
                        ? (exportPdfFlattened
                           ? "ページ内容を1つのレイヤーとして固定し、他のビューアでも崩れにくく保存します。"
                           : "手書きやテキストをベクターデータとして保持したまま高精細PDFとして保存します。")
                        : "高画質な画像ファイル（PNG / JPEG）として書き出します。"
                    )
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .multilineTextAlignment(.center)

                    // Collapsible options toggle
                    Button {
                        withAnimation(.easeInOut(duration: 0.18)) { exportShowOptions.toggle() }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: exportShowOptions ? "chevron.up" : "chevron.down")
                                .font(.caption.weight(.semibold))
                            Text(exportShowOptions ? "オプションを隠す" : "オプションを表示")
                                .font(.subheadline.weight(.medium))
                        }
                        .foregroundStyle(Color.accentColor)
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.plain)

                    if exportShowOptions {
                        // Filename field
                        VStack(alignment: .leading, spacing: 6) {
                            Text("ファイル名")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                                .padding(.horizontal, 4)
                            TextField("ファイル名を入力", text: $exportFileName)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 12)
                                .background(Color(.secondarySystemGroupedBackground))
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }

                        // Options grouped card
                        VStack(alignment: .leading, spacing: 6) {
                            Text("オプション")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                                .padding(.horizontal, 4)

                            VStack(spacing: 0) {
                                Toggle("ページ背景を含める", isOn: $exportIncludePaper)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 12)

                                Divider().padding(.leading, 16)

                                Toggle("注釈を含める", isOn: $exportIncludeAnnotations)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 12)

                                if exportIsPdf {
                                    Divider().padding(.leading, 16)

                                    HStack {
                                        Text("PDFデータフォーマット")
                                        Spacer()
                                        Menu {
                                            Button {
                                                exportPdfFlattened = true
                                            } label: {
                                                Label("フラット化済み", systemImage: exportPdfFlattened ? "checkmark" : "")
                                            }
                                            Button {
                                                exportPdfFlattened = false
                                            } label: {
                                                Label("ベクター（編集可）", systemImage: !exportPdfFlattened ? "checkmark" : "")
                                            }
                                        } label: {
                                            HStack(spacing: 4) {
                                                Text(exportPdfFlattened ? "フラット化済み" : "ベクター（編集可）")
                                                    .foregroundStyle(.secondary)
                                                Image(systemName: "chevron.right")
                                                    .font(.caption.weight(.semibold))
                                                    .foregroundStyle(.tertiary)
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 13)

                                    Divider().padding(.leading, 16)

                                    Toggle("手書き認識をオンにする", isOn: $exportPdfSearchableOcr)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 12)
                                } else {
                                    Divider().padding(.leading, 16)

                                    HStack {
                                        Text("画像フォーマット")
                                        Spacer()
                                        Picker("", selection: $exportImageAsJpeg) {
                                            Text("PNG").tag(false)
                                            Text("JPEG").tag(true)
                                        }
                                        .pickerStyle(.segmented)
                                        .frame(width: 140)
                                    }
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 10)

                                    if exportScopeAll, let nb = store.currentNotebook, nb.pages.count > 1 {
                                        Divider().padding(.leading, 16)
                                        Toggle("まとめて ZIP で出力", isOn: $exportImagesAsZip)
                                            .padding(.horizontal, 16)
                                            .padding(.vertical, 12)
                                    }
                                }

                                if exportScopeAll, let nb = store.currentNotebook, nb.pages.count > 1 {
                                    let maxP = nb.pages.count
                                    Divider().padding(.leading, 16)
                                    Stepper("開始ページ: P.\(min(maxP, max(1, exportRangeStart)))", value: $exportRangeStart, in: 1...maxP)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 10)
                                    Divider().padding(.leading, 16)
                                    Stepper("終了ページ: P.\(min(maxP, max(exportRangeStart, exportRangeEnd)))", value: $exportRangeEnd, in: max(1, exportRangeStart)...maxP)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 10)
                                }
                            }
                            .background(Color(.secondarySystemGroupedBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        }
                    }

                    // Primary Export button + optional Clipboard Copy for single image
                    VStack(spacing: 10) {
                        Button {
                            executeDetailedExport()
                        } label: {
                            HStack {
                                Image(systemName: "square.and.arrow.up")
                                Text("書き出す")
                                    .fontWeight(.semibold)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                        }
                        .buttonStyle(.borderedProminent)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                        if !exportIsPdf && !exportScopeAll {
                            Button {
                                if let nb = store.currentNotebook,
                                   let img = store.repository.renderPageImage(nb, pageIndex: store.currentPageIndex, scale: 3.0, includePaperBackground: exportIncludePaper, includeAnnotations: exportIncludeAnnotations) {
                                    UIPasteboard.general.image = img
                                    showExportSheet = false
                                    store.showBanner("現在のページをクリップボードにコピーしました")
                                }
                            } label: {
                                Label("クリップボードにコピー", systemImage: "doc.on.clipboard")
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                            }
                            .buttonStyle(.bordered)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }
                    .padding(.top, 4)
                }
                .padding(18)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(exportScopeAll ? "すべてを書き出す" : "このページを書き出す")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(store.tr("close")) { showExportSheet = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("書き出す") { executeDetailedExport() }
                        .font(.body.weight(.semibold))
                }
            }
        }
    }

    // MARK: - Presentation Mode Mirroring Sheet

    private var presentationModeSheetView: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("プレゼンテーションモード")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 4)

                    VStack(spacing: 0) {
                        ForEach(Array(PresentationMirrorMode.allCases.enumerated()), id: \.element.id) { idx, mode in
                            Button {
                                store.presentationMirrorMode = mode
                                if mode == .fullPage {
                                    store.fitResetTrigger += 1
                                }
                                if !store.isPresentation {
                                    store.isPresentation = true
                                }
                            } label: {
                                HStack(alignment: .center, spacing: 14) {
                                    Image(systemName: mode.systemImage)
                                        .font(.system(size: 20, weight: .medium))
                                        .frame(width: 28)
                                        .foregroundStyle(.primary)
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(mode.titleJa)
                                            .font(.body.weight(.medium))
                                            .foregroundStyle(.primary)
                                            .multilineTextAlignment(.leading)
                                        Text(mode.subtitleJa)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .multilineTextAlignment(.leading)
                                    }
                                    Spacer(minLength: 8)
                                    if store.presentationMirrorMode == mode {
                                        Image(systemName: "checkmark")
                                            .font(.body.weight(.semibold))
                                            .foregroundStyle(Color.accentColor)
                                    }
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 14)
                            }
                            .buttonStyle(.plain)

                            if idx < PresentationMirrorMode.allCases.count - 1 {
                                Divider().padding(.leading, 58)
                            }
                        }
                    }
                    .background(Color(.secondarySystemGroupedBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                    Button {
                        if store.isPresentation {
                            store.isPresentation = false
                        } else {
                            if store.presentationMirrorMode == .fullPage {
                                store.fitResetTrigger += 1
                            }
                            store.isPresentation = true
                        }
                        showPresentationSheet = false
                    } label: {
                        Text(store.isPresentation ? "プレゼンテーションを終了" : "プレゼンテーションを開始")
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(store.isPresentation ? .red : .accentColor)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .padding(18)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("プレゼンテーション")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(store.tr("close")) { showPresentationSheet = false }
                }
            }
        }
    }
}

private struct OcrConvertSheet: View {
    @ObservedObject var store: AppStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            VStack(spacing: 14) {
                Text("認識されたテキストを編集して配置できます")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                TextEditor(text: $store.ocrConvertedText)
                    .padding(8)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.secondary.opacity(0.3)))
                HStack(spacing: 12) {
                    Button("そのまま追加") {
                        store.applyOcrTextToPage(text: store.ocrConvertedText, replaceSelection: false)
                        dismiss()
                    }
                    .buttonStyle(.bordered)
                    Button("手書きを置換して配置") {
                        store.applyOcrTextToPage(text: store.ocrConvertedText, replaceSelection: true)
                        dismiss()
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
            .padding()
            .navigationTitle("手書き→テキスト変換")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("閉じる") { dismiss() }
                }
            }
        }
    }
}

private struct PageTemplateChangeSheet: View {
    @ObservedObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var template: PaperTemplate = .GRID_5MM
    @State private var bgColor: PaperBackgroundColor = .WHITE

    var body: some View {
        NavigationView {
            Form {
                Section("用紙テンプレート") {
                    Picker("テンプレート", selection: $template) {
                        ForEach(PaperTemplate.allCases) { t in Text(t.labelJa).tag(t) }
                    }
                }
                Section("用紙カラー") {
                    Picker("カラー", selection: $bgColor) {
                        ForEach(PaperBackgroundColor.allCases) { c in Text(c.labelJa).tag(c) }
                    }
                }
            }
            .navigationTitle("このページの用紙を変更")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear {
                if let p = store.currentPage {
                    template = p.template
                    bgColor = p.backgroundColor
                }
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("キャンセル") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("適用") {
                        store.changeCurrentPageTemplate(template: template, background: bgColor)
                        dismiss()
                    }
                }
            }
        }
    }
}

// MARK: - Helper Sheets & Widgets (Margin Expand, Study Timer, Photo Picker, TextBox, Share)

private struct MarginExpandSheet: View {
    @ObservedObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var topPt: Double = 0
    @State private var bottomPt: Double = 200
    @State private var leftPt: Double = 0
    @State private var rightPt: Double = 0

    var body: some View {
        NavigationView {
            Form {
                Section("拡張する余白（pt）") {
                    Stepper("上: +\(Int(topPt)) pt", value: $topPt, in: 0...600, step: 50)
                    Stepper("下: +\(Int(bottomPt)) pt", value: $bottomPt, in: 0...800, step: 50)
                    Stepper("左: +\(Int(leftPt)) pt", value: $leftPt, in: 0...600, step: 50)
                    Stepper("右: +\(Int(rightPt)) pt", value: $rightPt, in: 0...600, step: 50)
                }
            }
            .navigationTitle("余白を拡張")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("キャンセル") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("適用") {
                        store.expandCurrentPageMargins(top: topPt, bottom: bottomPt, left: leftPt, right: rightPt)
                        dismiss()
                    }
                    .font(.body.bold())
                }
            }
        }
    }
}

private struct StudyTimerWidgetView: View {
    let onClose: () -> Void
    @State private var secondsLeft: Int = 25 * 60
    @State private var isRunning: Bool = false
    let timer = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "timer").foregroundStyle(Color.accentColor)
            Text(String(format: "%02d:%02d", secondsLeft / 60, secondsLeft % 60))
                .font(.caption.monospacedDigit().bold())
            Button { isRunning.toggle() } label: {
                Image(systemName: isRunning ? "pause.fill" : "play.fill")
            }
            Button { isRunning = false; secondsLeft = 25 * 60 } label: {
                Image(systemName: "arrow.counterclockwise")
            }
            Button(action: onClose) { Image(systemName: "xmark") }
        }
        .font(.caption)
        .padding(.horizontal, 12).padding(.vertical, 7)
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
        .onReceive(timer) { _ in
            if isRunning && secondsLeft > 0 { secondsLeft -= 1 }
        }
    }
}

struct PhotoLibraryPicker: UIViewControllerRepresentable {
    let onPick: (UIImage) -> Void
    @Environment(\.dismiss) private var dismiss

    func makeCoordinator() -> Coordinator { Coordinator(parent: self) }

    func makeUIViewController(context: Context) -> PHPickerViewController {
        var config = PHPickerConfiguration()
        config.filter = .images
        config.selectionLimit = 1
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: PHPickerViewController, context: Context) {}

    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        let parent: PhotoLibraryPicker
        init(parent: PhotoLibraryPicker) { self.parent = parent }
        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            parent.dismiss()
            guard let provider = results.first?.itemProvider, provider.canLoadObject(ofClass: UIImage.self) else { return }
            provider.loadObject(ofClass: UIImage.self) { obj, _ in
                if let img = obj as? UIImage {
                    DispatchQueue.main.async { self.parent.onPick(img) }
                }
            }
        }
    }
}

private struct TextBoxEditorSheet: View {
    @State var item: TextBoxItem
    let onSave: (TextBoxItem) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            Form {
                Section("テキスト") {
                    TextEditor(text: $item.text)
                        .frame(minHeight: 110)
                }
                Section("書式・リンク") {
                    Toggle("縦書き（日本語）", isOn: $item.isVertical)
                    Toggle("太字", isOn: $item.isBold)
                    HStack {
                        Text("文字サイズ: \(Int(item.fontSizePt)) pt")
                        Slider(value: $item.fontSizePt, in: 10...48, step: 1)
                    }
                    TextField("ハイパーリンク URL（任意）", text: Binding(
                        get: { item.linkUrl ?? "" },
                        set: { item.linkUrl = $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
                    ))
                    .keyboardType(.URL)
                    .autocapitalization(.none)
                }
            }
            .navigationTitle("テキスト編集")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("キャンセル") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { onSave(item); dismiss() }.font(.body.bold())
                }
            }
        }
    }
}

private struct DictionaryWordItem: Identifiable {
    let term: String
    var id: String { term }
}

private struct SharePayload: Identifiable {
    let id = UUID()
    let items: [Any]
}

private struct ShareActivityView: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

private struct ImageCropSheet: View {
    @ObservedObject var store: AppStore
    let item: PastedImage
    @Environment(\.dismiss) private var dismiss

    @State private var cropLeft: Double = 0
    @State private var cropTop: Double = 0
    @State private var cropRight: Double = 1
    @State private var cropBottom: Double = 1

    private var sourceImage: UIImage? {
        guard let nb = store.currentNotebook else { return nil }
        return store.repository.loadImage(notebookId: nb.id, fileName: item.fileName)
    }

    var body: some View {
        NavigationView {
            VStack(spacing: 16) {
                if let img = sourceImage {
                    GeometryReader { geo in
                        let aspect = img.size.width / max(1, img.size.height)
                        let fitW = min(geo.size.width, geo.size.height * aspect)
                        let fitH = fitW / max(0.01, aspect)
                        ZStack(alignment: .topLeading) {
                            Image(uiImage: img)
                                .resizable()
                                .frame(width: fitW, height: fitH)
                            // Dim outside crop area & draw blue crop border
                            Rectangle()
                                .stroke(Color.accentColor, lineWidth: 2.5)
                                .background(Color.accentColor.opacity(0.08))
                                .frame(
                                    width: max(8, CGFloat(cropRight - cropLeft) * fitW),
                                    height: max(8, CGFloat(cropBottom - cropTop) * fitH)
                                )
                                .offset(x: CGFloat(cropLeft) * fitW, y: CGFloat(cropTop) * fitH)
                        }
                        .frame(width: fitW, height: fitH)
                        .position(x: geo.size.width * 0.5, y: geo.size.height * 0.5)
                    }
                    .frame(height: 260)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                }

                VStack(spacing: 10) {
                    HStack {
                        Text("左 \(Int(cropLeft * 100))%").font(.caption).frame(width: 62, alignment: .leading)
                        Slider(value: $cropLeft, in: 0...max(0.05, cropRight - 0.1))
                    }
                    HStack {
                        Text("右 \(Int(cropRight * 100))%").font(.caption).frame(width: 62, alignment: .leading)
                        Slider(value: $cropRight, in: min(0.95, cropLeft + 0.1)...1.0)
                    }
                    HStack {
                        Text("上 \(Int(cropTop * 100))%").font(.caption).frame(width: 62, alignment: .leading)
                        Slider(value: $cropTop, in: 0...max(0.05, cropBottom - 0.1))
                    }
                    HStack {
                        Text("下 \(Int(cropBottom * 100))%").font(.caption).frame(width: 62, alignment: .leading)
                        Slider(value: $cropBottom, in: min(0.95, cropTop + 0.1)...1.0)
                    }
                }
                .padding(.horizontal)

                Button("トリミングをリセット") {
                    cropLeft = 0; cropTop = 0; cropRight = 1; cropBottom = 1
                }
                .font(.caption.bold())
                Spacer()
            }
            .padding()
            .navigationTitle("画像のトリミング")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear {
                cropLeft = item.cropLeft
                cropTop = item.cropTop
                cropRight = item.cropRight
                cropBottom = item.cropBottom
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("キャンセル") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("適用") {
                        store.applyImageCrop(imageId: item.id, left: cropLeft, top: cropTop, right: cropRight, bottom: cropBottom)
                        dismiss()
                    }
                    .font(.body.bold())
                }
            }
        }
    }
}

private struct DictionaryLookupSheet: UIViewControllerRepresentable {
    let term: String
    func makeUIViewController(context: Context) -> UIReferenceLibraryViewController {
        UIReferenceLibraryViewController(term: term)
    }
    func updateUIViewController(_ vc: UIReferenceLibraryViewController, context: Context) {}
}

/// Compact Apple Pencil Pro Squeeze floating tool & color mini-palette shown right at the Pencil's location.
private struct ApplePencilSqueezePaletteView: View {
    @ObservedObject var store: AppStore

    private var activePenType: PenType {
        store.activeTool == .HIGHLIGHTER ? .HIGHLIGHTER : store.penSettings.penType
    }

    private var paletteColors: [Int32] {
        Array(store.preferences.barConfig(for: activePenType).paletteColors.prefix(6))
    }

    private var activeColorArgb: Int32 {
        store.activeTool == .HIGHLIGHTER ? store.highlighterSettings.colorArgb : store.penSettings.colorArgb
    }

    var body: some View {
        VStack(spacing: 10) {
            // Row 1: Core Tools
            HStack(spacing: 8) {
                squeezeToolBtn(tool: .PEN, icon: "pencil.tip")
                squeezeToolBtn(tool: .HIGHLIGHTER, icon: "highlighter")
                squeezeToolBtn(tool: .ERASER, icon: "eraser")
                squeezeToolBtn(tool: .LASSO, icon: "lasso")
                squeezeToolBtn(tool: .TEXT, icon: "textformat")
                Button {
                    store.isRulerVisible.toggle()
                    store.isSqueezePaletteVisible = false
                } label: {
                    Image(systemName: "ruler")
                        .font(.system(size: 14, weight: .semibold))
                        .frame(width: 32, height: 32)
                        .background(store.isRulerVisible ? Color.accentColor : Color(.secondarySystemBackground))
                        .foregroundStyle(store.isRulerVisible ? Color.white : Color.primary)
                        .clipShape(Circle())
                }
            }

            // Row 2: Quick Colors
            HStack(spacing: 10) {
                ForEach(paletteColors, id: \.self) { argb in
                    let isSel = argb == activeColorArgb
                    Button {
                        if store.activeTool == .HIGHLIGHTER {
                            store.highlighterSettings.colorArgb = argb
                        } else {
                            store.penSettings.colorArgb = argb
                            store.activeTool = .PEN
                        }
                        store.isSqueezePaletteVisible = false
                    } label: {
                        Circle()
                            .fill(argb.swiftUIColor)
                            .frame(width: 24, height: 24)
                            .overlay(
                                Circle()
                                    .stroke(isSel ? Color.primary : Color.gray.opacity(0.3), lineWidth: isSel ? 2.5 : 1)
                                    .padding(isSel ? -2 : 0)
                            )
                    }
                }
            }

            // Row 3: Undo / Redo / Close
            HStack(spacing: 16) {
                Button {
                    store.undo()
                } label: {
                    Label("戻す", systemImage: "arrow.uturn.backward")
                        .font(.caption.bold())
                }
                .disabled(!store.canUndo)

                Button {
                    store.redo()
                } label: {
                    Label("進む", systemImage: "arrow.uturn.forward")
                        .font(.caption.bold())
                }
                .disabled(!store.canRedo)

                Spacer()

                Button {
                    store.isSqueezePaletteVisible = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal, 4)
        }
        .padding(12)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(Color.primary.opacity(0.12), lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.24), radius: 16, y: 6)
    }

    private func squeezeToolBtn(tool: ActiveTool, icon: String) -> some View {
        let isSel = store.activeTool == tool
        return Button {
            if tool == .ERASER && store.activeTool != .ERASER {
                store.prevToolBeforeEraser = store.activeTool
            }
            store.activeTool = tool
            store.isSqueezePaletteVisible = false
        } label: {
            Image(systemName: icon)
                .font(.system(size: 14, weight: .semibold))
                .frame(width: 32, height: 32)
                .background(isSel ? Color.accentColor : Color(.secondarySystemBackground))
                .foregroundStyle(isSel ? Color.white : Color.primary)
                .clipShape(Circle())
        }
    }
}

private struct RichInlineTextView: UIViewRepresentable {
    var item: TextBoxItem
    var fontScale: CGFloat = 1.0
    var formatRevision: Int
    @Binding var selectedRange: NSRange
    var onTextChanged: (String) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(parent: self)
    }

    func makeUIView(context: Context) -> UITextView {
        let tv = UITextView()
        tv.delegate = context.coordinator
        tv.backgroundColor = .clear
        tv.isOpaque = false
        tv.isScrollEnabled = false
        tv.textContainerInset = .zero
        tv.textContainer.lineFragmentPadding = 0
        tv.attributedText = PageRenderer.buildAttributedString(for: item, includeListPrefixes: false, fontScale: fontScale)
        context.coordinator.lastFormatRevision = formatRevision
        context.coordinator.lastFontScale = fontScale
        context.coordinator.lastItemId = item.id
        DispatchQueue.main.async {
            tv.becomeFirstResponder()
        }
        return tv
    }

    func updateUIView(_ tv: UITextView, context: Context) {
        context.coordinator.parent = self
        // Never overwrite while Japanese IME composition is active
        if tv.markedTextRange != nil { return }

        let needsTextSync = tv.text != item.text
        let needsFormatSync = context.coordinator.lastFormatRevision != formatRevision
            || context.coordinator.lastItemId != item.id
            || abs(context.coordinator.lastFontScale - fontScale) > 0.01
        if needsTextSync || needsFormatSync {
            let savedRange = tv.selectedRange
            context.coordinator.isUpdatingFromSwiftUI = true
            tv.attributedText = PageRenderer.buildAttributedString(for: item, includeListPrefixes: false, fontScale: fontScale)
            let maxLen = (tv.text as NSString).length
            let safeLoc = max(0, min(maxLen, savedRange.location))
            let safeLen = max(0, min(maxLen - safeLoc, savedRange.length))
            tv.selectedRange = NSRange(location: safeLoc, length: safeLen)
            context.coordinator.isUpdatingFromSwiftUI = false
            context.coordinator.lastFormatRevision = formatRevision
            context.coordinator.lastFontScale = fontScale
            context.coordinator.lastItemId = item.id
        }
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var parent: RichInlineTextView
        var isUpdatingFromSwiftUI = false
        var lastFormatRevision: Int = -1
        var lastFontScale: CGFloat = 1.0
        var lastItemId: String = ""

        init(parent: RichInlineTextView) {
            self.parent = parent
        }

        func textViewDidChange(_ textView: UITextView) {
            guard !isUpdatingFromSwiftUI else { return }
            if textView.markedTextRange != nil { return }
            let newText = textView.text ?? ""
            parent.onTextChanged(newText)
            DispatchQueue.main.async {
                self.parent.selectedRange = textView.selectedRange
            }
        }

        func textViewDidChangeSelection(_ textView: UITextView) {
            guard !isUpdatingFromSwiftUI else { return }
            let rng = textView.selectedRange
            DispatchQueue.main.async {
                if self.parent.selectedRange != rng {
                    self.parent.selectedRange = rng
                }
            }
        }
    }
}
