import SwiftUI
import UniformTypeIdentifiers

enum HomeSortMode: String, CaseIterable {
    case date, name, type
}

struct HomeView: View {
    @ObservedObject var store: AppStore

    @State private var selectedFolder: String = "ALL"
    @State private var sortMode: HomeSortMode = .date
    @State private var searchQuery: String = ""

    @State private var showNewNotebookSheet = false
    @State private var showNewFolderAlert = false
    @State private var newFolderName = ""
    @State private var newFolderColor: Int32 = FolderColorOption.palette[0].argb

    @State private var showSettingsSheet = false
    @State private var showCloudPopover = false
    @State private var showFileImporter = false
    @State private var showFolderPicker = false
    @State private var showSyncFilePicker = false
    @State private var showSyncFileCreator = false
    @State private var exportSyncDoc = SyncJsonDocument(data: Data("{}".utf8))
    @State private var showBackupExporter = false
    @State private var showBackupImporter = false
    @State private var pendingSettingsAction: (() -> Void)? = nil

    @State private var renameTarget: Notebook? = nil
    @State private var renameInput: String = ""
    @State private var renameFolderTarget: String? = nil
    @State private var renameFolderInput: String = ""
    @State private var moveFolderTarget: Notebook? = nil
    @State private var coverEditTarget: Notebook? = nil
    @State private var draggedPayload: String? = nil
    @State private var highlightedDropKey: String? = nil

    private var gridItemMinWidth: CGFloat {
        switch store.preferences.homeItemSize {
        case .SMALL: return 104
        case .MEDIUM: return 152
        case .LARGE: return 212
        }
    }

    private var gridItemMaxWidth: CGFloat {
        switch store.preferences.homeItemSize {
        case .SMALL: return 138
        case .MEDIUM: return 200
        case .LARGE: return 280
        }
    }

    private var gridItemSpacing: CGFloat {
        switch store.preferences.homeItemSize {
        case .SMALL: return 12
        case .MEDIUM: return 18
        case .LARGE: return 22
        }
    }

    private var allFolders: [String] {
        var ordered = store.preferences.customFolders
        let fromNbs = Set(store.notebooks.map(\.folderName).filter { !$0.isEmpty })
        for f in fromNbs.sorted() where !ordered.contains(f) {
            ordered.append(f)
        }
        return ordered
    }

