import Foundation
import SwiftUI
import UIKit

struct OpenNotebookTab: Identifiable, Equatable {
    var id: String { notebookId }
    let notebookId: String
    var title: String
    var pageIndex: Int
}

struct PdfGestureSelection: Identifiable, Equatable {
    let id = UUID()
    let text: String
    let rectPt: RectBounds
}

enum PresentationMirrorMode: String, CaseIterable, Identifiable {
    case fullScreen
    case presenterPage
    case fullPage

    var id: String { rawValue }

    var titleJa: String {
        switch self {
        case .fullScreen: return "画面全体をミラーリング"
        case .presenterPage: return "講演者が見るページをミラーリング"
        case .fullPage: return "ページ全体をミラーリング"
        }
    }

    var subtitleJa: String {
        switch self {
        case .fullScreen: return "聴衆に講演者が見ている画面がそのまま表示されます"
        case .presenterPage: return "聴衆にはツールバー等の不要なUIは表示されません"
        case .fullPage: return "聴衆には不要なUIや拡大/縮小は表示されません"
        }
    }

    var systemImage: String {
        switch self {
        case .fullScreen: return "display"
        case .presenterPage: return "rectangle.on.rectangle"
        case .fullPage: return "doc.richtext"
        }
    }
}

@MainActor
final class AppStore: ObservableObject {
    let repository = NotebookRepository.shared
    let cloudSync = CloudSyncManager.shared
    let updateManager = AppUpdateManager.shared

    @Published var notebooks: [Notebook] = []
    @Published var preferences: AppPreferences = AppPreferences()
    @Published var currentNotebook: Notebook? = nil
    @Published var currentPageIndex: Int = 0
    @Published var openTabs: [OpenNotebookTab] = []

    // Editor tool state
    @Published var activeTool: ActiveTool = .PEN
    @Published var prevToolBeforeEraser: ActiveTool = .PEN
    @Published var lassoMode: LassoMode = .FREEHAND
    @Published var shapeToolMode: ShapeToolMode = .LINE_CURVE_ARROW
    @Published var shapeArrowMode: ShapeArrowMode = .NONE
    @Published var shapeCurvePreset: MathCurvePreset = .PARABOLA
    @Published var penSettings: PenSettings = PenSettings()
    @Published var highlighterSettings: HighlighterSettings = HighlighterSettings()
    @Published var eraserMode: EraserMode = .STANDARD
    @Published var eraserRadiusPt: Double = 14.0

    @Published var isReadOnly: Bool = false
    @Published var isPresentation: Bool = false
    @Published var presentationMirrorMode: PresentationMirrorMode = .presenterPage
    @Published var isDualView: Bool = false
    @Published var dualSecondaryPageIndex: Int = 0
    @Published var isZoomBoxOpen: Bool = false
    @Published var zoomTargetRect: RectBounds = RectBounds(left: 24, top: 48, right: 140, bottom: 108)
    @Published var zoomBoxAutoAdvance: Bool = true
    @Published var zoomBoxHeightPt: CGFloat = 230
    @Published var zoomBoxWidthRatio: CGFloat = 1.0
    @Published var showPageSidebar: Bool = false
    @Published var isRulerVisible: Bool = false
    @Published var rulerCenterPt: CGPoint = CGPoint(x: 297, y: 400)
    @Published var rulerAngleDeg: Double = 0
    @Published var isEyedropperActive: Bool = false
    @Published var isStudyTimerVisible: Bool = false
    @Published var currentZoomPercent: Int = 100
    @Published var fitResetTrigger: Int = 0

    @Published var selection: LassoSelection = LassoSelection()
    @Published var lassoSelectionViewRect: CGRect? = nil
    @Published var selectedTextBoxId: String? = nil
    @Published var selectedTextBoxViewRect: CGRect? = nil
    @Published var canvasViewScale: CGFloat = 1.0
    @Published var editingTextBox: TextBoxItem? = nil
    @Published var textSettings: TextStyleSettings = TextStyleSettings()
    @Published var emptyLongPressMenu: EmptyLongPressContext? = nil
    @Published var croppingImageItem: PastedImage? = nil
    @Published var pdfTextSelection: PdfGestureSelection? = nil
    @Published var dictionaryLookupWord: String? = nil
    @Published var isSqueezePaletteVisible: Bool = false
    @Published var squeezePalettePos: CGPoint = CGPoint(x: 260, y: 260)
    @Published var ocrConvertedText: String = ""
    @Published var showOcrConvertSheet: Bool = false

    // Undo / Redo per current page
    private var undoStack: [PageData] = []
    private var redoStack: [PageData] = []
    @Published var canUndo: Bool = false
    @Published var canRedo: Bool = false

    // Cloud Sync & Update & Banner state
    @Published var isCloudSyncing: Bool = false
    @Published var cloudSyncError: String? = nil
    @Published var isRecognizingText: Bool = false
    @Published var updateInfo: AppUpdateInfo? = nil
    @Published var isCheckingUpdate: Bool = false
    @Published var statusBanner: String? = nil
    private var bannerTask: Task<Void, Never>? = nil

    init() {
        preferences = repository.loadPreferences()
        notebooks = repository.listNotebooks()
        // Check for updates & auto-sync on launch
        Task {
            if updateManager.isSelfUpdateEnabled {
                updateInfo = await updateManager.checkForUpdate()
            }
            if preferences.autoSyncEnabled && cloudSync.hasSavedTarget {
                await syncCloudNow(silent: true)
            }
        }
    }

    var currentPage: PageData? {
        guard let nb = currentNotebook, currentPageIndex >= 0, currentPageIndex < nb.pages.count else { return nil }
        return nb.pages[currentPageIndex]
    }

    func tr(_ key: String) -> String {
        AppStrings.tr(key, preferences.appLanguage)
    }

    func showBanner(_ text: String) {
        bannerTask?.cancel()
        statusBanner = text
        bannerTask = Task {
            try? await Task.sleep(nanoseconds: 2_600_000_000)
            if !Task.isCancelled { statusBanner = nil }
        }
    }

    func updatePreferences(_ mutate: (inout AppPreferences) -> Void) {
        mutate(&preferences)
        repository.savePreferences(preferences)
    }

    // MARK: - Notebook CRUD

    func createNotebook(
        title: String,
        size: PaperSize,
        orientation: PaperOrientation,
        template: PaperTemplate,
        bg: PaperBackgroundColor,
        folder: String,
        cover: CoverTemplate?,
        customCoverImage: UIImage? = nil
    ) {
        let w = orientation == .LANDSCAPE ? max(size.widthPt, size.heightPt) : min(size.widthPt, size.heightPt)
        let h = orientation == .LANDSCAPE ? min(size.widthPt, size.heightPt) : max(size.widthPt, size.heightPt)
        let page = PageData(widthPt: Double(w), heightPt: Double(h), template: template, backgroundColor: bg)
        let newId = UUID().uuidString
        var coverImgFile: String? = nil
        if let customImg = customCoverImage {
            coverImgFile = repository.saveImage(customImg, notebookId: newId)
        }
        let nb = Notebook(
            id: newId,
            title: title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "無題のノート" : title,
            defaultPaperSize: size,
            defaultOrientation: orientation,
            defaultTemplate: template,
            defaultBackgroundColor: bg,
            folderName: folder,
            coverTemplate: coverImgFile == nil ? cover?.rawValue : nil,
            coverImageFileName: coverImgFile,
            pages: [page]
        )
        repository.saveNotebook(nb)
        notebooks = repository.listNotebooks()
        openNotebook(nb, pageIndex: 0)
    }

