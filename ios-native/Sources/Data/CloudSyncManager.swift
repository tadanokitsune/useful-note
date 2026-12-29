import Foundation

struct CloudSyncOutcome {
    let success: Bool
    let uploaded: Int
    let downloaded: Int
    let merged: Int
    let deleted: Int
    let mergedFolders: [String]
    let mergedDeletedNotebooks: [String: Int64]
    let updatedSyncedAtMap: [String: Int64]
    let folderName: String
    let message: String
}

/// Single-file portable sync container for iOS File Providers (such as Google Drive)
/// that do not allow selecting folders via UIDocumentPickerViewController.
struct PortableSyncArchive: Codable {
    var formatVersion: Int = 2
    var updatedAtEpochMs: Int64 = 0
    var folders: [String] = []
    var deletedNotebooks: [String: Int64] = [:]
    var notebooks: [Notebook] = []
    /// Keyed by "<notebookId>/<relativePath>" (e.g. "<id>/source.pdf" or "<id>/assets/img_xxx.png") -> Base64 data
    var blobs: [String: String] = [:]

    init(
        formatVersion: Int = 2,
        updatedAtEpochMs: Int64 = 0,
        folders: [String] = [],
        deletedNotebooks: [String: Int64] = [:],
        notebooks: [Notebook] = [],
        blobs: [String: String] = [:]
    ) {
        self.formatVersion = formatVersion; self.updatedAtEpochMs = updatedAtEpochMs
        self.folders = folders; self.deletedNotebooks = deletedNotebooks
        self.notebooks = notebooks; self.blobs = blobs
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        formatVersion = try c.decodeIfPresent(Int.self, forKey: .formatVersion) ?? 2
        updatedAtEpochMs = try c.decodeIfPresent(Int64.self, forKey: .updatedAtEpochMs) ?? 0
        folders = try c.decodeIfPresent([String].self, forKey: .folders) ?? []
        deletedNotebooks = try c.decodeIfPresent([String: Int64].self, forKey: .deletedNotebooks) ?? [:]
        notebooks = try c.decodeIfPresent([Notebook].self, forKey: .notebooks) ?? []
        blobs = try c.decodeIfPresent([String: String].self, forKey: .blobs) ?? [:]
    }
}

enum CloudSyncTargetKind: String {
    case folder
    case singleFile
}

/// Bidirectional cloud sync supporting:
/// 1) Folder Sync (iCloud Drive, On My iPad, folder-enabled providers) — 100% compatible with Android & Web `UsefulNoteSync` / `UfulNoteSync`.
/// 2) Single-File Sync (`UfulNoteSync.json`) via NSFileCoordinator — works seamlessly with Google Drive iOS app where folder picking is restricted by Google's File Provider.
final class CloudSyncManager {
    static let shared = CloudSyncManager()
    private let bookmarkKey = "ufulnote_cloud_sync_bookmark"
    private let kindKey = "ufulnote_cloud_sync_kind"
    private let fm = FileManager.default
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    var hasSavedTarget: Bool {
        UserDefaults.standard.data(forKey: bookmarkKey) != nil
    }

    var savedTargetKind: CloudSyncTargetKind {
        let raw = UserDefaults.standard.string(forKey: kindKey) ?? CloudSyncTargetKind.folder.rawValue
        return CloudSyncTargetKind(rawValue: raw) ?? .folder
    }

    func saveFolderBookmark(_ url: URL) -> Bool {
        saveBookmark(url, kind: .folder)
    }

    func saveSingleFileBookmark(_ url: URL) -> Bool {
        saveBookmark(url, kind: .singleFile)
    }