    private var visibleNotebooks: [Notebook] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filtered = store.notebooks.filter { nb in
            if !q.isEmpty {
                if nb.title.lowercased().contains(q) || nb.folderName.lowercased().contains(q) { return true }
                return nb.pages.contains { $0.recognizedText.lowercased().contains(q) || $0.textBoxes.contains { $0.text.lowercased().contains(q) } }
            }
            if selectedFolder == "ALL" { return nb.folderName.isEmpty }
            return nb.folderName == selectedFolder
        }
        let customOrder = store.preferences.notebookOrder
        let orderIdx: [String: Int] = Dictionary(uniqueKeysWithValues: customOrder.enumerated().map { ($1, $0) })
        return filtered.sorted { a, b in
            if a.isPinned != b.isPinned { return a.isPinned }
            switch sortMode {
            case .date:
                if let ia = orderIdx[a.id], let ib = orderIdx[b.id] { return ia < ib }
                if orderIdx[a.id] != nil { return true }
                if orderIdx[b.id] != nil { return false }
                return a.updatedAt > b.updatedAt
            case .name: return a.title.localizedStandardCompare(b.title) == .orderedAscending
            case .type:
                if a.isPdfNotebook != b.isPdfNotebook { return a.isPdfNotebook }
                return a.updatedAt > b.updatedAt
            }
        }
    }

    private var hasUnsyncedChanges: Bool {
        guard let lastSync = store.preferences.lastCloudSyncAt else { return false }
        let newestNb = store.notebooks.map(\.updatedAt).max() ?? 0
        let newestDel = store.preferences.deletedNotebookIds.values.max() ?? 0
        return max(newestNb, newestDel) > lastSync + 1500
    }

    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                // Top Update Banner (when newer GitHub IPA is available)
                if let info = store.updateInfo, info.hasUpdate, let ipaUrl = info.ipaDownloadUrl {
                    HStack(spacing: 10) {
                        Image(systemName: "arrow.down.circle.fill").foregroundStyle(.white)
                        Text("新しいバージョン v\(info.latestVersionName) が利用可能")
                            .font(.caption.bold())
                            .foregroundStyle(.white)
                        Spacer()
                        Button("更新") {
                            store.updateManager.openUpdateInstall(ipaUrl: ipaUrl)
                        }
                        .font(.caption.bold())
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(Color.white)
                        .foregroundStyle(Color.accentColor)
                        .clipShape(Capsule())
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Color.accentColor)
                }

                // Documents Title Bar + Date / Name / Type Segmented Control
                HStack(spacing: 12) {
                    if selectedFolder != "ALL" {
                        Button {
                            selectedFolder = "ALL"
                        } label: {
                            Image(systemName: "chevron.left")
                                .font(.title3.bold())
                        }
                    }
                    Text(selectedFolder == "ALL" ? store.tr("documents") : selectedFolder)
                        .font(.largeTitle.bold())
                        .lineLimit(1)
                    Spacer()
                    Picker("", selection: $sortMode) {
                        Text(store.tr("sort_date")).tag(HomeSortMode.date)
                        Text(store.tr("sort_name")).tag(HomeSortMode.name)
                        Text(store.tr("sort_type")).tag(HomeSortMode.type)
                    }
                    .pickerStyle(.segmented)
                    .frame(maxWidth: 220)
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)
                .padding(.bottom, 8)

                // Search bar
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField(store.tr("search_placeholder"), text: $searchQuery)
                        .textFieldStyle(.plain)
                    if !searchQuery.isEmpty {
                        Button { searchQuery = "" } label: {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(Color(.secondarySystemBackground))
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .padding(.horizontal, 20)
                .padding(.bottom, 12)

                // Unified Adaptive Grid (+ New..., Folders, Notebooks) + Quick Size Selector
                HStack {
                    Spacer()
                    Picker("表示サイズ", selection: Binding(
                        get: { store.preferences.homeItemSize },
                        set: { sz in store.updatePreferences { $0.homeItemSize = sz } }
                    )) {
                        ForEach(HomeItemSize.allCases) { sz in
                            Text(sz.labelJa).tag(sz)
                        }
                    }
                    .pickerStyle(.segmented)
                    .frame(width: 150)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 6)

                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: gridItemMinWidth, maximum: gridItemMaxWidth), spacing: gridItemSpacing)], spacing: gridItemSpacing + 4) {
                        // 1. Blue Dashed "+ New..." Card
                        Menu {
                            Button {
                                showNewNotebookSheet = true
                            } label: {
                                Label(store.tr("new_note"), systemImage: "book.closed")
                            }
                            if selectedFolder == "ALL" {
                                Button {
                                    newFolderName = ""
                                    newFolderColor = FolderColorOption.palette[0].argb
                                    showNewFolderAlert = true
                                } label: {
                                    Label(store.tr("add_folder"), systemImage: "folder.badge.plus")
                                }
                            }
                            Button {
                                showFileImporter = true
                            } label: {
                                Label(store.tr("import_pdf"), systemImage: "square.and.arrow.up")
                            }
                        } label: {
                            VStack(spacing: 8) {
                                RoundedRectangle(cornerRadius: 14)
                                    .strokeBorder(style: StrokeStyle(lineWidth: 2, dash: [7, 5]))
                                    .foregroundStyle(Color.accentColor)
                                    .aspectRatio(0.76, contentMode: .fit)
                                    .overlay(
                                        Image(systemName: "plus")
                                            .font(.system(size: 34, weight: .light))
                                            .foregroundStyle(Color.accentColor)
                                    )
                                Text(store.tr("new_ellipsis"))
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(Color.accentColor)
                            }
                        }

                        // 2. 3D Customizable-Color Folders (in root Documents view)
                        if selectedFolder == "ALL" && searchQuery.isEmpty {
                            ForEach(allFolders, id: \.self) { folder in
                                let count = store.notebooks.filter { $0.folderName == folder }.count
                                let swatch = FolderColorOption.match(store.preferences.folderColors[folder])
                                let dropKey = "folder:\(folder)"
                                let isDropTarget = highlightedDropKey == dropKey
                                let isNbOverFolder = isDropTarget && (draggedPayload?.hasPrefix("nb:") == true)
                                FolderGridCardView(
                                    name: folder,
                                    count: count,
                                    swatch: swatch,
                                    onOpen: { selectedFolder = folder },
                                    onRename: {
                                        renameFolderTarget = folder
                                        renameFolderInput = folder
                                    },
                                    onChangeColor: { argb in
                                        store.updatePreferences { $0.folderColors[folder] = argb }
                                    },
                                    onDelete: { store.deleteFolder(folder) }
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 16)
                                        .stroke(isDropTarget ? Color.accentColor : Color.clear, lineWidth: 3)
                                )
                                .overlay(alignment: .top) {
                                    if isNbOverFolder {
                                        Text("フォルダへ移動")
                                            .font(.caption2.bold())
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 3)
                                            .background(Color.accentColor)
                                            .foregroundStyle(.white)
                                            .clipShape(Capsule())
                                            .offset(y: -8)
                                    }
                                }
                                .scaleEffect(isDropTarget ? 1.04 : 1.0)
                                .animation(.easeOut(duration: 0.15), value: isDropTarget)
                                .onDrag {
                                    draggedPayload = dropKey
                                    return NSItemProvider(object: dropKey as NSString)
                                }
                                .onDrop(
                                    of: [.plainText],
                                    delegate: HomeCardDropDelegate(
                                        targetKey: dropKey,
                                        draggedPayload: $draggedPayload,
                                        highlightedDropKey: $highlightedDropKey
                                    ) { payload in
                                        if payload.hasPrefix("nb:") {
                                            let nbId = String(payload.dropFirst(3))
                                            store.setNotebookFolder(nbId, folder: folder)
                                            store.showBanner("「\(folder)」フォルダへ移動しました")
                                        } else if payload.hasPrefix("folder:") {
                                            let fromFolder = String(payload.dropFirst(7))
                                            store.reorderFolder(from: fromFolder, to: folder)
                                        }
                                    }
                                )
                            }
                        }

                        // 3. Notebooks
                        ForEach(visibleNotebooks) { nb in
                            let dropKey = "nb:\(nb.id)"
                            let isDropTarget = highlightedDropKey == dropKey
                            NotebookGridCardView(
                                notebook: nb,
                                repository: store.repository,
                                onOpen: { store.openNotebook(nb) },
                                onTogglePin: { store.togglePinNotebook(nb.id) },
                                onRename: {
                                    renameTarget = nb
                                    renameInput = nb.title
                                },
                                onChangeCover: { coverEditTarget = nb },
                                onDuplicate: { store.duplicateNotebook(nb.id) },
                                onMoveFolder: { moveFolderTarget = nb },
                                onDelete: { store.deleteNotebook(nb.id) }
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(isDropTarget ? Color.accentColor : Color.clear, lineWidth: 3)
                            )
                            .scaleEffect(isDropTarget ? 1.03 : 1.0)
                            .animation(.easeOut(duration: 0.15), value: isDropTarget)
                            .onDrag {
                                draggedPayload = dropKey
                                return NSItemProvider(object: dropKey as NSString)
                            }
                            .onDrop(
                                of: [.plainText],
                                delegate: HomeCardDropDelegate(
                                    targetKey: dropKey,
                                    draggedPayload: $draggedPayload,
                                    highlightedDropKey: $highlightedDropKey
                                ) { payload in
                                    if payload.hasPrefix("nb:") {
                                        let fromId = String(payload.dropFirst(3))
                                        store.reorderNotebook(fromId: fromId, toId: nb.id)
                                    }
                                }
                            )
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 32)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    HStack(spacing: 6) {
                        Image(systemName: "pencil.tip")
                            .foregroundStyle(Color.accentColor)
                        Text("UfulNote")
                            .font(.headline.bold())
                    }
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    // Cloud Sync Status Icon (live indicator + popover)
                    Button {
                        showCloudPopover = true
                    } label: {
                        ZStack(alignment: .bottomTrailing) {
                            if store.isCloudSyncing {
                                ProgressView().scaleEffect(0.75)
                            } else {
                                Image(systemName: store.cloudSyncError != nil ? "icloud.slash" : "icloud")
                                    .foregroundStyle(cloudIconColor)
                            }
                            if !store.isCloudSyncing && store.preferences.lastCloudSyncAt != nil {
                                Circle()
                                    .fill(store.cloudSyncError != nil ? Color.red : (hasUnsyncedChanges ? Color.orange : Color.green))
                                    .frame(width: 8, height: 8)
                                    .offset(x: 2, y: 2)
                            }
                        }
                    }
                    .popover(isPresented: $showCloudPopover) {
                        cloudPopoverContent
                    }

                    // Batch OCR all notebooks for global search
                    Button {
                        store.recognizeAllNotebooksForSearch()
                    } label: {
                        if store.isRecognizingText {
                            ProgressView().scaleEffect(0.75)
                        } else {
                            Image(systemName: "text.viewfinder")
                        }
                    }
                    .disabled(store.isRecognizingText)

                    // Icon-only Upload button
                    Button {
                        showFileImporter = true
                    } label: {
                        Image(systemName: "square.and.arrow.up")
                    }

                    // Language Switcher Globe
                    Menu {
                        ForEach(AppLanguage.allCases) { lang in
                            Button {
                                store.updatePreferences { $0.appLanguage = lang }
                            } label: {
                                HStack {
                                    Text(lang.nativeLabel)
                                    if store.preferences.appLanguage == lang {
                                        Image(systemName: "checkmark")
                                    }
                                }
                            }
                        }
                    } label: {
                        Image(systemName: "globe")
                    }

                    // Settings
                    Button {
                        showSettingsSheet = true
                    } label: {
                        Image(systemName: "gearshape")
                    }
                }
            }
        }
        .navigationViewStyle(.stack)
        .sheet(isPresented: $showNewNotebookSheet) {
            NewNotebookSheet(
                store: store,
                initialFolder: selectedFolder == "ALL" ? "" : selectedFolder,
                availableFolders: allFolders
            )
        }
        .sheet(item: $coverEditTarget) { nb in
            CoverPickerSheet(notebook: nb, store: store)
        }
        .sheet(isPresented: $showSettingsSheet, onDismiss: {
            if let action = pendingSettingsAction {
                pendingSettingsAction = nil
                action()
            }
        }) {
            SettingsSheet(
                store: store,
                onPickCloudFolder: {
                    pendingSettingsAction = { showFolderPicker = true }
                    showSettingsSheet = false
                },
                onPickCloudSyncFile: {
                    pendingSettingsAction = { showSyncFilePicker = true }
                    showSettingsSheet = false
                },
                onCreateCloudSyncFile: {
                    exportSyncDoc = SyncJsonDocument(data: store.buildInitialSyncFileData())
                    pendingSettingsAction = { showSyncFileCreator = true }
                    showSettingsSheet = false
                },
                onExportBackup: {
                    exportSyncDoc = SyncJsonDocument(data: store.buildInitialSyncFileData())
                    pendingSettingsAction = { showBackupExporter = true }
                    showSettingsSheet = false
                },
                onRestoreBackup: {
                    pendingSettingsAction = { showBackupImporter = true }
                    showSettingsSheet = false
                }
            )
        }
        .sheet(isPresented: $showNewFolderAlert) {
            NavigationView {
                Form {
                    Section {
                        HStack {
                            Spacer()
                            MiniFolderPreview(swatch: FolderColorOption.match(newFolderColor))
                                .frame(width: 90, height: 74)
                            Spacer()
                        }
                        .listRowBackground(Color.clear)
                        TextField(store.tr("folder"), text: $newFolderName)
                    }
                    Section(store.tr("change_folder_color")) {
                        HStack(spacing: 12) {
                            ForEach(FolderColorOption.palette) { opt in
                                Circle()
                                    .fill(opt.bottomColor)
                                    .frame(width: 28, height: 28)
                                    .overlay(
                                        Circle()
                                            .stroke(Color.primary, lineWidth: opt.argb == newFolderColor ? 3 : 0)
                                            .padding(-3)
                                    )
                                    .onTapGesture { newFolderColor = opt.argb }
                            }
                        }
                        .padding(.vertical, 6)
                    }
                }
                .navigationTitle(store.tr("add_folder"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(store.tr("cancel")) { showNewFolderAlert = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(store.tr("create")) {
                            store.addFolder(newFolderName, colorArgb: newFolderColor)
                            showNewFolderAlert = false
                        }
                        .disabled(newFolderName.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
        }
        .sheet(item: $moveFolderTarget) { nb in
            NavigationView {
                List {
                    Button("フォルダなし（書類トップ）") {
                        store.setNotebookFolder(nb.id, folder: "")
                        moveFolderTarget = nil
                    }
                    ForEach(allFolders, id: \.self) { folder in
                        Button {
                            store.setNotebookFolder(nb.id, folder: folder)
                            moveFolderTarget = nil
                        } label: {
                            HStack {
                                Image(systemName: "folder.fill")
                                    .foregroundStyle(FolderColorOption.match(store.preferences.folderColors[folder]).bottomColor)
                                Text(folder)
                                Spacer()
                                if nb.folderName == folder { Image(systemName: "checkmark") }
                            }
                        }
                    }
                }
                .navigationTitle("フォルダに移動")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(store.tr("close")) { moveFolderTarget = nil }
                    }
                }
            }
        }
        .alert("ノート名を変更", isPresented: Binding(get: { renameTarget != nil }, set: { if !$0 { renameTarget = nil } })) {
            TextField("ノート名", text: $renameInput)
            Button("保存") {
                if let nb = renameTarget { store.renameNotebook(nb.id, to: renameInput) }
                renameTarget = nil
            }
            Button(store.tr("cancel"), role: .cancel) { renameTarget = nil }
        }
        .alert("フォルダ名を変更", isPresented: Binding(get: { renameFolderTarget != nil }, set: { if !$0 { renameFolderTarget = nil } })) {
            TextField("フォルダ名", text: $renameFolderInput)
            Button(store.tr("save")) {
                if let oldName = renameFolderTarget {
                    store.renameFolder(oldName: oldName, newName: renameFolderInput)
                }
                renameFolderTarget = nil
            }
            Button(store.tr("cancel"), role: .cancel) { renameFolderTarget = nil }
        }
        .background(
            Color.clear
                .fileImporter(
                    isPresented: $showFileImporter,
                    allowedContentTypes: [
                        .pdf,
                        .image,
                        UTType(filenameExtension: "docx") ?? .data,
                        UTType(filenameExtension: "pptx") ?? .data
                    ]
                ) { res in
                    if case .success(let url) = res {
                        store.importDocument(url: url, folder: selectedFolder == "ALL" ? "" : selectedFolder)
                    }
                }
        )
        .background(
            Color.clear
                .fileImporter(isPresented: $showFolderPicker, allowedContentTypes: [.folder]) { res in
                    if case .success(let url) = res {
                        store.setCloudSyncFolder(url)
                    }
                }
        )
        .background(
            Color.clear
                .fileImporter(isPresented: $showSyncFilePicker, allowedContentTypes: [.json]) { res in
                    if case .success(let url) = res {
                        store.setCloudSyncFile(url)
                    }
                }
        )
        .background(
            Color.clear
                .fileExporter(
                    isPresented: $showSyncFileCreator,
                    document: exportSyncDoc,
                    contentType: .json,
                    defaultFilename: "UfulNoteSync.json"
                ) { res in
                    if case .success(let url) = res {
                        store.setCloudSyncFile(url)
                    }
                }
        )
        .background(
            Color.clear
                .fileExporter(
                    isPresented: $showBackupExporter,
                    document: exportSyncDoc,
                    contentType: .json,
                    defaultFilename: "UfulNote_Backup.json"
                ) { res in
                    if case .success = res {
                        store.showBanner("バックアップファイルを保存しました")
                    }
                }
        )
        .background(
            Color.clear
                .fileImporter(isPresented: $showBackupImporter, allowedContentTypes: [.json]) { res in
                    if case .success(let url) = res {
                        store.restoreManualBackup(from: url)
                    }
                }
        )
    }

    private var cloudIconColor: Color {
        if store.cloudSyncError != nil { return .red }
        if store.preferences.lastCloudSyncAt != nil {
            return hasUnsyncedChanges ? .orange : .green
        }
        return .primary
    }

    private var cloudPopoverContent: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(store.tr("cloud_sync")).font(.headline)
                Spacer()
                Text(store.isCloudSyncing ? "同期中..." : (store.cloudSyncError != nil ? "エラー" : (store.preferences.lastCloudSyncAt != nil ? (hasUnsyncedChanges ? "未同期あり" : "同期済み") : "未連携")))
                    .font(.caption.bold())
                    .padding(.horizontal, 8).padding(.vertical, 3)
                    .background(cloudIconColor.opacity(0.15))
                    .foregroundStyle(cloudIconColor)
                    .clipShape(Capsule())
            }
            if let fname = store.preferences.cloudSyncFolderName {
                let kindLabel = store.cloudSync.savedTargetKind == .singleFile ? "同期ファイル" : "同期フォルダ"
                Text("\(kindLabel): \(fname)").font(.caption)
                if let summary = store.preferences.lastCloudSyncSummary {
                    Text(summary).font(.caption).foregroundStyle(.secondary)
                }
            } else {
                Text("iCloud Drive は「フォルダ同期」、Google Drive / OneDrive は iPad の仕様上「Google Drive / OneDrive用 同期ファイル」から選べます。")
                    .font(.caption).foregroundStyle(.secondary)
            }
            if let err = store.cloudSyncError {
                Text(err).font(.caption).foregroundStyle(.red)
            }
            if store.cloudSync.hasSavedTarget {
                Button {
                    showCloudPopover = false
                    Task { await store.syncCloudNow(silent: false) }
                } label: {
                    Label("今すぐ同期", systemImage: "arrow.triangle.2.circlepath")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
            }
            Button {
                showCloudPopover = false
                exportSyncDoc = SyncJsonDocument(data: store.buildInitialSyncFileData())
                showSyncFileCreator = true
            } label: {
                Label("Google Drive / OneDriveに新規同期ファイル作成", systemImage: "doc.badge.plus")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            Button {
                showCloudPopover = false
                showSyncFilePicker = true
            } label: {
                Label("Google Drive / OneDriveの同期ファイルを選択", systemImage: "doc.text")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            Button {
                showCloudPopover = false
                showFolderPicker = true
            } label: {
                Label("フォルダを選択（iCloud Drive等）", systemImage: "folder")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
        }
        .padding()
        .frame(width: 300)
    }
}

private struct SyncJsonDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    var data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        data = configuration.file.regularFileContents ?? Data("{}".utf8)
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

// MARK: - Folder & Notebook Cards

private struct MiniFolderPreview: View {
    let swatch: FolderColorOption
    var body: some View {
        ZStack(alignment: .bottom) {
            GeometryReader { geo in
                let w = geo.size.width
                let h = geo.size.height
                RoundedRectangle(cornerRadius: 8)
                    .fill(swatch.bottomColor)
                    .frame(width: w * 0.44, height: h * 0.28)
                    .position(x: w * 0.22, y: h * 0.14)
                RoundedRectangle(cornerRadius: 12)
                    .fill(LinearGradient(colors: [swatch.topColor, swatch.bottomColor], startPoint: .top, endPoint: .bottom))
                    .frame(width: w, height: h * 0.84)
                    .position(x: w * 0.5, y: h * 0.58)
                    .shadow(color: .black.opacity(0.14), radius: 6, y: 3)
            }
        }
    }
}

private struct FolderGridCardView: View {
    let name: String
    let count: Int
    let swatch: FolderColorOption
    let onOpen: () -> Void
    let onRename: () -> Void
    let onChangeColor: (Int32) -> Void
    let onDelete: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            ZStack(alignment: .bottomLeading) {
                MiniFolderPreview(swatch: swatch)
                    .aspectRatio(1.18, contentMode: .fit)
                Text("\(count)")
                    .font(.caption2.bold())
                    .foregroundStyle(.white)
                    .padding(.horizontal, 7).padding(.vertical, 2)
                    .background(Color.black.opacity(0.2))
                    .clipShape(Capsule())
                    .padding(8)
            }
            .frame(maxWidth: .infinity)
            .aspectRatio(0.76, contentMode: .fit)
            .onTapGesture(perform: onOpen)

            Menu {
                Button(action: onRename) {
                    Label("名前を変更", systemImage: "pencil")
                }
                Menu("フォルダの色を変更") {
                    ForEach(FolderColorOption.palette) { opt in
                        Button { onChangeColor(opt.argb) } label: {
                            Label(opt.argb == swatch.argb ? "選択中" : "色を選択", systemImage: "circle.fill")
                        }
                    }
                }
                Button(role: .destructive, action: onDelete) {
                    Label("フォルダを削除", systemImage: "trash")
                }
            } label: {
                HStack(spacing: 3) {
                    Text(name).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Image(systemName: "chevron.down").font(.caption2)
                }
            }
        }
    }
}