    func setNotebookCover(notebookId: String, template: CoverTemplate?, customImage: UIImage?) {
        guard var nb = notebooks.first(where: { $0.id == notebookId }) else { return }
        if let img = customImage, let saved = repository.saveImage(img, notebookId: notebookId) {
            nb.coverImageFileName = saved
            nb.coverTemplate = nil
        } else {
            nb.coverImageFileName = nil
            nb.coverTemplate = template?.rawValue
        }
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        repository.saveNotebook(nb)
        if currentNotebook?.id == notebookId {
            currentNotebook = nb
        }
        notebooks = repository.listNotebooks()
    }

    func openNotebook(_ nb: Notebook, pageIndex: Int = 0) {
        currentNotebook = nb
        currentPageIndex = max(0, min(nb.pages.count - 1, pageIndex))
        dualSecondaryPageIndex = min(nb.pages.count - 1, currentPageIndex + 1)
        undoStack.removeAll(); redoStack.removeAll()
        canUndo = false; canRedo = false
        selection = LassoSelection()
        if let idx = openTabs.firstIndex(where: { $0.notebookId == nb.id }) {
            openTabs[idx].pageIndex = currentPageIndex
            openTabs[idx].title = nb.title
        } else {
            openTabs.append(OpenNotebookTab(notebookId: nb.id, title: nb.title, pageIndex: currentPageIndex))
        }
    }

    func closeCurrentNotebook() {
        persistCurrentNotebook()
        currentNotebook = nil
        showPageSidebar = false
        isZoomBoxOpen = false
        isDualView = false
        isPresentation = false
        notebooks = repository.listNotebooks()
        if preferences.autoSyncEnabled && cloudSync.hasSavedTarget {
            Task { await syncCloudNow(silent: true) }
        }
    }

    func deleteNotebook(_ id: String) {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        updatePreferences { $0.deletedNotebookIds[id] = now }
        repository.deleteNotebook(id)
        openTabs.removeAll { $0.notebookId == id }
        if currentNotebook?.id == id { currentNotebook = nil }
        notebooks = repository.listNotebooks()
        if preferences.autoSyncEnabled && cloudSync.hasSavedTarget {
            Task { await syncCloudNow(silent: true) }
        }
    }

    func renameNotebook(_ id: String, to newTitle: String) {
        let trimmed = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, var nb = notebooks.first(where: { $0.id == id }) else { return }
        nb.title = trimmed
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        repository.saveNotebook(nb)
        if currentNotebook?.id == id { currentNotebook = nb }
        notebooks = repository.listNotebooks()
    }

    func togglePinNotebook(_ id: String) {
        guard var nb = notebooks.first(where: { $0.id == id }) else { return }
        nb.isPinned.toggle()
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        repository.saveNotebook(nb)
        notebooks = repository.listNotebooks()
    }

    func setNotebookFolder(_ id: String, folder: String) {
        guard var nb = notebooks.first(where: { $0.id == id }) else { return }
        nb.folderName = folder.trimmingCharacters(in: .whitespacesAndNewlines)
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        repository.saveNotebook(nb)
        notebooks = repository.listNotebooks()
    }

