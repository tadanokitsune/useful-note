import SwiftUI
import UniformTypeIdentifiers

struct SettingsSheet: View {
    @ObservedObject var store: AppStore
    var onPickCloudFolder: (() -> Void)? = nil
    var onPickCloudSyncFile: (() -> Void)? = nil
    var onCreateCloudSyncFile: (() -> Void)? = nil
    var onExportBackup: (() -> Void)? = nil
    var onRestoreBackup: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    @State private var showInternalFolderPicker = false
    @State private var showInternalSyncFilePicker = false
    @State private var showInternalSyncFileCreator = false
    @State private var showInternalBackupExporter = false
    @State private var showInternalBackupImporter = false
    @State private var exportDoc = SettingsJsonDocument(data: Data("{}".utf8))

    var body: some View {
        NavigationView {
            Form {
                // 1. Apple Pencil & Input Settings
                Section("入力・Apple Pencil設定") {
                    Picker("入力モード", selection: Binding(
                        get: { store.preferences.inputMode },
                        set: { v in store.updatePreferences { $0.inputMode = v } }
                    )) {
                        ForEach(InputMode.allCases) { m in Text(m.labelJa).tag(m) }
                    }
                    Picker("指1本の役割", selection: Binding(
                        get: { store.preferences.fingerRole },
                        set: { v in store.updatePreferences { $0.fingerRole = v } }
                    )) {
                        ForEach(FingerRole.allCases) { r in Text(r.labelJa).tag(r) }
                    }
                    Picker("Apple Pencil ダブルタップ", selection: Binding(
                        get: { store.preferences.stylusDoubleTapAction },
                        set: { v in store.updatePreferences { $0.stylusDoubleTapAction = v } }
                    )) {
                        ForEach(StylusButtonAction.allCases) { a in Text(a.labelJa).tag(a) }
                    }
                    let globalStabPct = store.preferences.stabilization.percent
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("手ブレ補正の強さ").font(.subheadline)
                            Spacer()
                            Text(globalStabPct == 0 ? "0% (OFF)" : (globalStabPct == 100 ? "100% (MAX)" : "\(globalStabPct)%"))
                                .font(.caption.bold().monospacedDigit())
                                .foregroundStyle(Color.accentColor)
                        }
                        Slider(
                            value: Binding(
                                get: { Double(globalStabPct) },
                                set: { v in
                                    let cfg = StabilizationConfig.fromPercent(Int(round(v)))
                                    store.updatePreferences {
                                        $0.stabilization = cfg
                                        $0.penStabilizations[store.penSettings.penType.rawValue] = cfg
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
                    Toggle("長押しで図形・グラフ補正", isOn: Binding(
                        get: { store.preferences.holdToSnapEnabled },
                        set: { v in store.updatePreferences { $0.holdToSnapEnabled = v } }
                    ))
                    if store.preferences.holdToSnapEnabled {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("長押し図形化の待機時間: \(store.preferences.holdToSnapDelayMs) ms")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Slider(
                                value: Binding(
                                    get: { Double(store.preferences.holdToSnapDelayMs) },
                                    set: { v in store.updatePreferences { $0.holdToSnapDelayMs = Int64(v) } }
                                ),
                                in: 250...900,
                                step: 50
                            )
                        }
                    }
                    Toggle("スクラッチ消し（塗りつぶして消去）", isOn: Binding(
                        get: { store.preferences.scratchToEraseEnabled },
                        set: { v in store.updatePreferences { $0.scratchToEraseEnabled = v } }
                    ))
                    Toggle("閉じた図形を自動で半透明塗りつぶし", isOn: Binding(
                        get: { store.preferences.autoFillClosedShapes },
                        set: { v in store.updatePreferences { $0.autoFillClosedShapes = v } }
                    ))
                    Toggle("投げ縄は全体を囲んだもののみ選択", isOn: Binding(
                        get: { store.preferences.lassoRequireFullEnclosure },
                        set: { v in store.updatePreferences { $0.lassoRequireFullEnclosure = v } }
                    ))
                }

                // 2. Display & Toolbar
                Section("表示・言語・ガイド") {
                    Picker("ホーム画面の表示サイズ", selection: Binding(
                        get: { store.preferences.homeItemSize },
                        set: { v in store.updatePreferences { $0.homeItemSize = v } }
                    )) {
                        ForEach(HomeItemSize.allCases) { sz in
                            Text(sz.labelJa).tag(sz)
                        }
                    }
                    .pickerStyle(.segmented)
                    Picker(store.tr("language"), selection: Binding(
                        get: { store.preferences.appLanguage },
                        set: { v in store.updatePreferences { $0.appLanguage = v } }
                    )) {
                        ForEach(AppLanguage.allCases) { l in Text(l.nativeLabel).tag(l) }
                    }
                    Picker("書き込みガイド", selection: Binding(
                        get: { store.preferences.writingGuideStyle },
                        set: { v in store.updatePreferences { $0.writingGuideStyle = v } }
                    )) {
                        ForEach(WritingGuideStyle.allCases) { g in Text(g.labelJa).tag(g) }
                    }
                    Picker("ページ表示方向", selection: Binding(
                        get: { store.preferences.pageScrollDirection },
                        set: { v in store.updatePreferences { $0.pageScrollDirection = v } }
                    )) {
                        ForEach(PageScrollDirection.allCases) { d in Text(d.labelJa).tag(d) }
                    }
                    Toggle(store.tr("dark_mode"), isOn: Binding(
                        get: { store.preferences.darkMode },
                        set: { v in store.updatePreferences { $0.darkMode = v } }
                    ))
                    Toggle("下部ツールバーモード（親指操作）", isOn: Binding(
                        get: { store.preferences.bottomToolbarMode },
                        set: { v in store.updatePreferences { $0.bottomToolbarMode = v } }
                    ))
                }

                // 2a. Gesture Settings
                Section("ジェスチャー設定") {
                    Picker("2本指タップ", selection: Binding(
                        get: { store.preferences.twoFingerTapAction },
                        set: { v in store.updatePreferences { $0.twoFingerTapAction = v } }
                    )) {
                        ForEach(GestureAction.allCases) { a in Text(a.labelJa).tag(a) }
                    }
                    Picker("3本指タップ", selection: Binding(
                        get: { store.preferences.threeFingerTapAction },
                        set: { v in store.updatePreferences { $0.threeFingerTapAction = v } }
                    )) {
                        ForEach(GestureAction.allCases) { a in Text(a.labelJa).tag(a) }
                    }
                    Picker("3本指左スワイプ", selection: Binding(
                        get: { store.preferences.threeFingerSwipeLeftAction },
                        set: { v in store.updatePreferences { $0.threeFingerSwipeLeftAction = v } }
                    )) {
                        ForEach(GestureAction.allCases) { a in Text(a.labelJa).tag(a) }
                    }
                    Picker("3本指右スワイプ", selection: Binding(
                        get: { store.preferences.threeFingerSwipeRightAction },
                        set: { v in store.updatePreferences { $0.threeFingerSwipeRightAction = v } }
                    )) {
                        ForEach(GestureAction.allCases) { a in Text(a.labelJa).tag(a) }
                    }
                }

                // 2b. Tool Order & Visibility Customization
                Section("ツールバーの表示・順番") {
                    let order = store.preferences.normalizedToolOrder()
                    ForEach(Array(order.enumerated()), id: \.element.id) { idx, tool in
                        let isHidden = store.preferences.hiddenTools.contains(tool.rawValue) && tool != .PEN
                        HStack {
                            Button {
                                store.toggleToolVisibility(tool)
                            } label: {
                                Image(systemName: isHidden ? "eye.slash" : "eye")
                                    .foregroundStyle(isHidden ? Color.secondary : Color.accentColor)
                                    .frame(width: 22)
                            }
                            .buttonStyle(.borderless)
                            .disabled(tool == .PEN)
                            if tool == .TEXT {
                                HStack(alignment: .lastTextBaseline, spacing: -1) {
                                    Text("T").font(.system(size: 14, weight: .bold))
                                    Text("T").font(.system(size: 9, weight: .bold))
                                }
                                .frame(width: 22)
                                .foregroundStyle(isHidden ? Color.secondary : Color.accentColor)
                            } else {
                                Image(systemName: tool.sfSymbol)
                                    .frame(width: 22)
                                    .foregroundStyle(isHidden ? Color.secondary : Color.accentColor)
                            }
                            Text(store.tr("tool_\(tool.rawValue)"))
                                .foregroundStyle(isHidden ? .secondary : .primary)
                            Spacer()
                            Button {
                                store.moveToolOrder(from: idx, to: idx - 1)
                            } label: {
                                Image(systemName: "arrow.up.circle")
                            }
                            .buttonStyle(.borderless)
                            .disabled(idx == 0)
                            Button {
                                store.moveToolOrder(from: idx, to: idx + 1)
                            } label: {
                                Image(systemName: "arrow.down.circle")
                            }
                            .buttonStyle(.borderless)
                            .disabled(idx == order.count - 1)
                        }
                    }
                    Button("ツールバー設定を初期化") {
                        store.resetToolOrder()
                    }
                }

                // 3. Cloud Sync
                Section("クラウド同期（Google Drive / OneDrive / iCloud Drive）") {
                    if let name = store.preferences.cloudSyncFolderName {
                        HStack {
                            Text(store.cloudSync.savedTargetKind == .singleFile ? "同期ファイル" : "連携フォルダ")
                            Spacer()
                            Text(name).foregroundStyle(.secondary)
                        }
                        if let sum = store.preferences.lastCloudSyncSummary {
                            Text("前回同期: \(sum)").font(.caption).foregroundStyle(.secondary)
                        }
                        Toggle("自動同期（起動時・保存時）", isOn: Binding(
                            get: { store.preferences.autoSyncEnabled },
                            set: { v in store.updatePreferences { $0.autoSyncEnabled = v } }
                        ))
                        Button("今すぐ同期") {
                            Task { await store.syncCloudNow(silent: false) }
                        }
                    }
                    Button("Google Drive / OneDriveに新規同期ファイルを作成") {
                        if let cb = onCreateCloudSyncFile { cb() }
                        else {
                            exportDoc = SettingsJsonDocument(data: store.buildInitialSyncFileData())
                            DispatchQueue.main.async { showInternalSyncFileCreator = true }
                        }
                    }
                    Button("Google Drive / OneDriveの同期ファイルを選択") {
                        if let cb = onPickCloudSyncFile { cb() }
                        else { showInternalSyncFilePicker = true }
                    }
                    Button(store.cloudSync.hasSavedTarget ? "同期フォルダを変更（iCloud Drive等）" : "同期フォルダを選択（iCloud Drive等）") {
                        if let cb = onPickCloudFolder { cb() }
                        else { showInternalFolderPicker = true }
                    }
                    Text("※iPadOS の仕様上、Google Drive / OneDrive はフォルダ選択ができないため、Google Drive / OneDrive 同期時は上の「同期ファイル（UfulNoteSync.json）」をご利用ください。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                // 3b. Manual Backup (Export / Restore)
                Section("手動バックアップ（全ノート・PDF・画像）") {
                    Button {
                        if let cb = onExportBackup { cb() }
                        else {
                            exportDoc = SettingsJsonDocument(data: store.buildInitialSyncFileData())
                            DispatchQueue.main.async { showInternalBackupExporter = true }
                        }
                    } label: {
                        Label("バックアップファイルを保存 (.json)", systemImage: "square.and.arrow.up")
                    }
                    Button {
                        if let cb = onRestoreBackup { cb() }
                        else { showInternalBackupImporter = true }
                    } label: {
                        Label("バックアップファイルから復元 (.json)", systemImage: "arrow.counterclockwise")
                    }
                }

                // 4. In-App Update (Sideload builds only; automatically hidden in AppStore builds)
                if store.updateManager.isSelfUpdateEnabled {
                    Section("アプリ内アップデート（GitHub Releases）") {
                        HStack {
                            Text("現在のバージョン")
                            Spacer()
                            Text("v\(store.updateManager.currentVersionName) (#\(store.updateManager.currentVersionCode))")
                                .foregroundStyle(.secondary)
                        }
                        if let info = store.updateInfo, info.hasUpdate, let ipaUrl = info.ipaDownloadUrl {
                            Button {
                                store.updateManager.openUpdateInstall(ipaUrl: ipaUrl)
                            } label: {
                                Label("最新版 v\(info.latestVersionName) をダウンロード / 更新", systemImage: "arrow.down.circle.fill")
                            }
                            Text("SideStore / AltStore が入っている場合はワンタップで更新が開きます。Sideloadly をご利用の場合は最新 IPA が保存されます。")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Button {
                            store.checkForUpdates(silent: false)
                        } label: {
                            HStack {
                                Text("最新バージョンを確認")
                                if store.isCheckingUpdate { Spacer(); ProgressView() }
                            }
                        }
                    }
                }

                // 5. Privacy Policy, OSS Licenses & Trademark Notices
                Section("プライバシー・OSSライセンス・権利表記") {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("プライバシーポリシー").font(.subheadline.bold())
                        Text("本アプリは端末内ストレージおよびユーザー自身が選択したクラウドフォルダのみを使用し、ノート・PDF・手書きデータを開発者サーバーへ一切収集・送信しません。文字認識（Apple Vision）もすべて端末上で完結します。")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text("使用フレームワーク・商標").font(.subheadline.bold())
                        Text("• Apple SwiftUI / UIKit / CoreGraphics / PDFKit / Vision\n• Google Drive、OneDrive、iCloud、Dropbox、iPad、Apple Pencil 等の製品・サービス名は各社の商標または登録商標です。")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(store.tr("settings"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(store.tr("close")) { dismiss() }
                }
            }
        }
        .background(internalFilePresenters)
    }

    @ViewBuilder
    private var internalFilePresenters: some View {
        ZStack {
            Color.clear
                .fileImporter(isPresented: $showInternalFolderPicker, allowedContentTypes: [.folder]) { res in
                    if case .success(let url) = res { store.setCloudSyncFolder(url) }
                }
            Color.clear
                .fileImporter(isPresented: $showInternalSyncFilePicker, allowedContentTypes: [.json]) { res in
                    if case .success(let url) = res { store.setCloudSyncFile(url) }
                }
            Color.clear
                .fileExporter(isPresented: $showInternalSyncFileCreator, document: exportDoc, contentType: .json, defaultFilename: "UfulNoteSync.json") { res in
                    if case .success(let url) = res { store.setCloudSyncFile(url) }
                }
            Color.clear
                .fileExporter(isPresented: $showInternalBackupExporter, document: exportDoc, contentType: .json, defaultFilename: "UfulNote_Backup.json") { res in
                    if case .success = res { store.showBanner("バックアップファイルを保存しました") }
                }
            Color.clear
                .fileImporter(isPresented: $showInternalBackupImporter, allowedContentTypes: [.json]) { res in
                    if case .success(let url) = res { store.restoreManualBackup(from: url) }
                }
        }
    }
}

private struct SettingsJsonDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    var data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}