private struct NotebookGridCardView: View {
    let notebook: Notebook
    let repository: NotebookRepository
    let onOpen: () -> Void
    let onTogglePin: () -> Void
    let onRename: () -> Void
    let onChangeCover: () -> Void
    let onDuplicate: () -> Void
    let onMoveFolder: () -> Void
    let onDelete: () -> Void

    private var pageAspectRatio: CGFloat {
        if let p0 = notebook.pages.first, p0.widthPt > 1, p0.heightPt > 1 {
            return min(max(CGFloat(p0.widthPt / p0.heightPt), 0.58), 1.55)
        }
        return notebook.defaultOrientation == .LANDSCAPE ? 1.41 : 0.72
    }

    var body: some View {
        VStack(spacing: 6) {
            ZStack(alignment: .bottom) {
                Color.clear
                    .aspectRatio(0.76, contentMode: .fit)

                ZStack(alignment: .topTrailing) {
                    notebookCoverOrPreview
                        .aspectRatio(pageAspectRatio, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(Color.black.opacity(0.08), lineWidth: 0.75)
                        )
                        .shadow(color: .black.opacity(0.14), radius: 6, y: 3)
                        .onTapGesture(perform: onOpen)

                    // 1-tap Star Pin
                    Button(action: onTogglePin) {
                        Image(systemName: notebook.isPinned ? "star.fill" : "star")
                            .font(.system(size: 13))
                            .foregroundStyle(notebook.isPinned ? Color.orange : Color.secondary)
                            .padding(5)
                            .background(Color.white.opacity(0.88))
                            .clipShape(Circle())
                    }
                    .padding(6)
                }
            }

            Menu {
                Button(action: onChangeCover) { Label("表紙を変更", systemImage: "photo.on.rectangle") }
                Button(action: onRename) { Label("名前を変更", systemImage: "pencil") }
                Button(action: onDuplicate) { Label("ノートを複製", systemImage: "plus.square.on.square") }
                Button(action: onMoveFolder) { Label("フォルダに移動", systemImage: "folder") }
                Button(action: onTogglePin) { Label(notebook.isPinned ? "お気に入り解除" : "お気に入り", systemImage: "star") }
                Divider()
                Button(role: .destructive, action: onDelete) { Label("削除", systemImage: "trash") }
            } label: {
                HStack(spacing: 3) {
                    Text(notebook.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Image(systemName: "chevron.down").font(.caption2)
                }
                .foregroundStyle(.primary)
            }
        }
    }

    @ViewBuilder
    private var notebookCoverOrPreview: some View {
        if let fileName = notebook.coverImageFileName, !fileName.isEmpty,
           let customImg = repository.loadImage(notebookId: notebook.id, fileName: fileName) {
            GeometryReader { geo in
                Image(uiImage: customImg)
                    .resizable()
                    .scaledToFill()
                    .frame(width: geo.size.width, height: geo.size.height)
                    .clipped()
            }
        } else if let raw = notebook.coverTemplate, let cover = CoverTemplate(rawValue: raw) {
            ZStack(alignment: .leading) {
                LinearGradient(colors: [cover.primaryColor, cover.primaryColor.opacity(0.82)], startPoint: .topLeading, endPoint: .bottomTrailing)
                Rectangle().fill(cover.accentColor.opacity(0.45)).frame(width: 12)
                VStack(alignment: .leading, spacing: 6) {
                    Spacer()
                    Text(notebook.title)
                        .font(.caption.bold())
                        .foregroundStyle(.white)
                        .lineLimit(2)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 5)
                        .background(Color.black.opacity(0.22))
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                    Spacer()
                }
                .padding(.leading, 18)
                .padding(.trailing, 8)
            }
        } else if let thumb = repository.renderPageImage(notebook, pageIndex: 0, scale: 0.45) {
            Image(uiImage: thumb)
                .resizable()
                .scaledToFit()
        } else {
            notebook.defaultBackgroundColor.argb.swiftUIColor
        }
    }
}