    func addFolder(_ name: String, colorArgb: Int32) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        updatePreferences { prefs in
            if !prefs.customFolders.contains(trimmed) {
                prefs.customFolders.append(trimmed)
                prefs.customFolders.sort()
            }
            prefs.folderColors[trimmed] = colorArgb
        }
    }

    func deleteFolder(_ name: String) {
        updatePreferences { prefs in
            prefs.customFolders.removeAll { $0 == name }
            prefs.folderColors.removeValue(forKey: name)
        }
        for nb in notebooks where nb.folderName == name {
            setNotebookFolder(nb.id, folder: "")
        }
    }

    func renameFolder(oldName: String, newName: String) {
        let trimmed = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed != oldName else { return }
        updatePreferences { prefs in
            if let idx = prefs.customFolders.firstIndex(of: oldName) {
                prefs.customFolders[idx] = trimmed
            } else if !prefs.customFolders.contains(trimmed) {
                prefs.customFolders.append(trimmed)
            }
            if let col = prefs.folderColors.removeValue(forKey: oldName) {
                prefs.folderColors[trimmed] = col
            }
        }
        for nb in notebooks where nb.folderName == oldName {
            setNotebookFolder(nb.id, folder: trimmed)
        }
        showBanner("フォルダ名を「\(trimmed)」に変更しました")
    }

    func importDocument(url: URL, folder: String) {
        if let nb = repository.importFile(url: url, folderName: folder) {
            notebooks = repository.listNotebooks()
            openNotebook(nb, pageIndex: 0)
            showBanner("「\(nb.title)」を読み込みました（\(nb.pages.count)ページ）")
        } else {
            showBanner("ファイルの読み込みに失敗しました（PDF・画像に対応）")
        }
    }

    // MARK: - Page Editing & Undo/Redo

    func mutateCurrentPage(pushUndo: Bool = true, _ mutate: (inout PageData) -> Void) {
        guard var nb = currentNotebook, currentPageIndex >= 0, currentPageIndex < nb.pages.count else { return }
        if pushUndo {
            undoStack.append(nb.pages[currentPageIndex])
            if undoStack.count > 60 { undoStack.removeFirst() }
            redoStack.removeAll()
            canUndo = !undoStack.isEmpty
            canRedo = false
        }
        mutate(&nb.pages[currentPageIndex])
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
    }

    func persistCurrentNotebook() {
        guard let nb = currentNotebook else { return }
        repository.saveNotebook(nb)
        notebooks = repository.listNotebooks()
    }

    func undo() {
        guard var nb = currentNotebook, currentPageIndex < nb.pages.count, let prev = undoStack.popLast() else { return }
        redoStack.append(nb.pages[currentPageIndex])
        nb.pages[currentPageIndex] = prev
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
        selection = LassoSelection()
        canUndo = !undoStack.isEmpty
        canRedo = !redoStack.isEmpty
    }

    func redo() {
        guard var nb = currentNotebook, currentPageIndex < nb.pages.count, let next = redoStack.popLast() else { return }
        undoStack.append(nb.pages[currentPageIndex])
        nb.pages[currentPageIndex] = next
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
        selection = LassoSelection()
        canUndo = !undoStack.isEmpty
        canRedo = !redoStack.isEmpty
    }

    func addBlankPage() {
        guard var nb = currentNotebook else { return }
        let ref = currentPage
        let page = PageData(
            widthPt: ref?.widthPt ?? Double(nb.defaultPaperSize.widthPt),
            heightPt: ref?.heightPt ?? Double(nb.defaultPaperSize.heightPt),
            template: nb.defaultTemplate,
            backgroundColor: nb.defaultBackgroundColor
        )
        nb.pages.insert(page, at: min(nb.pages.count, currentPageIndex + 1))
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        currentPageIndex = min(nb.pages.count - 1, currentPageIndex + 1)
        repository.saveNotebook(nb)
    }

    func insertPageAfter(_ index: Int) {
        guard var nb = currentNotebook, index >= 0, index < nb.pages.count else { return }
        let ref = nb.pages[index]
        let newPage = PageData(
            widthPt: ref.widthPt,
            heightPt: ref.heightPt,
            template: nb.defaultTemplate,
            backgroundColor: nb.defaultBackgroundColor
        )
        let insertIdx = index + 1
        nb.pages.insert(newPage, at: insertIdx)
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        currentPageIndex = insertIdx
        repository.saveNotebook(nb)
        showBanner("P.\(insertIdx + 1)に新しいページを挿入しました")
    }

    func closeTab(_ notebookId: String) {
        openTabs.removeAll { $0.notebookId == notebookId }
        if currentNotebook?.id == notebookId {
            if let nextTab = openTabs.first, let nb = notebooks.first(where: { $0.id == nextTab.notebookId }) {
                openNotebook(nb, pageIndex: nextTab.pageIndex)
            } else {
                closeCurrentNotebook()
            }
        }
    }

    func scaleLassoSelectionByFactor(_ factor: Double) {
        guard selection.hasElements, let b = selection.bounds else { return }
        let cx = (b.left + b.right) * 0.5
        let cy = (b.top + b.bottom) * 0.5
        mutateCurrentPage(pushUndo: true) { p in
            for i in p.strokes.indices where selection.strokeIds.contains(p.strokes[i].id) {
                for j in p.strokes[i].points.indices {
                    p.strokes[i].points[j].x = cx + (p.strokes[i].points[j].x - cx) * factor
                    p.strokes[i].points[j].y = cy + (p.strokes[i].points[j].y - cy) * factor
                }
            }
            for i in p.images.indices where selection.imageIds.contains(p.images[i].id) {
                p.images[i].x = cx + (p.images[i].x - cx) * factor
                p.images[i].y = cy + (p.images[i].y - cy) * factor
                p.images[i].width *= factor
                p.images[i].height *= factor
            }
            for i in p.textBoxes.indices where selection.textBoxIds.contains(p.textBoxes[i].id) {
                p.textBoxes[i].x = cx + (p.textBoxes[i].x - cx) * factor
                p.textBoxes[i].y = cy + (p.textBoxes[i].y - cy) * factor
                p.textBoxes[i].width *= factor
                p.textBoxes[i].height *= factor
                p.textBoxes[i].fontSizePt = max(8, min(96, p.textBoxes[i].fontSizePt * factor))
            }
        }
        if let p = currentPage {
            selection.bounds = LassoEngine.computeBounds(page: p, selection: selection)
        }
    }

    func selectPage(_ idx: Int) {
        guard let nb = currentNotebook, idx >= 0, idx < nb.pages.count else { return }
        currentPageIndex = idx
        undoStack.removeAll(); redoStack.removeAll()
        canUndo = false; canRedo = false
        selection = LassoSelection()
        if let ti = openTabs.firstIndex(where: { $0.notebookId == nb.id }) {
            openTabs[ti].pageIndex = idx
        }
    }

    func deletePages(at indices: Set<Int>) {
        guard var nb = currentNotebook, nb.pages.count > indices.count else { return }
        nb.pages = nb.pages.enumerated().filter { !indices.contains($0.offset) }.map(\.element)
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        currentPageIndex = min(currentPageIndex, max(0, nb.pages.count - 1))
        repository.saveNotebook(nb)
    }

    func duplicatePages(at indices: Set<Int>) {
        guard var nb = currentNotebook else { return }
        let sorted = indices.sorted()
        var copies: [PageData] = []
        for idx in sorted where idx >= 0 && idx < nb.pages.count {
            var p = nb.pages[idx]
            p.id = UUID().uuidString
            copies.append(p)
        }
        nb.pages.append(contentsOf: copies)
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
        showBanner("\(copies.count)ページを複製しました")
    }

    func pasteImageToCurrentPage(_ image: UIImage) {
        guard let nb = currentNotebook, let page = currentPage else { return }
        guard let savedName = repository.saveImage(image, notebookId: nb.id) else {
            showBanner("画像の保存に失敗しました")
            return
        }
        let maxW = page.widthPt * 0.65
        let maxH = page.heightPt * 0.55
        let scale = min(maxW / max(1, Double(image.size.width)), maxH / max(1, Double(image.size.height)))
        let iw = max(40, Double(image.size.width) * scale)
        let ih = max(40, Double(image.size.height) * scale)
        let item = PastedImage(
            fileName: savedName,
            x: (page.widthPt - iw) * 0.5,
            y: (page.heightPt - ih) * 0.5,
            width: iw,
            height: ih
        )
        mutateCurrentPage(pushUndo: true) { $0.images.append(item) }
        showBanner("画像を貼り付けました")
    }

    func expandCurrentPageMargins(top: Double, bottom: Double, left: Double, right: Double) {
        guard top > 0 || bottom > 0 || left > 0 || right > 0 else { return }
        mutateCurrentPage(pushUndo: true) { p in
            p.widthPt += left + right
            p.heightPt += top + bottom
            if left != 0 || top != 0 {
                for i in p.strokes.indices {
                    for j in p.strokes[i].points.indices {
                        p.strokes[i].points[j].x += left
                        p.strokes[i].points[j].y += top
                    }
                }
                for i in p.images.indices { p.images[i].x += left; p.images[i].y += top }
                for i in p.textBoxes.indices { p.textBoxes[i].x += left; p.textBoxes[i].y += top }
                for i in p.maskTapes.indices { p.maskTapes[i].x += left; p.maskTapes[i].y += top }
            }
        }
        showBanner("余白を拡張しました")
    }

    func insertPresetSticker(_ label: String, colorArgb: Int32) {
        guard let page = currentPage else { return }
        let tb = TextBoxItem(
            text: label,
            x: page.widthPt * 0.35,
            y: page.heightPt * 0.35,
            width: 150,
            height: 44,
            fontSizePt: 22,
            colorArgb: colorArgb,
            isBold: true
        )
        mutateCurrentPage(pushUndo: true) { $0.textBoxes.append(tb) }
        showBanner("ステッカー「\(label)」を追加しました")
    }

    // MARK: - Custom Stickers (Save from Lasso / Text / Insert / Delete)

    func saveSelectionAsSticker(name: String) {
        guard let page = currentPage, !selection.strokeIds.isEmpty, let bounds = selection.bounds else {
            showBanner("手書きを選択してからステッカー保存してください")
            return
        }
        let selectedStrokes = page.strokes.filter { selection.strokeIds.contains($0.id) }.map { st -> Stroke in
            var copy = st
            copy.id = UUID().uuidString
            copy.groupId = nil
            copy.points = st.points.map { pt in
                var p = pt
                p.x -= bounds.left
                p.y -= bounds.top
                return p
            }
            return copy
        }
        let item = StickerItem(
            name: name.isEmpty ? "手書きステッカー" : name,
            strokes: selectedStrokes,
            widthPt: max(24, bounds.width),
            heightPt: max(24, bounds.height)
        )
        updatePreferences { $0.customStickers.insert(item, at: 0) }
        showBanner("マイステッカー「\(item.name)」を保存しました")
    }

    func createTextSticker(name: String, text: String, colorArgb: Int32) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let item = StickerItem(
            name: name.isEmpty ? trimmed : name,
            text: trimmed,
            textColorArgb: colorArgb,
            widthPt: max(70, Double(trimmed.count) * 18 + 20),
            heightPt: 40
        )
        updatePreferences { $0.customStickers.insert(item, at: 0) }
        showBanner("テキストステッカー「\(item.name)」を作成しました")
    }

    func deleteCustomSticker(_ id: String) {
        updatePreferences { $0.customStickers.removeAll { $0.id == id } }
    }

    func insertCustomSticker(_ sticker: StickerItem) {
        guard let page = currentPage else { return }
        let cx = page.widthPt * 0.5 - sticker.widthPt * 0.5
        let cy = page.heightPt * 0.45 - sticker.heightPt * 0.5
        if let txt = sticker.text, !txt.isEmpty {
            let tb = TextBoxItem(
                text: txt,
                x: max(16, cx),
                y: max(16, cy),
                width: max(80, sticker.widthPt),
                height: max(36, sticker.heightPt),
                fontSizePt: 20,
                colorArgb: sticker.textColorArgb,
                isBold: true
            )
            mutateCurrentPage(pushUndo: true) { $0.textBoxes.append(tb) }
        } else if !sticker.strokes.isEmpty {
            let gid = UUID().uuidString
            let shifted = sticker.strokes.map { st -> Stroke in
                var copy = st
                copy.id = UUID().uuidString
                copy.groupId = gid
                copy.points = st.points.map { pt in
                    var p = pt
                    p.x += max(16, cx)
                    p.y += max(16, cy)
                    return p
                }
                return copy
            }
            mutateCurrentPage(pushUndo: true) { $0.strokes.append(contentsOf: shifted) }
        }
        showBanner("ステッカー「\(sticker.name)」を挿入しました")
    }

    // MARK: - Advanced Lasso Operations

    func duplicateLassoSelection() {
        guard selection.hasElements else { return }
        let offset = 20.0
        var newStrokeIds: Set<String> = []
        var newImageIds: Set<String> = []
        var newTextIds: Set<String> = []
        var groupMap: [String: String] = [:]
        func remap(_ g: String?) -> String? {
            guard let g = g else { return nil }
            if let existing = groupMap[g] { return existing }
            let n = UUID().uuidString
            groupMap[g] = n
            return n
        }
        mutateCurrentPage(pushUndo: true) { p in
            let sCopies = p.strokes.filter { selection.strokeIds.contains($0.id) }.map { st -> Stroke in
                var c = st
                c.id = UUID().uuidString
                c.groupId = remap(st.groupId)
                c.points = st.points.map { var pt = $0; pt.x += offset; pt.y += offset; return pt }
                newStrokeIds.insert(c.id)
                return c
            }
            let iCopies = p.images.filter { selection.imageIds.contains($0.id) }.map { im -> PastedImage in
                var c = im
                c.id = UUID().uuidString
                c.groupId = remap(im.groupId)
                c.x += offset; c.y += offset
                newImageIds.insert(c.id)
                return c
            }
            let tCopies = p.textBoxes.filter { selection.textBoxIds.contains($0.id) }.map { tb -> TextBoxItem in
                var c = tb
                c.id = UUID().uuidString
                c.groupId = remap(tb.groupId)
                c.x += offset; c.y += offset
                newTextIds.insert(c.id)
                return c
            }
            p.strokes.append(contentsOf: sCopies)
            p.images.append(contentsOf: iCopies)
            p.textBoxes.append(contentsOf: tCopies)
        }
        if let p = currentPage {
            var nextSel = LassoSelection(strokeIds: newStrokeIds, imageIds: newImageIds, textBoxIds: newTextIds)
            nextSel.bounds = LassoEngine.computeBounds(page: p, selection: nextSel)
            selection = nextSel
        }
        showBanner("選択範囲を複製しました")
    }

    func ungroupLassoSelection() {
        guard selection.hasElements else { return }
        mutateCurrentPage(pushUndo: true) { p in
            for i in p.strokes.indices where selection.strokeIds.contains(p.strokes[i].id) { p.strokes[i].groupId = nil }
            for i in p.images.indices where selection.imageIds.contains(p.images[i].id) { p.images[i].groupId = nil }
            for i in p.textBoxes.indices where selection.textBoxIds.contains(p.textBoxes[i].id) { p.textBoxes[i].groupId = nil }
        }
        showBanner("グループを解除しました")
    }

    func restyleLassoSelectionWidth(_ newWidthPt: Double) {
        guard !selection.strokeIds.isEmpty else { return }
        mutateCurrentPage(pushUndo: true) { p in
            for i in p.strokes.indices where selection.strokeIds.contains(p.strokes[i].id) {
                let oldW = max(0.3, p.strokes[i].baseWidth)
                let ratio = newWidthPt / oldW
                p.strokes[i].baseWidth = newWidthPt
                for j in p.strokes[i].points.indices {
                    p.strokes[i].points[j].width *= ratio
                }
            }
        }
        showBanner("線の太さを \(String(format: "%.1f", newWidthPt))pt に変更しました")
    }

    func reorderLassoSelectionLayer(_ action: LayerOrderAction) {
        guard selection.hasElements else { return }
        mutateCurrentPage(pushUndo: true) { p in
            let allZ = p.images.map(\.zIndex) + p.textBoxes.map(\.zIndex)
            let maxZ = allZ.max() ?? 0
            let minZ = allZ.min() ?? 0
            func nextZ(_ cur: Int) -> Int {
                switch action {
                case .BRING_TO_FRONT: return maxZ + 1
                case .BRING_FORWARD: return cur + 1
                case .SEND_BACKWARD: return cur - 1
                case .SEND_TO_BACK: return minZ - 1
                }
            }
            for i in p.images.indices where selection.imageIds.contains(p.images[i].id) {
                p.images[i].zIndex = nextZ(p.images[i].zIndex)
            }
            for i in p.textBoxes.indices where selection.textBoxIds.contains(p.textBoxes[i].id) {
                p.textBoxes[i].zIndex = nextZ(p.textBoxes[i].zIndex)
            }
            // Also reorder strokes array for visual Z order
            if !selection.strokeIds.isEmpty {
                let sel = p.strokes.filter { selection.strokeIds.contains($0.id) }
                let rest = p.strokes.filter { !selection.strokeIds.contains($0.id) }
                switch action {
                case .BRING_TO_FRONT, .BRING_FORWARD:
                    p.strokes = rest + sel
                case .SEND_BACKWARD, .SEND_TO_BACK:
                    p.strokes = sel + rest
                }
            }
        }
        showBanner("レイヤー順序を変更しました（\(action.labelJa)）")
    }

    func reorderTextBoxLayer(_ textBoxId: String, action: LayerOrderAction) {
        mutateCurrentPage(pushUndo: true) { p in
            let allZ = p.images.map(\.zIndex) + p.textBoxes.map(\.zIndex)
            let maxZ = allZ.max() ?? 0
            let minZ = allZ.min() ?? 0
            if let idx = p.textBoxes.firstIndex(where: { $0.id == textBoxId }) {
                switch action {
                case .BRING_TO_FRONT: p.textBoxes[idx].zIndex = maxZ + 1
                case .BRING_FORWARD: p.textBoxes[idx].zIndex += 1
                case .SEND_BACKWARD: p.textBoxes[idx].zIndex -= 1
                case .SEND_TO_BACK: p.textBoxes[idx].zIndex = minZ - 1
                }
            }
        }
        showBanner("テキストの順序を変更しました（\(action.labelJa)）")
    }

    func deleteTextBox(_ textBoxId: String) {
        mutateCurrentPage(pushUndo: true) { p in
            p.textBoxes.removeAll { $0.id == textBoxId }
        }
        if selectedTextBoxId == textBoxId {
            selectedTextBoxId = nil
            selectedTextBoxViewRect = nil
        }
        showBanner("テキストボックスを削除しました")
    }

    func captureLassoScreenshotImage(scale: CGFloat = 3.0) -> UIImage? {
        guard let nb = currentNotebook, let page = currentPage,
              let rect = selection.screenshotBounds, rect.width >= 6, rect.height >= 6 else { return nil }
        guard let fullImg = repository.renderPageImage(nb, pageIndex: currentPageIndex, scale: scale, includePaperBackground: true),
              let cg = fullImg.cgImage else { return nil }
        let pxPerPtX = CGFloat(cg.width) / CGFloat(max(1, page.widthPt))
        let pxPerPtY = CGFloat(cg.height) / CGFloat(max(1, page.heightPt))
        let cropRect = CGRect(
            x: max(0, CGFloat(rect.left) * pxPerPtX),
            y: max(0, CGFloat(rect.top) * pxPerPtY),
            width: min(CGFloat(cg.width), CGFloat(rect.width) * pxPerPtX),
            height: min(CGFloat(cg.height), CGFloat(rect.height) * pxPerPtY)
        ).integral
        guard cropRect.width >= 2, cropRect.height >= 2, let cropped = cg.cropping(to: cropRect) else { return nil }
        return UIImage(cgImage: cropped, scale: scale, orientation: .up)
    }

    func cropSelectionAndPasteAsImage() {
        guard let img = captureLassoScreenshotImage(scale: 3.0),
              let nb = currentNotebook, let rect = selection.screenshotBounds else {
            showBanner("スクショ範囲を取得できませんでした")
            return
        }
        guard let savedName = repository.saveImage(img, notebookId: nb.id) else { return }
        let item = PastedImage(
            fileName: savedName,
            x: rect.left + 16,
            y: rect.top + 16,
            width: rect.width,
            height: rect.height
        )
        mutateCurrentPage(pushUndo: true) { $0.images.append(item) }
        selection = LassoSelection()
        showBanner("高画質スクショをページに貼り付けました")
    }

    func copyLassoScreenshotToClipboard() {
        guard let img = captureLassoScreenshotImage(scale: 3.0) else {
            showBanner("スクショ範囲を取得できませんでした")
            return
        }
        UIPasteboard.general.image = img
        showBanner("高画質スクショをクリップボードにコピーしました")
    }

    func recognizeLassoToText() {
        guard let img = captureLassoScreenshotImage(scale: 2.5) else {
            showBanner("選択範囲の画像を生成できませんでした")
            return
        }
        isRecognizingText = true
        let lang = preferences.appLanguage
        Task {
            let text = await TextRecognitionManager.recognizeImage(img, language: lang)
            isRecognizingText = false
            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                showBanner("選択範囲から文字を認識できませんでした")
            } else {
                ocrConvertedText = text
                showOcrConvertSheet = true
            }
        }
    }

    func applyOcrTextToPage(text: String, replaceSelection: Bool) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let page = currentPage else { return }
        let rect = selection.bounds ?? RectBounds(left: page.widthPt * 0.2, top: page.heightPt * 0.2, right: page.widthPt * 0.8, bottom: page.heightPt * 0.35)
        let tb = TextBoxItem(
            text: trimmed,
            x: rect.left,
            y: rect.top,
            width: max(140, rect.width),
            height: max(40, rect.height),
            fontSizePt: 16,
            colorArgb: penSettings.colorArgb
        )
        mutateCurrentPage(pushUndo: true) { p in
            if replaceSelection {
                p.strokes.removeAll { selection.strokeIds.contains($0.id) }
            }
            p.textBoxes.append(tb)
        }
        selection = LassoSelection()
        showOcrConvertSheet = false
        showBanner("認識したテキストを配置しました")
    }

    // MARK: - Page Management, Bookmarks, Mask Tapes, Notebook Duplicate

    func rotatePages90(at indices: Set<Int>) {
        guard var nb = currentNotebook else { return }
        for idx in indices where idx >= 0 && idx < nb.pages.count {
            let oldW = nb.pages[idx].widthPt
            let oldH = nb.pages[idx].heightPt
            nb.pages[idx].widthPt = oldH
            nb.pages[idx].heightPt = oldW
            for i in nb.pages[idx].strokes.indices {
                for j in nb.pages[idx].strokes[i].points.indices {
                    let x = nb.pages[idx].strokes[i].points[j].x
                    let y = nb.pages[idx].strokes[i].points[j].y
                    nb.pages[idx].strokes[i].points[j].x = oldH - y
                    nb.pages[idx].strokes[i].points[j].y = x
                }
            }
            for i in nb.pages[idx].images.indices {
                let im = nb.pages[idx].images[i]
                nb.pages[idx].images[i].x = oldH - (im.y + im.height)
                nb.pages[idx].images[i].y = im.x
                nb.pages[idx].images[i].width = im.height
                nb.pages[idx].images[i].height = im.width
            }
            for i in nb.pages[idx].textBoxes.indices {
                let tb = nb.pages[idx].textBoxes[i]
                nb.pages[idx].textBoxes[i].x = oldH - (tb.y + tb.height)
                nb.pages[idx].textBoxes[i].y = tb.x
            }
        }
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
        showBanner("\(indices.count)ページを90°回転しました")
    }

    func movePage(from: Int, to: Int) {
        guard var nb = currentNotebook,
              from >= 0, from < nb.pages.count,
              to >= 0, to < nb.pages.count, from != to else { return }
        let moved = nb.pages.remove(at: from)
        nb.pages.insert(moved, at: to)
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        if currentPageIndex == from { currentPageIndex = to }
        repository.saveNotebook(nb)
    }

    func togglePageBookmark(at index: Int, label: String? = nil) {
        guard var nb = currentNotebook, index >= 0, index < nb.pages.count else { return }
        if let label = label {
            nb.pages[index].isBookmarked = true
            nb.pages[index].bookmarkTitle = label
        } else {
            nb.pages[index].isBookmarked.toggle()
        }
        nb.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        currentNotebook = nb
        repository.saveNotebook(nb)
    }

    func changeCurrentPageTemplate(template: PaperTemplate, background: PaperBackgroundColor) {
        mutateCurrentPage(pushUndo: true) { p in
            p.template = template
            p.backgroundColor = background
        }
        showBanner("このページの用紙を変更しました")
    }

    func clearCurrentPage() {
        mutateCurrentPage(pushUndo: true) { p in
            p.strokes.removeAll()
            p.images.removeAll()
            p.textBoxes.removeAll()
            p.maskTapes.removeAll()
        }
        selection = LassoSelection()
        showBanner("現在のページをクリアしました")
    }

    func setAllMaskTapesRevealed(_ revealed: Bool) {
        mutateCurrentPage(pushUndo: false) { p in
            for i in p.maskTapes.indices {
                p.maskTapes[i].isRevealed = revealed
            }
        }
        showBanner(revealed ? "すべての暗記シートを開きました" : "すべての暗記シートを隠しました")
    }

    func duplicateNotebook(_ id: String) {
        guard var orig = notebooks.first(where: { $0.id == id }) else { return }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        orig.id = UUID().uuidString
        orig.title = "\(orig.title) (コピー)"
        orig.createdAt = now
        orig.updatedAt = now
        orig.pages = orig.pages.map { var p = $0; p.id = UUID().uuidString; return p }
        repository.saveNotebook(orig)
        notebooks = repository.listNotebooks()
        showBanner("ノートを複製しました")
    }

    func moveToolOrder(from: Int, to: Int) {
        var order = preferences.normalizedToolOrder()
        guard from >= 0, from < order.count, to >= 0, to < order.count, from != to else { return }
        let item = order.remove(at: from)
        order.insert(item, at: to)
        updatePreferences { $0.toolOrder = order }
    }

    func toggleToolVisibility(_ tool: ActiveTool) {
        if tool == .PEN { return }
        updatePreferences { prefs in
            if prefs.hiddenTools.contains(tool.rawValue) {
                prefs.hiddenTools.remove(tool.rawValue)
            } else {
                prefs.hiddenTools.insert(tool.rawValue)
            }
        }
    }

    func resetToolOrder() {
        updatePreferences {
            $0.toolOrder = ActiveTool.allCases
            $0.hiddenTools = []
        }
        showBanner("ツールバー設定を初期状態に戻しました")
    }

    func reorderNotebook(fromId: String, toId: String) {
        guard fromId != toId else { return }
        var order = preferences.notebookOrder.filter { id in notebooks.contains(where: { $0.id == id }) }
        for nb in notebooks.sorted(by: { $0.updatedAt > $1.updatedAt }) {
            if !order.contains(nb.id) { order.append(nb.id) }
        }
        guard let fromIdx = order.firstIndex(of: fromId),
              let toIdx = order.firstIndex(of: toId),
              fromIdx != toIdx else { return }
        let moved = order.remove(at: fromIdx)
        order.insert(moved, at: toIdx)
        updatePreferences { $0.notebookOrder = order }
    }

    func reorderFolder(from: String, to: String) {
        guard from != to else { return }
        let nbFolders = Set(notebooks.map(\.folderName).filter { !$0.isEmpty })
        var order = preferences.customFolders
        for f in nbFolders.sorted() where !order.contains(f) {
            order.append(f)
        }
        guard let fromIdx = order.firstIndex(of: from),
              let toIdx = order.firstIndex(of: to),
              fromIdx != toIdx else { return }
        let moved = order.remove(at: fromIdx)
        order.insert(moved, at: toIdx)
        updatePreferences { $0.customFolders = order }
    }

    func toggleSqueezePalette(at viewPoint: CGPoint) {
        if isSqueezePaletteVisible {
            isSqueezePaletteVisible = false
        } else {
            squeezePalettePos = viewPoint
            isSqueezePaletteVisible = true
        }
    }

    func handleApplePencilDoubleTap() {
        switch preferences.stylusDoubleTapAction {
        case .TOGGLE_ERASER:
            if activeTool == .ERASER { activeTool = prevToolBeforeEraser }
            else { prevToolBeforeEraser = activeTool; activeTool = .ERASER }
        case .TOGGLE_LASSO:
            activeTool = activeTool == .LASSO ? .PEN : .LASSO
        case .PREVIOUS_TOOL:
            let tmp = activeTool
            activeTool = prevToolBeforeEraser
            prevToolBeforeEraser = tmp
        case .TOGGLE_HIGHLIGHTER:
            activeTool = activeTool == .HIGHLIGHTER ? .PEN : .HIGHLIGHTER
        case .UNDO:
            undo()
        case .NONE:
            break
        }
    }

    func performGestureAction(_ action: GestureAction) {
        switch action {
        case .NONE:
            return
        case .UNDO:
            guard canUndo else { return }
            undo()
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            showBanner("1つ戻しました")
        case .REDO:
            guard canRedo else { return }
            redo()
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            showBanner("1つ進めました")
        case .FIT_ZOOM:
            fitResetTrigger += 1
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            showBanner("表示をリセットしました")
        case .TOGGLE_ERASER:
            if activeTool == .ERASER { activeTool = prevToolBeforeEraser }
            else { prevToolBeforeEraser = activeTool; activeTool = .ERASER }
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        case .TOGGLE_LASSO:
            activeTool = activeTool == .LASSO ? .PEN : .LASSO
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
    }

    // MARK: - OCR (Apple Vision)

    func runOcrOnCurrentPage() {
        guard let nb = currentNotebook, !isRecognizingText else { return }
        guard let img = repository.renderPageImage(nb, pageIndex: currentPageIndex, scale: 2.0, includePaperBackground: false) else { return }
        isRecognizingText = true
        let lang = preferences.appLanguage
        Task {
            let text = await TextRecognitionManager.recognizeImage(img, language: lang)
            mutateCurrentPage(pushUndo: false) { p in
                p.recognizedText = text
            }
            isRecognizingText = false
            showBanner(text.isEmpty ? "文字を検出できませんでした" : "文字認識完了（検索対象に追加しました）")
        }
    }

    func recognizeAllNotebooksForSearch() {
        guard !isRecognizingText else { return }
        isRecognizingText = true
        let lang = preferences.appLanguage
        let snapshot = notebooks
        Task {
            var updatedCount = 0
            for var nb in snapshot {
                var changed = false
                for idx in nb.pages.indices {
                    if !nb.pages[idx].strokes.isEmpty || nb.pages[idx].pdfFileName != nil {
                        if let img = repository.renderPageImage(nb, pageIndex: idx, scale: 1.5, includePaperBackground: false) {
                            let text = await TextRecognitionManager.recognizeImage(img, language: lang)
                            if !text.isEmpty && text != nb.pages[idx].recognizedText {
                                nb.pages[idx].recognizedText = text
                                changed = true
                            }
                        }
                    }
                }
                if changed {
                    repository.saveNotebook(nb)
                    updatedCount += 1
                }
            }
            notebooks = repository.listNotebooks()
            if let cur = currentNotebook {
                currentNotebook = notebooks.first { $0.id == cur.id }
            }
            isRecognizingText = false
            showBanner("全ノート一括OCR完了（\(updatedCount)冊を更新）")
        }
    }

    // MARK: - Image Cropping

    func applyImageCrop(imageId: String, left: Double, top: Double, right: Double, bottom: Double) {
        let cl = max(0.0, min(0.92, left))
        let ct = max(0.0, min(0.92, top))
        let cr = max(cl + 0.05, min(1.0, right))
        let cb = max(ct + 0.05, min(1.0, bottom))
        mutateCurrentPage(pushUndo: true) { p in
            if let idx = p.images.firstIndex(where: { $0.id == imageId }) {
                let oldSpanX = max(0.05, p.images[idx].cropRight - p.images[idx].cropLeft)
                let oldSpanY = max(0.05, p.images[idx].cropBottom - p.images[idx].cropTop)
                let newSpanX = cr - cl
                let newSpanY = cb - ct
                p.images[idx].cropLeft = cl
                p.images[idx].cropTop = ct
                p.images[idx].cropRight = cr
                p.images[idx].cropBottom = cb
                p.images[idx].width = max(24, p.images[idx].width * (newSpanX / oldSpanX))
                p.images[idx].height = max(24, p.images[idx].height * (newSpanY / oldSpanY))
            }
        }
        croppingImageItem = nil
        showBanner("画像をトリミングしました")
    }

    // MARK: - Smart Paste (Auto-Link Selected Text / Fetch URL Title Card / Paste Image)

    func smartPasteFromClipboard() {
        guard let page = currentPage else { return }
        if let img = UIPasteboard.general.image {
            pasteImageToCurrentPage(img)
            return
        }
        guard let rawText = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines),
              !rawText.isEmpty else {
            showBanner("クリップボードに貼り付け可能な内容がありません")
            return
        }

        let isUrl = rawText.lowercased().hasPrefix("http://") || rawText.lowercased().hasPrefix("https://")
        if isUrl {
            // If a TextBox is currently selected with Lasso, turn it into a hyperlink without overwriting its text!
            if selection.textBoxIds.count == 1, let tbId = selection.textBoxIds.first {
                mutateCurrentPage(pushUndo: true) { p in
                    if let idx = p.textBoxes.firstIndex(where: { $0.id == tbId }) {
                        p.textBoxes[idx].linkUrl = rawText
                    }
                }
                showBanner("選択中のテキストをハイパーリンク化しました")
                return
            }
            // Standalone URL -> fetch page title asynchronously and insert a Link Card!
            showBanner("リンク先のタイトルを取得中...")
            let fallbackHost = URL(string: rawText)?.host ?? rawText
            let cx = page.widthPt * 0.2
            let cy = page.heightPt * 0.3
            Task {
                let title = await fetchWebPageTitle(urlString: rawText) ?? fallbackHost
                let cardText = "🔗 \(title)\n\(fallbackHost)"
                let tb = TextBoxItem(
                    text: cardText,
                    x: cx,
                    y: cy,
                    width: min(320, max(180, page.widthPt * 0.55)),
                    height: 54,
                    fontSizePt: 14,
                    colorArgb: .argb(0xFF1D4ED8),
                    isBold: true,
                    linkUrl: rawText
                )
                mutateCurrentPage(pushUndo: true) { $0.textBoxes.append(tb) }
                showBanner("リンクカードを貼り付けました")
            }
            return
        }

        // Plain text paste
        let tb = TextBoxItem(
            text: rawText,
            x: page.widthPt * 0.2,
            y: page.heightPt * 0.3,
            width: min(340, max(160, page.widthPt * 0.6)),
            height: 60,
            fontSizePt: 16,
            colorArgb: penSettings.colorArgb
        )
        mutateCurrentPage(pushUndo: true) { $0.textBoxes.append(tb) }
        showBanner("テキストを貼り付けました")
    }

    private func fetchWebPageTitle(urlString: String) async -> String? {
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url)
        req.timeoutInterval = 4.5
        req.setValue("Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X)", forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let html = String(data: data.prefix(65536), encoding: .utf8) ?? String(data: data.prefix(65536), encoding: .shiftJIS) else {
            return nil
        }
        guard let startRange = html.range(of: "<title", options: .caseInsensitive),
              let gtRange = html.range(of: ">", range: startRange.upperBound..<html.endIndex),
              let endRange = html.range(of: "</title>", options: .caseInsensitive, range: gtRange.upperBound..<html.endIndex) else {
            return nil
        }
        let raw = String(html[gtRange.upperBound..<endRange.lowerBound])
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return raw.isEmpty ? nil : String(raw.prefix(64))
    }

    // MARK: - PDF Text Gesture Annotation (Highlight / Underline / Copy / Dictionary)

    func applyPdfGestureHighlight(colorArgb: Int32 = .argb(0xFFFFF026)) {
        guard let sel = pdfTextSelection else { return }
        let r = sel.rectPt
        let midY = (r.top + r.bottom) * 0.5
        let h = max(10.0, min(28.0, r.height * 1.05))
        let pts = [
            StrokePoint(x: r.left, y: midY, pressure: 0.5, width: h),
            StrokePoint(x: r.right, y: midY, pressure: 0.5, width: h)
        ]
        let st = Stroke(
            penType: .HIGHLIGHTER,
            colorArgb: colorArgb,
            baseWidth: h,
            alpha: 0.45,
            points: pts,
            isStraightLine: true
        )
        mutateCurrentPage(pushUndo: true) { $0.strokes.append(st) }
        pdfTextSelection = nil
        showBanner("PDFテキストをハイライトしました")
    }

    func applyPdfGestureUnderline(colorArgb: Int32 = .argb(0xFFEF4444)) {
        guard let sel = pdfTextSelection else { return }
        let r = sel.rectPt
        let y = r.bottom + 1.5
        let pts = [
            StrokePoint(x: r.left, y: y, pressure: 0.5, width: 2.0),
            StrokePoint(x: r.right, y: y, pressure: 0.5, width: 2.0)
        ]
        let st = Stroke(
            penType: .BALLPOINT,
            colorArgb: colorArgb,
            baseWidth: 2.0,
            alpha: 1.0,
            points: pts,
            isStraightLine: true
        )
        mutateCurrentPage(pushUndo: true) { $0.strokes.append(st) }
        pdfTextSelection = nil
        showBanner("PDFテキストに下線を引きました")
    }

    // MARK: - Manual Backup Restore (PortableSyncArchive JSON)

    func restoreManualBackup(from url: URL) {
        let accessing = url.startAccessingSecurityScopedResource()
        defer { if accessing { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url),
              let archive = try? JSONDecoder().decode(PortableSyncArchive.self, from: data) else {
            showBanner("バックアップファイルの読み込みに失敗しました")
            return
        }
        var restoredCount = 0
        for nb in archive.notebooks {
            let nbId = nb.id
            repository.saveNotebook(nb)
            let prefix = "\(nbId)/"
            for (k, b64) in archive.blobs where k.hasPrefix(prefix) {
                let rel = String(k.dropFirst(prefix.count))
                if let bin = Data(base64Encoded: b64) {
                    let dest: URL
                    if rel.hasPrefix("assets/") {
                        dest = repository.assetsDir(nbId).appendingPathComponent(String(rel.dropFirst("assets/".count)))
                    } else {
                        dest = repository.notebookDir(nbId).appendingPathComponent(rel)
                    }
                    try? bin.write(to: dest)
                }
            }
            restoredCount += 1
        }
        if !archive.folders.isEmpty {
            updatePreferences { prefs in
                let merged = Set(prefs.customFolders + archive.folders).sorted()
                prefs.customFolders = merged
            }
        }
        notebooks = repository.listNotebooks()
        showBanner("バックアップから \(restoredCount) 冊のノートを復元しました")
    }

    // MARK: - Cloud Sync

    func setCloudSyncFolder(_ url: URL) {
        if cloudSync.saveFolderBookmark(url) {
            updatePreferences { $0.cloudSyncFolderName = url.lastPathComponent }
            Task { await syncCloudNow(silent: false) }
        } else {
            showBanner("同期フォルダの保存に失敗しました")
        }
    }

    func setCloudSyncFile(_ url: URL) {
        if cloudSync.saveSingleFileBookmark(url) {
            updatePreferences { $0.cloudSyncFolderName = url.lastPathComponent }
            Task { await syncCloudNow(silent: false) }
        } else {
            showBanner("同期ファイルの保存に失敗しました")
        }
    }

    func buildInitialSyncFileData() -> Data {
        cloudSync.buildExportArchiveData(
            repository: repository,
            localFolders: preferences.customFolders,
            localDeletedNotebooks: preferences.deletedNotebookIds
        )
    }

    func syncCloudNow(silent: Bool = false) async {
        guard !isCloudSyncing else { return }
        isCloudSyncing = true
        cloudSyncError = nil
        let outcome = await cloudSync.syncNow(
            repository: repository,
            localFolders: preferences.customFolders,
            lastSyncedAtMap: preferences.lastSyncedAtMap,
            localDeletedNotebooks: preferences.deletedNotebookIds
        )
        isCloudSyncing = false
        if outcome.success {
            updatePreferences { prefs in
                prefs.customFolders = outcome.mergedFolders
                prefs.deletedNotebookIds = outcome.mergedDeletedNotebooks
                prefs.lastSyncedAtMap = outcome.updatedSyncedAtMap
                prefs.cloudSyncFolderName = outcome.folderName
                prefs.lastCloudSyncAt = Int64(Date().timeIntervalSince1970 * 1000)
                prefs.lastCloudSyncSummary = outcome.message.replacingOccurrences(of: "同期完了: ", with: "")
            }
            notebooks = repository.listNotebooks()
            let validIds = Set(notebooks.map(\.id))
            openTabs.removeAll { !validIds.contains($0.notebookId) }
            if let cur = currentNotebook {
                currentNotebook = notebooks.first { $0.id == cur.id }
            }
            if !silent { showBanner(outcome.message) }
        } else {
            cloudSyncError = outcome.message
            if !silent { showBanner(outcome.message) }
        }
    }

    // MARK: - In-App Update Check

    func checkForUpdates(silent: Bool = false) {
        guard !isCheckingUpdate else { return }
        isCheckingUpdate = true
        Task {
            let info = await updateManager.checkForUpdate()
            updateInfo = info
            isCheckingUpdate = false
            if !silent {
                if let err = info.errorMessage { showBanner(err) }
                else if info.hasUpdate { showBanner("新しいバージョン v\(info.latestVersionName) が利用可能です") }
                else { showBanner("最新バージョン (v\(info.currentVersionName)) です") }
            }
        }
    }

    func commitEditingTextBox() {
        guard let tb = editingTextBox else { return }
        editingTextBox = nil
        let trimmed = tb.text.trimmingCharacters(in: .whitespacesAndNewlines)
        mutateCurrentPage(pushUndo: true) { p in
            if let idx = p.textBoxes.firstIndex(where: { $0.id == tb.id }) {
                if trimmed.isEmpty {
                    p.textBoxes.remove(at: idx)
                } else {
                    p.textBoxes[idx] = tb
                }
            } else if !trimmed.isEmpty {
                p.textBoxes.append(tb)
            }
        }
        selectedTextBoxId = nil
        selectedTextBoxViewRect = nil
    }

    func startInlineTextBox(at pagePt: CGPoint, viewPos: CGPoint) {
        commitEditingTextBox()
        let newTb = TextBoxItem(
            text: "",
            x: Double(pagePt.x),
            y: Double(pagePt.y),
            width: 240,
            height: 76,
            fontSizePt: textSettings.fontSizePt,
            colorArgb: textSettings.colorArgb,
            isBold: textSettings.isBold,
            isItalic: textSettings.isItalic,
            isUnderline: textSettings.isUnderline,
            fontFamily: textSettings.fontFamily,
            textAlign: textSettings.textAlign,
            listStyle: textSettings.listStyle,
            isVertical: textSettings.isVertical
        )
        selectedTextBoxId = newTb.id
        selectedTextBoxViewRect = CGRect(
            x: viewPos.x,
            y: viewPos.y,
            width: 220 * canvasViewScale,
            height: 60 * canvasViewScale
        )
        editingTextBox = newTb
        emptyLongPressMenu = nil
    }
}

struct TextStyleSettings: Equatable {
    var fontFamily: String = "SYSTEM"
    var fontSizePt: Double = 16
    var colorArgb: Int32 = .argb(0xFF1A1C20)
    var isBold: Bool = false
    var isItalic: Bool = false
    var isUnderline: Bool = false
    var textAlign: String = "LEFT"
    var listStyle: String = "NONE"
    var isVertical: Bool = false
}

struct EmptyLongPressContext: Equatable {
    var viewPos: CGPoint
    var pagePt: CGPoint
}