    private func saveBookmark(_ url: URL, kind: CloudSyncTargetKind) -> Bool {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil) else {
            return false
        }
        UserDefaults.standard.set(data, forKey: bookmarkKey)
        UserDefaults.standard.set(kind.rawValue, forKey: kindKey)
        return true
    }

    func clearBookmark() {
        UserDefaults.standard.removeObject(forKey: bookmarkKey)
        UserDefaults.standard.removeObject(forKey: kindKey)
    }

    func resolveSavedTarget() -> URL? {
        guard let data = UserDefaults.standard.data(forKey: bookmarkKey) else { return nil }
        var isStale = false
        guard let url = try? URL(resolvingBookmarkData: data, options: [], relativeTo: nil, bookmarkDataIsStale: &isStale) else {
            return nil
        }
        if isStale { _ = saveBookmark(url, kind: savedTargetKind) }
        return url
    }

    /// Generates an initial `UfulNoteSync.json` archive data so the user can save it straight into Google Drive.
    func buildExportArchiveData(
        repository: NotebookRepository,
        localFolders: [String],
        localDeletedNotebooks: [String: Int64]
    ) -> Data {
        let nbs = repository.listNotebooks()
        var blobs: [String: String] = [:]
        for nb in nbs {
            collectLocalBlobs(repository: repository, notebookId: nb.id, into: &blobs)
        }
        let archive = PortableSyncArchive(
            formatVersion: 2,
            updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
            folders: localFolders,
            deletedNotebooks: localDeletedNotebooks,
            notebooks: nbs,
            blobs: blobs
        )
        return (try? encoder.encode(archive)) ?? Data("{}".utf8)
    }

    func syncNow(
        repository: NotebookRepository,
        localFolders: [String],
        lastSyncedAtMap: [String: Int64],
        localDeletedNotebooks: [String: Int64]
    ) async -> CloudSyncOutcome {
        if savedTargetKind == .singleFile {
            return await syncWithSingleFile(
                repository: repository,
                localFolders: localFolders,
                lastSyncedAtMap: lastSyncedAtMap,
                localDeletedNotebooks: localDeletedNotebooks
            )
        }
        return await syncWithFolder(
            repository: repository,
            localFolders: localFolders,
            lastSyncedAtMap: lastSyncedAtMap,
            localDeletedNotebooks: localDeletedNotebooks
        )
    }

    // MARK: - 1. Single-File Sync (Google Drive / OneDrive compatible on iOS)

    private func syncWithSingleFile(
        repository: NotebookRepository,
        localFolders: [String],
        lastSyncedAtMap: [String: Int64],
        localDeletedNotebooks: [String: Int64]
    ) async -> CloudSyncOutcome {
        guard let fileUrl = resolveSavedTarget() else {
            return CloudSyncOutcome(
                success: false, uploaded: 0, downloaded: 0, merged: 0, deleted: 0,
                mergedFolders: localFolders, mergedDeletedNotebooks: localDeletedNotebooks,
                updatedSyncedAtMap: lastSyncedAtMap, folderName: "",
                message: "先に同期ファイルを選択してください"
            )
        }

        let accessed = fileUrl.startAccessingSecurityScopedResource()
        defer { if accessed { fileUrl.stopAccessingSecurityScopedResource() } }

        do {
            // Coordinated read (triggers Google Drive download if cloud-only!)
            var readData: Data?
            var coordError: NSError?
            NSFileCoordinator().coordinate(readingItemAt: fileUrl, options: [], error: &coordError) { url in
                readData = try? Data(contentsOf: url)
            }
            if let err = coordError { throw err }

            let remoteArchive = readData.flatMap { try? decoder.decode(PortableSyncArchive.self, from: $0) } ?? PortableSyncArchive()

            let mergedFolders = Array(Set((localFolders + remoteArchive.folders).map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty })).sorted()
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let cutoff = nowMs - 180 * 24 * 60 * 60 * 1000
            var mergedDeleted: [String: Int64] = [:]
            for (k, ts) in localDeletedNotebooks where ts > cutoff { mergedDeleted[k] = max(mergedDeleted[k] ?? 0, ts) }
            for (k, ts) in remoteArchive.deletedNotebooks where ts > cutoff { mergedDeleted[k] = max(mergedDeleted[k] ?? 0, ts) }

            let localMap = Dictionary(uniqueKeysWithValues: repository.listNotebooks().map { ($0.id, $0) })
            let remoteMap = Dictionary(uniqueKeysWithValues: remoteArchive.notebooks.map { ($0.id, $0) })
            let allIds = Set(localMap.keys).union(remoteMap.keys).union(mergedDeleted.keys).sorted()

            var updatedSynced = lastSyncedAtMap
            var finalNotebooks: [Notebook] = []
            var finalBlobs = remoteArchive.blobs
            var uploaded = 0, downloaded = 0, merged = 0, deleted = 0

            for nbId in allIds {
                let localNb = localMap[nbId]
                let remoteNb = remoteMap[nbId]

                if let delAt = mergedDeleted[nbId], delAt > 0 {
                    let localNewer = (localNb?.updatedAt ?? 0) > delAt + 1000
                    let remoteNewer = (remoteNb?.updatedAt ?? 0) > delAt + 1000
                    if !localNewer && !remoteNewer {
                        var didDel = false
                        if localNb != nil { repository.deleteNotebook(nbId); didDel = true }
                        if remoteNb != nil { didDel = true }
                        for key in finalBlobs.keys where key.hasPrefix("\(nbId)/") {
                            finalBlobs.removeValue(forKey: key)
                        }
                        updatedSynced.removeValue(forKey: nbId)
                        if didDel { deleted += 1 }
                        continue
                    } else {
                        mergedDeleted.removeValue(forKey: nbId)
                    }
                }

                let lastSync = lastSyncedAtMap[nbId] ?? 0
                let localChanged = localNb != nil && localNb!.updatedAt > lastSync + 1000
                let remoteChanged = remoteNb != nil && remoteNb!.updatedAt > lastSync + 1000
                let bothMod = localNb != nil && remoteNb != nil && localChanged && remoteChanged &&
                    (lastSync > 0 || abs(localNb!.updatedAt - remoteNb!.updatedAt) > 1000)

                if bothMod, let l = localNb, let r = remoteNb {
                    restoreBlobsLocally(repository: repository, notebookId: nbId, blobs: remoteArchive.blobs)
                    let combined = mergeNotebooks(l, r)
                    repository.saveNotebook(combined)
                    collectLocalBlobs(repository: repository, notebookId: nbId, into: &finalBlobs)
                    finalNotebooks.append(combined)
                    merged += 1
                    updatedSynced[nbId] = combined.updatedAt
                } else if let l = localNb, (remoteNb == nil || l.updatedAt > remoteNb!.updatedAt + 1000) {
                    collectLocalBlobs(repository: repository, notebookId: nbId, into: &finalBlobs)
                    finalNotebooks.append(l)
                    uploaded += 1
                    updatedSynced[nbId] = l.updatedAt
                } else if let r = remoteNb, (localNb == nil || r.updatedAt > localNb!.updatedAt + 1000) {
                    restoreBlobsLocally(repository: repository, notebookId: nbId, blobs: remoteArchive.blobs)
                    repository.saveNotebook(r)
                    finalNotebooks.append(r)
                    downloaded += 1
                    updatedSynced[nbId] = r.updatedAt
                } else if let kept = localNb ?? remoteNb {
                    finalNotebooks.append(kept)
                    updatedSynced[nbId] = kept.updatedAt
                }
            }

            let outArchive = PortableSyncArchive(
                formatVersion: 2,
                updatedAtEpochMs: nowMs,
                folders: mergedFolders,
                deletedNotebooks: mergedDeleted,
                notebooks: finalNotebooks,
                blobs: finalBlobs
            )
            let outData = try encoder.encode(outArchive)

            // Coordinated write back to Google Drive / iOS File Provider
            var writeErr: Error?
            var writeCoordErr: NSError?
            NSFileCoordinator().coordinate(writingItemAt: fileUrl, options: .forReplacing, error: &writeCoordErr) { url in
                do {
                    try outData.write(to: url, options: .atomic)
                } catch {
                    writeErr = error
                }
            }
            if let err = writeCoordErr ?? writeErr { throw err }

            var parts: [String] = []
            if uploaded > 0 { parts.append("↑\(uploaded)件アップロード") }
            if downloaded > 0 { parts.append("↓\(downloaded)件ダウンロード") }
            if merged > 0 { parts.append("⇄\(merged)件自動マージ") }
            if deleted > 0 { parts.append("🗑\(deleted)件削除") }
            let summary = parts.isEmpty ? "最新の状態です" : parts.joined(separator: " / ")

            return CloudSyncOutcome(
                success: true, uploaded: uploaded, downloaded: downloaded, merged: merged, deleted: deleted,
                mergedFolders: mergedFolders, mergedDeletedNotebooks: mergedDeleted,
                updatedSyncedAtMap: updatedSynced, folderName: fileUrl.lastPathComponent,
                message: "同期完了: \(summary)"
            )
        } catch {
            return CloudSyncOutcome(
                success: false, uploaded: 0, downloaded: 0, merged: 0, deleted: 0,
                mergedFolders: localFolders, mergedDeletedNotebooks: localDeletedNotebooks,
                updatedSyncedAtMap: lastSyncedAtMap, folderName: fileUrl.lastPathComponent,
                message: "同期エラー: \(error.localizedDescription)"
            )
        }
    }

    private func collectLocalBlobs(repository: NotebookRepository, notebookId: String, into blobs: inout [String: String]) {
        let nbDir = repository.notebookDir(notebookId)
        if let items = try? fm.contentsOfDirectory(at: nbDir, includingPropertiesForKeys: nil) {
            for item in items where item.pathExtension.lowercased() == "pdf" {
                let key = "\(notebookId)/\(item.lastPathComponent)"
                if blobs[key] == nil, let d = try? Data(contentsOf: item) {
                    blobs[key] = d.base64EncodedString()
                }
            }
        }
        let assetsDir = repository.assetsDir(notebookId)
        if let assets = try? fm.contentsOfDirectory(at: assetsDir, includingPropertiesForKeys: nil) {
            for item in assets {
                let key = "\(notebookId)/assets/\(item.lastPathComponent)"
                if blobs[key] == nil, let d = try? Data(contentsOf: item) {
                    blobs[key] = d.base64EncodedString()
                }
            }
        }
    }

    private func restoreBlobsLocally(repository: NotebookRepository, notebookId: String, blobs: [String: String]) {
        let prefix = "\(notebookId)/"
        for (key, b64) in blobs where key.hasPrefix(prefix) {
            let rel = String(key.dropFirst(prefix.count))
            let dest = repository.notebookDir(notebookId).appendingPathComponent(rel)
            if !fm.fileExists(atPath: dest.path), let data = Data(base64Encoded: b64) {
                try? fm.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? data.write(to: dest, options: .atomic)
            }
        }
    }

    // MARK: - 2. Folder Sync (iCloud Drive / Android UsefulNoteSync compatible)

    private func syncWithFolder(
        repository: NotebookRepository,
        localFolders: [String],
        lastSyncedAtMap: [String: Int64],
        localDeletedNotebooks: [String: Int64]
    ) async -> CloudSyncOutcome {
        guard let rootUrl = resolveSavedTarget() else {
            return CloudSyncOutcome(
                success: false, uploaded: 0, downloaded: 0, merged: 0, deleted: 0,
                mergedFolders: localFolders, mergedDeletedNotebooks: localDeletedNotebooks,
                updatedSyncedAtMap: lastSyncedAtMap, folderName: "",
                message: "先に同期フォルダを選択してください"
            )
        }

        let accessed = rootUrl.startAccessingSecurityScopedResource()
        defer { if accessed { rootUrl.stopAccessingSecurityScopedResource() } }

        do {
            let syncDir: URL
            let legacyDir = rootUrl.appendingPathComponent("UsefulNoteSync", isDirectory: true)
            let newDir = rootUrl.appendingPathComponent("UfulNoteSync", isDirectory: true)
            if rootUrl.lastPathComponent == "UsefulNoteSync" || rootUrl.lastPathComponent == "UfulNoteSync" ||
                fm.fileExists(atPath: rootUrl.appendingPathComponent("notebooks").path) {
                syncDir = rootUrl
            } else if fm.fileExists(atPath: legacyDir.path) {
                syncDir = legacyDir
            } else {
                syncDir = newDir
            }
            let notebooksDir = syncDir.appendingPathComponent("notebooks", isDirectory: true)
            try fm.createDirectory(at: notebooksDir, withIntermediateDirectories: true)

            let manifestUrl = syncDir.appendingPathComponent("manifest.json")
            let remoteManifest: CloudSyncManifest? = (try? Data(contentsOf: manifestUrl)).flatMap {
                try? decoder.decode(CloudSyncManifest.self, from: $0)
            }
            let mergedFolders = Array(Set((localFolders + (remoteManifest?.folders ?? [])).map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty })).sorted()

            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let cutoff = nowMs - 180 * 24 * 60 * 60 * 1000
            var mergedDeleted: [String: Int64] = [:]
            for (k, ts) in localDeletedNotebooks where ts > cutoff { mergedDeleted[k] = max(mergedDeleted[k] ?? 0, ts) }
            for (k, ts) in (remoteManifest?.deletedNotebooks ?? [:]) where ts > cutoff { mergedDeleted[k] = max(mergedDeleted[k] ?? 0, ts) }

            let localMap = Dictionary(uniqueKeysWithValues: repository.listNotebooks().map { ($0.id, $0) })
            let remoteDirUrls = (try? fm.contentsOfDirectory(at: notebooksDir, includingPropertiesForKeys: [.isDirectoryKey])) ?? []
            var remoteMap: [String: URL] = [:]
            for u in remoteDirUrls {
                var isDir: ObjCBool = false
                if fm.fileExists(atPath: u.path, isDirectory: &isDir), isDir.boolValue {
                    remoteMap[u.lastPathComponent] = u
                }
            }

            let allIds = Set(localMap.keys).union(remoteMap.keys).union(mergedDeleted.keys).sorted()
            var updatedSynced = lastSyncedAtMap
            var uploaded = 0, downloaded = 0, merged = 0, deleted = 0

            for nbId in allIds {
                let localNb = localMap[nbId]
                let remoteDir = remoteMap[nbId]
                let remoteNb: Notebook? = remoteDir.flatMap { dir in
                    let f = dir.appendingPathComponent("notebook.json")
                    guard let d = try? Data(contentsOf: f) else { return nil }
                    return try? decoder.decode(Notebook.self, from: d)
                }

                if let delAt = mergedDeleted[nbId], delAt > 0 {
                    let localNewer = (localNb?.updatedAt ?? 0) > delAt + 1000
                    let remoteNewer = (remoteNb?.updatedAt ?? 0) > delAt + 1000
                    if !localNewer && !remoteNewer {
                        var didDel = false
                        if localNb != nil { repository.deleteNotebook(nbId); didDel = true }
                        if let rdir = remoteDir { try? fm.removeItem(at: rdir); didDel = true }
                        updatedSynced.removeValue(forKey: nbId)
                        if didDel { deleted += 1 }
                        continue
                    } else {
                        mergedDeleted.removeValue(forKey: nbId)
                    }
                }

                let lastSync = lastSyncedAtMap[nbId] ?? 0
                let localChanged = localNb != nil && localNb!.updatedAt > lastSync + 1000
                let remoteChanged = remoteNb != nil && remoteNb!.updatedAt > lastSync + 1000
                let bothMod = localNb != nil && remoteNb != nil && localChanged && remoteChanged &&
                    (lastSync > 0 || abs(localNb!.updatedAt - remoteNb!.updatedAt) > 1000)

                if bothMod, let l = localNb, let r = remoteNb, let rdir = remoteDir {
                    copyRemoteAssets(from: rdir, to: repository.notebookDir(nbId))
                    let combined = mergeNotebooks(l, r)
                    repository.saveNotebook(combined)
                    uploadNotebookDir(from: repository.notebookDir(nbId), to: rdir)
                    merged += 1
                    updatedSynced[nbId] = combined.updatedAt
                } else if let l = localNb, (remoteNb == nil || l.updatedAt > remoteNb!.updatedAt + 1000) {
                    let target = remoteDir ?? notebooksDir.appendingPathComponent(nbId, isDirectory: true)
                    try fm.createDirectory(at: target, withIntermediateDirectories: true)
                    uploadNotebookDir(from: repository.notebookDir(nbId), to: target)
                    uploaded += 1
                    updatedSynced[nbId] = l.updatedAt
                } else if let r = remoteNb, let rdir = remoteDir, (localNb == nil || r.updatedAt > localNb!.updatedAt + 1000) {
                    downloadNotebookDir(from: rdir, to: repository.notebookDir(nbId))
                    downloaded += 1
                    updatedSynced[nbId] = r.updatedAt
                } else {
                    let latest = max(localNb?.updatedAt ?? 0, remoteNb?.updatedAt ?? 0)
                    if latest > 0 { updatedSynced[nbId] = latest }
                }
            }

            let newManifest = CloudSyncManifest(formatVersion: 1, updatedAtEpochMs: nowMs, folders: mergedFolders, deletedNotebooks: mergedDeleted)
            if let data = try? encoder.encode(newManifest) {
                try data.write(to: manifestUrl, options: .atomic)
            }

            var parts: [String] = []
            if uploaded > 0 { parts.append("↑\(uploaded)件アップロード") }
            if downloaded > 0 { parts.append("↓\(downloaded)件ダウンロード") }
            if merged > 0 { parts.append("⇄\(merged)件自動マージ") }
            if deleted > 0 { parts.append("🗑\(deleted)件削除") }
            let summary = parts.isEmpty ? "最新の状態です" : parts.joined(separator: " / ")

            return CloudSyncOutcome(
                success: true, uploaded: uploaded, downloaded: downloaded, merged: merged, deleted: deleted,
                mergedFolders: mergedFolders, mergedDeletedNotebooks: mergedDeleted,
                updatedSyncedAtMap: updatedSynced, folderName: rootUrl.lastPathComponent,
                message: "同期完了: \(summary)"
            )
        } catch {
            return CloudSyncOutcome(
                success: false, uploaded: 0, downloaded: 0, merged: 0, deleted: 0,
                mergedFolders: localFolders, mergedDeletedNotebooks: localDeletedNotebooks,
                updatedSyncedAtMap: lastSyncedAtMap, folderName: rootUrl.lastPathComponent,
                message: "同期エラー: \(error.localizedDescription)"
            )
        }
    }

    private func uploadNotebookDir(from localDir: URL, to remoteDir: URL) {
        try? fm.createDirectory(at: remoteDir, withIntermediateDirectories: true)
        guard let items = try? fm.contentsOfDirectory(at: localDir, includingPropertiesForKeys: nil) else { return }
        for item in items {
            let dest = remoteDir.appendingPathComponent(item.lastPathComponent)
            var isDir: ObjCBool = false
            if fm.fileExists(atPath: item.path, isDirectory: &isDir), isDir.boolValue {
                uploadNotebookDir(from: item, to: dest)
            } else if item.lastPathComponent == "notebook.json" || !fm.fileExists(atPath: dest.path) {
                try? fm.removeItem(at: dest)
                try? fm.copyItem(at: item, to: dest)
            }
        }
    }

    private func downloadNotebookDir(from remoteDir: URL, to localDir: URL) {
        try? fm.createDirectory(at: localDir, withIntermediateDirectories: true)
        guard let items = try? fm.contentsOfDirectory(at: remoteDir, includingPropertiesForKeys: nil) else { return }
        for item in items {
            let dest = localDir.appendingPathComponent(item.lastPathComponent)
            var isDir: ObjCBool = false
            if fm.fileExists(atPath: item.path, isDirectory: &isDir), isDir.boolValue {
                downloadNotebookDir(from: item, to: dest)
            } else if item.lastPathComponent == "notebook.json" || !fm.fileExists(atPath: dest.path) {
                try? fm.removeItem(at: dest)
                try? fm.copyItem(at: item, to: dest)
            }
        }
    }

    private func copyRemoteAssets(from remoteDir: URL, to localDir: URL) {
        try? fm.createDirectory(at: localDir, withIntermediateDirectories: true)
        guard let items = try? fm.contentsOfDirectory(at: remoteDir, includingPropertiesForKeys: nil) else { return }
        for item in items where item.lastPathComponent != "notebook.json" {
            let dest = localDir.appendingPathComponent(item.lastPathComponent)
            var isDir: ObjCBool = false
            if fm.fileExists(atPath: item.path, isDirectory: &isDir), isDir.boolValue {
                downloadNotebookDir(from: item, to: dest)
            } else if !fm.fileExists(atPath: dest.path) {
                try? fm.copyItem(at: item, to: dest)
            }
        }
    }

    private func mergeNotebooks(_ local: Notebook, _ remote: Notebook) -> Notebook {
        let primary = local.updatedAt >= remote.updatedAt ? local : remote
        let secondary = local.updatedAt >= remote.updatedAt ? remote : local
        let secPages = Dictionary(uniqueKeysWithValues: secondary.pages.map { ($0.id, $0) })
        var mergedPages: [PageData] = []
        var seen = Set<String>()

        for p in primary.pages {
            seen.insert(p.id)
            if let other = secPages[p.id] {
                var mp = p
                let sIds = Set(p.strokes.map(\.id))
                mp.strokes.append(contentsOf: other.strokes.filter { !sIds.contains($0.id) })
                let iIds = Set(p.images.map(\.id))
                mp.images.append(contentsOf: other.images.filter { !iIds.contains($0.id) })
                let tIds = Set(p.textBoxes.map(\.id))
                mp.textBoxes.append(contentsOf: other.textBoxes.filter { !tIds.contains($0.id) })
                let mIds = Set(p.maskTapes.map(\.id))
                mp.maskTapes.append(contentsOf: other.maskTapes.filter { !mIds.contains($0.id) })
                if mp.recognizedText.isEmpty { mp.recognizedText = other.recognizedText }
                mergedPages.append(mp)
            } else {
                mergedPages.append(p)
            }
        }
        for p in secondary.pages where !seen.contains(p.id) {
            mergedPages.append(p)
        }

        var out = primary
        out.pages = mergedPages
        out.isPinned = local.isPinned || remote.isPinned
        out.coverTemplate = primary.coverTemplate ?? secondary.coverTemplate
        out.coverImageFileName = primary.coverImageFileName ?? secondary.coverImageFileName
        out.updatedAt = max(Int64(Date().timeIntervalSince1970 * 1000), max(local.updatedAt, remote.updatedAt) + 1)
        return out
    }
}