private struct CoverPickerSheet: View {
    let notebook: Notebook
    @ObservedObject var store: AppStore
    @Environment(\.dismiss) private var dismiss
    @State private var showPhotoPicker = false

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Button {
                        showPhotoPicker = true
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: "photo.on.rectangle.angled")
                                .font(.title3)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("自分の画像を表紙にする")
                                    .font(.subheadline.bold())
                                Text("写真ライブラリからオリジナルの表紙を設定")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        .padding(14)
                        .background(Color.accentColor.opacity(0.10))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                    }

                    Button {
                        store.setNotebookCover(notebookId: notebook.id, template: nil, customImage: nil)
                        dismiss()
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: "doc.plaintext")
                            Text("表紙なし（1ページ目を表示）")
                                .font(.subheadline.weight(.semibold))
                            Spacer()
                            if notebook.coverImageFileName == nil && notebook.coverTemplate == nil {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(Color.accentColor)
                            }
                        }
                        .padding(14)
                        .background(Color(.secondarySystemBackground))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                    }

                    Text("テンプレート表紙")
                        .font(.caption.bold())
                        .foregroundStyle(.secondary)

                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 12)], spacing: 14) {
                        ForEach(CoverTemplate.allCases) { cover in
                            let isSel = notebook.coverImageFileName == nil && notebook.coverTemplate == cover.rawValue
                            VStack(spacing: 5) {
                                ZStack(alignment: .leading) {
                                    LinearGradient(colors: [cover.primaryColor, cover.primaryColor.opacity(0.84)], startPoint: .topLeading, endPoint: .bottomTrailing)
                                    Rectangle().fill(cover.accentColor.opacity(0.45)).frame(width: 9)
                                }
                                .frame(height: 104)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8)
                                        .stroke(isSel ? Color.accentColor : Color.clear, lineWidth: 3)
                                )
                                Text(cover.labelJa)
                                    .font(.caption2.weight(isSel ? .bold : .regular))
                                    .foregroundStyle(isSel ? Color.accentColor : .primary)
                                    .lineLimit(1)
                            }
                            .onTapGesture {
                                store.setNotebookCover(notebookId: notebook.id, template: cover, customImage: nil)
                                dismiss()
                            }
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle("表紙を変更")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("閉じる") { dismiss() }
                }
            }
            .sheet(isPresented: $showPhotoPicker) {
                PhotoLibraryPicker { img in
                    store.setNotebookCover(notebookId: notebook.id, template: nil, customImage: img)
                    dismiss()
                }
            }
        }
    }
}

private struct HomeCardDropDelegate: DropDelegate {
    let targetKey: String
    @Binding var draggedPayload: String?
    @Binding var highlightedDropKey: String?
    let onCommitDrop: (String) -> Void

    func dropEntered(info: DropInfo) {
        if let p = draggedPayload, p != targetKey {
            highlightedDropKey = targetKey
        }
    }

    func dropExited(info: DropInfo) {
        if highlightedDropKey == targetKey {
            highlightedDropKey = nil
        }
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        DropProposal(operation: .move)
    }

    func performDrop(info: DropInfo) -> Bool {
        defer {
            highlightedDropKey = nil
            draggedPayload = nil
        }
        if let p = draggedPayload, p != targetKey {
            onCommitDrop(p)
            return true
        }
        if let provider = info.itemProviders(for: [.plainText]).first {
            provider.loadObject(ofClass: NSString.self) { item, _ in
                if let str = item as? String, str != targetKey {
                    DispatchQueue.main.async {
                        onCommitDrop(str)
                    }
                }
            }
            return true
        }
        return false
    }
}

