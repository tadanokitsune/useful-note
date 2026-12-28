import Foundation
import SwiftUI
import UIKit

struct OpenNotebookTab: Identifiable, Equatable {
    var id: String { notebookId }
    let notebookId: String
    var title: String
    var pageIndex: Int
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
    @Published var penSettings: PenSettings = PenSettings()
    @Published var highlighterSettings: HighlighterSettings = HighlighterSettings()
    @Published var eraserMode: EraserMode = .STANDARD
    @Published var eraserRadiusPt: Double = 14.0

    @Published var isReadOnly: Bool = false
    @Published var isPresentation: Bool = false
    @Published var isDualView: Bool = false
    @Published var dualSecondaryPageIndex: Int = 0
    @Published var isZoomBoxOpen: Bool = false
    @Published var zoomTargetRect: RectBounds = RectBounds(left: 24, top: 48, right: 140, bottom: 108)
    @Published var showPageSidebar: Bool = false
    @Published var isRulerVisible: Bool = false
    @Published var rulerCenterPt: CGPoint = CGPoint(x: 297, y: 400)
    @Published var rulerAngleDeg: Double = 0
    @Published var isEyedropperActive: Bool = false
    @Published var isStudyTimerVisible: Bool = false
    @Published var currentZoomPercent: Int = 100
    @Published var fitResetTrigger: Int = 0

    @Published var selection: LassoSelection = LassoSelection()
    @Published var editingTextBox: TextBoxItem? = nil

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
        cover: CoverTemplate?
    ) {
        let w = orientation == .LANDSCAPE ? max(size.widthPt, size.heightPt) : min(size.widthPt, size.heightPt)
        let h = orientation == .LANDSCAPE ? min(size.widthPt, size.heightPt) : max(size.widthPt, size.heightPt)
        let page = PageData(widthPt: Double(w), heightPt: Double(h), template: template, backgroundColor: bg)
        let nb = Notebook(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "無題のノート" : title,
            defaultPaperSize: size,
            defaultOrientation: orientation,
            defaultTemplate: template,
            defaultBackgroundColor: bg,
            folderName: folder,
            coverTemplate: cover?.rawValue,
            pages: [page]
        )
        repository.saveNotebook(nb)
        notebooks = repository.listNotebooks()
        openNotebook(nb, pageIndex: 0)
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
}
