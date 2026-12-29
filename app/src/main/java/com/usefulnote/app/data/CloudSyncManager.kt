package com.usefulnote.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.usefulnote.app.model.Notebook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

import com.usefulnote.app.model.PageData

@Serializable
data class CloudSyncManifest(
    val formatVersion: Int = 1,
    val updatedAtEpochMs: Long = 0L,
    val folders: List<String> = emptyList(),
    val deletedNotebooks: Map<String, Long> = emptyMap()
)

@Serializable
data class PortableSyncArchive(
    val formatVersion: Int = 2,
    val updatedAtEpochMs: Long = 0L,
    val folders: List<String> = emptyList(),
    val deletedNotebooks: Map<String, Long> = emptyMap(),
    val notebooks: List<Notebook> = emptyList(),
    val blobs: Map<String, String> = emptyMap()
)

data class CloudSyncResult(
    val success: Boolean,
    val uploadedCount: Int = 0,
    val downloadedCount: Int = 0,
    val mergedCount: Int = 0,
    val deletedCount: Int = 0,
    val mergedFolders: List<String> = emptyList(),
    val mergedDeletedNotebooks: Map<String, Long> = emptyMap(),
    val updatedSyncedAtMap: Map<String, Long> = emptyMap(),
    val message: String
)

/**
 * Bidirectional cloud sync engine powered by Android's Storage Access Framework (SAF).
 *
 * Works out-of-the-box with each user's own Google Drive, OneDrive, Dropbox, Nextcloud,
 * or synced local folder (without requiring central servers or OAuth secrets), and uses
 * a portable open directory layout (`UsefulNoteSync/notebooks/<id>/...`) designed to be
 * directly compatible with a future Web / iCloud Drive client.
 *
 * Supports conflict detection via per-notebook [lastSyncedAtMap], tombstone-based deletion
 * propagation via `manifest.json` (`deletedNotebooks`), and automatic page/element-level
 * smart merging when two devices edit the same notebook offline before syncing.
 */
class CloudSyncManager(
    private val context: Context,
    private val repository: NotebookRepository
) {
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private data class DocEntry(
        val docId: String,
        val name: String,
        val mimeType: String,
        val size: Long
    ) {
        val isDirectory: Boolean
            get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    fun resolveFolderDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (docId != null) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            runCatching {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
            val tail = docId.substringAfterLast(':').substringAfterLast('/')
            if (tail.isNotBlank()) return tail
        }
        return treeUri.lastPathSegment ?: "選択済みフォルダ"
    }

    suspend fun syncWithTreeUri(
        treeUri: Uri,
        localFolders: List<String>,
        lastSyncedAtMap: Map<String, Long> = emptyMap(),
        localDeletedNotebooks: Map<String, Long> = emptyMap()
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootChildren = listChildren(treeUri, rootDocId)
            val existingLegacySync = rootChildren.firstOrNull { it.isDirectory && it.name == "UsefulNoteSync" }
            val syncDirId = existingLegacySync?.docId
                ?: findOrCreateDirectory(treeUri, rootDocId, "UfulNoteSync")
                ?: return@withContext CloudSyncResult(
                    success = false,
                    message = "同期フォルダへのアクセス権限がありません。フォルダを再選択してください"
                )
            val notebooksDirId = findOrCreateDirectory(treeUri, syncDirId, "notebooks")
                ?: return@withContext CloudSyncResult(
                    success = false,
                    message = "同期用サブフォルダの作成に失敗しました"
                )

            // 1. Merge folder list & deletion tombstones via manifest.json (and any existing UfulNoteSync.json bridge)
            val syncChildren = listChildren(treeUri, syncDirId)
            val bridgeInSync = syncChildren.firstOrNull { !it.isDirectory && it.name == "UfulNoteSync.json" }
            val bridgeInRoot = if (syncDirId != rootDocId) {
                rootChildren.firstOrNull { !it.isDirectory && it.name == "UfulNoteSync.json" }
            } else null
            val bridgeArchive: PortableSyncArchive? = listOfNotNull(bridgeInSync, bridgeInRoot)
                .mapNotNull { entry ->
                    readTextFile(treeUri, entry.docId)?.takeIf { it.isNotBlank() }?.let { text ->
                        runCatching { json.decodeFromString<PortableSyncArchive>(text) }.getOrNull()
                    }
                }
                .maxByOrNull { it.updatedAtEpochMs }

            val remoteManifest = syncChildren.firstOrNull { it.name == "manifest.json" && !it.isDirectory }
                ?.let { entry ->
                    readTextFile(treeUri, entry.docId)?.let { text ->
                        runCatching { json.decodeFromString<CloudSyncManifest>(text) }.getOrNull()
                    }
                }
            val mergedFolders = (localFolders + (remoteManifest?.folders ?: emptyList()) + (bridgeArchive?.folders ?: emptyList()))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()

            val nowMs = System.currentTimeMillis()
            val retentionCutoffMs = nowMs - 180L * 24L * 60L * 60L * 1000L // keep tombstones for 180 days
            val mergedDeletedNotebooks = mutableMapOf<String, Long>()
            for ((id, ts) in localDeletedNotebooks) {
                if (ts > retentionCutoffMs) {
                    mergedDeletedNotebooks[id] = maxOf(mergedDeletedNotebooks[id] ?: 0L, ts)
                }
            }
            for ((id, ts) in (remoteManifest?.deletedNotebooks ?: emptyMap())) {
                if (ts > retentionCutoffMs) {
                    mergedDeletedNotebooks[id] = maxOf(mergedDeletedNotebooks[id] ?: 0L, ts)
                }
            }
            for ((id, ts) in (bridgeArchive?.deletedNotebooks ?: emptyMap())) {
                if (ts > retentionCutoffMs) {
                    mergedDeletedNotebooks[id] = maxOf(mergedDeletedNotebooks[id] ?: 0L, ts)
                }
            }

            // 1b. Pre-merge any newer notebooks from UfulNoteSync.json (e.g. edited on iOS Google Drive) into local storage
            if (bridgeArchive != null) {
                val preLocalMap = repository.listNotebooks().associateBy { it.id }
                for (remoteNb in bridgeArchive.notebooks) {
                    val nbId = remoteNb.id
                    val delAt = mergedDeletedNotebooks[nbId] ?: 0L
                    if (delAt > 0L && remoteNb.updatedAt <= delAt + 1000L) continue
                    val localNb = preLocalMap[nbId]
                    val lastSync = lastSyncedAtMap[nbId] ?: 0L
                    val localChanged = localNb != null && localNb.updatedAt > lastSync + 1000L
                    val remoteChanged = remoteNb.updatedAt > lastSync + 1000L
                    val bothModified = localNb != null && localChanged && remoteChanged &&
                        (lastSync > 0L || kotlin.math.abs(localNb.updatedAt - remoteNb.updatedAt) > 1000L)

                    fun restoreBridgeBlobs() {
                        val prefix = "$nbId/"
                        for ((key, b64) in bridgeArchive.blobs) {
                            if (!key.startsWith(prefix)) continue
                            val dest = File(repository.notebookDir(nbId), key.removePrefix(prefix))
                            if (!dest.exists()) {
                                dest.parentFile?.mkdirs()
                                runCatching {
                                    dest.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                                }
                            }
                        }
                    }

                    if (bothModified) {
                        restoreBridgeBlobs()
                        repository.saveNotebook(mergeNotebooks(localNb!!, remoteNb))
                    } else if (localNb == null || remoteNb.updatedAt > localNb.updatedAt + 1000L) {
                        restoreBridgeBlobs()
                        repository.saveNotebook(remoteNb)
                    }
                }
            }

            // 2. Index local & remote notebooks
            val localNotebooks = repository.listNotebooks().associateBy { it.id }
            val remoteNotebookDirs = listChildren(treeUri, notebooksDirId)
                .filter { it.isDirectory }
                .associateBy { it.name }

            val allIds = (localNotebooks.keys + remoteNotebookDirs.keys + mergedDeletedNotebooks.keys).toSortedSet()
            val updatedSyncedAt = lastSyncedAtMap.toMutableMap()
            var uploaded = 0
            var downloaded = 0
            var merged = 0
            var deleted = 0

            for (nbId in allIds) {
                val localNb = localNotebooks[nbId]
                val remoteDir = remoteNotebookDirs[nbId]
                val remoteNb = remoteDir?.let { dir ->
                    val nbEntry = listChildren(treeUri, dir.docId)
                        .firstOrNull { it.name == "notebook.json" && !it.isDirectory }
                    nbEntry?.let { entry ->
                        readTextFile(treeUri, entry.docId)?.let { text ->
                            runCatching { json.decodeFromString<Notebook>(text) }.getOrNull()
                        }
                    }
                }

                // 2a. Tombstone reconciliation: propagate notebook deletions bidirectionally
                val deletedAt = mergedDeletedNotebooks[nbId] ?: 0L
                if (deletedAt > 0L) {
                    val localNewer = localNb != null && localNb.updatedAt > deletedAt + 1000L
                    val remoteNewer = remoteNb != null && remoteNb.updatedAt > deletedAt + 1000L
                    if (!localNewer && !remoteNewer) {
                        var didDelete = false
                        if (localNb != null) {
                            repository.deleteNotebook(nbId)
                            didDelete = true
                        }
                        if (remoteDir != null) {
                            deleteDocumentRecursive(treeUri, remoteDir.docId, isDir = true)
                            didDelete = true
                        }
                        updatedSyncedAt.remove(nbId)
                        if (didDelete) deleted++
                        continue
                    } else {
                        // A newer edit/restore occurred after deletion — clear stale tombstone
                        mergedDeletedNotebooks.remove(nbId)
                    }
                }

                val lastSync = lastSyncedAtMap[nbId] ?: 0L
                val localChanged = localNb != null && localNb.updatedAt > lastSync + 1000L
                val remoteChanged = remoteNb != null && remoteNb.updatedAt > lastSync + 1000L
                val bothModified = localNb != null && remoteNb != null && localChanged && remoteChanged &&
                    (lastSync > 0L || kotlin.math.abs(localNb.updatedAt - remoteNb.updatedAt) > 1000L)

                when {
                    bothModified && remoteDir != null -> {
                        // True concurrent edit on two devices: smart-merge pages & strokes so neither side is lost
                        downloadNotebookAssetsOnly(treeUri, remoteDir.docId, nbId)
                        val mergedNb = mergeNotebooks(localNb!!, remoteNb!!)
                        repository.saveNotebook(mergedNb)
                        uploadNotebookDir(treeUri, remoteDir.docId, nbId)
                        merged++
                        updatedSyncedAt[nbId] = mergedNb.updatedAt
                    }
                    localNb != null && (remoteNb == null || localNb.updatedAt > remoteNb.updatedAt + 1000L) -> {
                        // Upload local -> cloud
                        val targetDirId = remoteDir?.docId
                            ?: findOrCreateDirectory(treeUri, notebooksDirId, nbId)
                            ?: continue
                        uploadNotebookDir(treeUri, targetDirId, nbId)
                        uploaded++
                        updatedSyncedAt[nbId] = localNb.updatedAt
                    }
                    remoteNb != null && (localNb == null || remoteNb.updatedAt > localNb.updatedAt + 1000L) -> {
                        // Download cloud -> local
                        remoteDir?.let { dir ->
                            downloadNotebookDir(treeUri, dir.docId, nbId)
                            downloaded++
                            updatedSyncedAt[nbId] = remoteNb.updatedAt
                        }
                    }
                    else -> {
                        val latest = maxOf(localNb?.updatedAt ?: 0L, remoteNb?.updatedAt ?: 0L)
                        if (latest > 0L) {
                            updatedSyncedAt[nbId] = latest
                        }
                    }
                }
            }

            // 3. Write updated manifest.json
            val newManifest = CloudSyncManifest(
                formatVersion = 1,
                updatedAtEpochMs = System.currentTimeMillis(),
                folders = mergedFolders,
                deletedNotebooks = mergedDeletedNotebooks
            )
            writeTextFile(
                treeUri = treeUri,
                parentDocId = syncDirId,
                existingChildren = syncChildren,
                fileName = "manifest.json",
                mimeType = "application/json",
                content = json.encodeToString(newManifest)
            )

            // 4. Write UfulNoteSync.json bridge archive so iOS Google Drive / OneDrive single-file sync sees every notebook!
            runCatching {
                val latestNotebooks = repository.listNotebooks()
                val bridgeBlobs = mutableMapOf<String, String>()
                for (nb in latestNotebooks) {
                    val nbDir = repository.notebookDir(nb.id)
                    nbDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }?.forEach { f ->
                        bridgeBlobs["${nb.id}/${f.name}"] = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    }
                    repository.assetsDir(nb.id).listFiles { f -> f.isFile }?.forEach { f ->
                        bridgeBlobs["${nb.id}/assets/${f.name}"] = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    }
                }
                val bridgeOut = PortableSyncArchive(
                    formatVersion = 2,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    folders = mergedFolders,
                    deletedNotebooks = mergedDeletedNotebooks,
                    notebooks = latestNotebooks,
                    blobs = bridgeBlobs
                )
                val bridgeJson = json.encodeToString(bridgeOut)
                writeTextFile(
                    treeUri = treeUri,
                    parentDocId = syncDirId,
                    existingChildren = syncChildren,
                    fileName = "UfulNoteSync.json",
                    mimeType = "application/json",
                    content = bridgeJson
                )
                if (bridgeInRoot != null) {
                    writeTextFile(
                        treeUri = treeUri,
                        parentDocId = rootDocId,
                        existingChildren = rootChildren,
                        fileName = "UfulNoteSync.json",
                        mimeType = "application/json",
                        content = bridgeJson
                    )
                }
            }

            val parts = buildList {
                if (uploaded > 0) add("↑${uploaded}件アップロード")
                if (downloaded > 0) add("↓${downloaded}件ダウンロード")
                if (merged > 0) add("⇄${merged}件自動マージ")
                if (deleted > 0) add("🗑${deleted}件削除")
            }
            val summary = if (parts.isEmpty()) "最新の状態です（変更なし）" else parts.joinToString(" / ")
            CloudSyncResult(
                success = true,
                uploadedCount = uploaded,
                downloadedCount = downloaded,
                mergedCount = merged,
                deletedCount = deleted,
                mergedFolders = mergedFolders,
                mergedDeletedNotebooks = mergedDeletedNotebooks,
                updatedSyncedAtMap = updatedSyncedAt,
                message = "同期完了: $summary"
            )
        }.getOrElse { err ->
            CloudSyncResult(
                success = false,
                message = "同期エラー: ${err.localizedMessage ?: "フォルダにアクセスできません"}"
            )
        }
    }

    private fun uploadNotebookDir(treeUri: Uri, remoteNotebookDirId: String, notebookId: String) {
        val localDir = repository.notebookDir(notebookId)
        val remoteEntries = listChildren(treeUri, remoteNotebookDirId)

        // Upload notebook.json
        val nbFile = File(localDir, "notebook.json")
        if (nbFile.exists()) {
            writeBinaryFile(
                treeUri = treeUri,
                parentDocId = remoteNotebookDirId,
                existingChildren = remoteEntries,
                fileName = "notebook.json",
                mimeType = "application/json",
                sourceFile = nbFile,
                skipIfSameSize = false
            )
        }

        // Upload any PDFs in notebook root
        localDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }
            ?.forEach { pdf ->
                writeBinaryFile(
                    treeUri = treeUri,
                    parentDocId = remoteNotebookDirId,
                    existingChildren = remoteEntries,
                    fileName = pdf.name,
                    mimeType = "application/pdf",
                    sourceFile = pdf,
                    skipIfSameSize = true
                )
            }

        // Upload assets/
        val localAssetsDir = repository.assetsDir(notebookId)
        val localAssets = localAssetsDir.listFiles { f -> f.isFile } ?: emptyArray()
        if (localAssets.isNotEmpty()) {
            val remoteAssetsDirId = findOrCreateDirectory(treeUri, remoteNotebookDirId, "assets") ?: return
            val remoteAssetEntries = listChildren(treeUri, remoteAssetsDirId)
            localAssets.forEach { asset ->
                val mime = if (asset.name.endsWith(".png", ignoreCase = true)) "image/png" else "application/octet-stream"
                writeBinaryFile(
                    treeUri = treeUri,
                    parentDocId = remoteAssetsDirId,
                    existingChildren = remoteAssetEntries,
                    fileName = asset.name,
                    mimeType = mime,
                    sourceFile = asset,
                    skipIfSameSize = true
                )
            }
        }
    }

    private fun downloadNotebookDir(treeUri: Uri, remoteNotebookDirId: String, notebookId: String) {
        val localDir = repository.notebookDir(notebookId)
        val remoteEntries = listChildren(treeUri, remoteNotebookDirId)

        remoteEntries.forEach { entry ->
            if (!entry.isDirectory) {
                val outFile = File(localDir, entry.name)
                if (entry.name == "notebook.json" || !outFile.exists() || outFile.length() != entry.size) {
                    downloadBinaryFile(treeUri, entry.docId, outFile)
                }
            } else if (entry.name == "assets") {
                val localAssetsDir = repository.assetsDir(notebookId)
                val remoteAssets = listChildren(treeUri, entry.docId)
                remoteAssets.filter { !it.isDirectory }.forEach { assetEntry ->
                    val outFile = File(localAssetsDir, assetEntry.name)
                    if (!outFile.exists() || outFile.length() != assetEntry.size) {
                        downloadBinaryFile(treeUri, assetEntry.docId, outFile)
                    }
                }
            }
        }
    }

    /**
     * Downloads missing PDFs and image assets from cloud without overwriting local notebook.json.
     * Used right before saving a conflict-merged notebook.
     */
    private fun downloadNotebookAssetsOnly(treeUri: Uri, remoteNotebookDirId: String, notebookId: String) {
        val localDir = repository.notebookDir(notebookId)
        val remoteEntries = listChildren(treeUri, remoteNotebookDirId)
        remoteEntries.forEach { entry ->
            if (!entry.isDirectory && entry.name != "notebook.json") {
                val outFile = File(localDir, entry.name)
                if (!outFile.exists() || outFile.length() != entry.size) {
                    downloadBinaryFile(treeUri, entry.docId, outFile)
                }
            } else if (entry.isDirectory && entry.name == "assets") {
                val localAssetsDir = repository.assetsDir(notebookId)
                val remoteAssets = listChildren(treeUri, entry.docId)
                remoteAssets.filter { !it.isDirectory }.forEach { assetEntry ->
                    val outFile = File(localAssetsDir, assetEntry.name)
                    if (!outFile.exists() || outFile.length() != assetEntry.size) {
                        downloadBinaryFile(treeUri, assetEntry.docId, outFile)
                    }
                }
            }
        }
    }

    companion object {
        /**
         * Conflict-safe page & element-level merge when two devices edited the same notebook
         * before syncing. Unions pages, strokes, images, text boxes, and mask tapes by ID so
         * neither device's handwriting or newly added pages are overwritten.
         */
        fun mergeNotebooks(local: Notebook, remote: Notebook): Notebook {
            val primary = if (local.updatedAt >= remote.updatedAt) local else remote
            val secondary = if (local.updatedAt >= remote.updatedAt) remote else local

            val secondaryPagesById = secondary.pages.associateBy { it.id }
            val mergedPages = mutableListOf<PageData>()
            val seenPageIds = HashSet<String>()

            for (p in primary.pages) {
                seenPageIds.add(p.id)
                val other = secondaryPagesById[p.id]
                mergedPages.add(if (other != null) mergePage(p, other) else p)
            }
            for (p in secondary.pages) {
                if (seenPageIds.add(p.id)) {
                    mergedPages.add(p)
                }
            }

            val mergedTimestamp = System.currentTimeMillis()
                .coerceAtLeast(maxOf(local.updatedAt, remote.updatedAt) + 1L)

            return primary.copy(
                folderName = primary.folderName.ifBlank { secondary.folderName },
                isPinned = local.isPinned || remote.isPinned,
                coverTemplate = primary.coverTemplate ?: secondary.coverTemplate,
                coverImageFileName = primary.coverImageFileName ?: secondary.coverImageFileName,
                pages = mergedPages,
                updatedAt = mergedTimestamp
            )
        }

        private fun mergePage(primary: PageData, secondary: PageData): PageData {
            val strokeIds = primary.strokes.mapTo(HashSet()) { it.id }
            val mergedStrokes = primary.strokes + secondary.strokes.filter { it.id !in strokeIds }

            val imageIds = primary.images.mapTo(HashSet()) { it.id }
            val mergedImages = primary.images + secondary.images.filter { it.id !in imageIds }

            val textIds = primary.textBoxes.mapTo(HashSet()) { it.id }
            val mergedTextBoxes = primary.textBoxes + secondary.textBoxes.filter { it.id !in textIds }

            val tapeIds = primary.maskTapes.mapTo(HashSet()) { it.id }
            val mergedTapes = primary.maskTapes + secondary.maskTapes.filter { it.id !in tapeIds }

            return primary.copy(
                strokes = mergedStrokes,
                images = mergedImages,
                textBoxes = mergedTextBoxes,
                maskTapes = mergedTapes,
                isBookmarked = primary.isBookmarked || secondary.isBookmarked,
                bookmarkTitle = primary.bookmarkTitle.ifBlank { secondary.bookmarkTitle },
                recognizedText = primary.recognizedText.ifBlank { secondary.recognizedText }
            )
        }
    }

    private fun listChildren(treeUri: Uri, parentDocId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val result = mutableListOf<DocEntry>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    val size = if (c.isNull(3)) -1L else c.getLong(3)
                    result.add(DocEntry(id, name, mime, size))
                }
            }
        }
        return result
    }

    private fun findOrCreateDirectory(treeUri: Uri, parentDocId: String, dirName: String): String? {
        val existing = listChildren(treeUri, parentDocId)
            .firstOrNull { it.isDirectory && it.name == dirName }
        if (existing != null) return existing.docId

        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdUri = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                dirName
            )
        }.getOrNull() ?: return null
        return DocumentsContract.getDocumentId(createdUri)
    }

    private fun readTextFile(treeUri: Uri, docId: String): String? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    private fun writeTextFile(
        treeUri: Uri,
        parentDocId: String,
        existingChildren: List<DocEntry>,
        fileName: String,
        mimeType: String,
        content: String
    ) {
        val existing = existingChildren.firstOrNull { !it.isDirectory && it.name == fileName }
        val targetUri = if (existing != null) {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, existing.docId)
        } else {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName) ?: return
        }
        context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }

    private fun writeBinaryFile(
        treeUri: Uri,
        parentDocId: String,
        existingChildren: List<DocEntry>,
        fileName: String,
        mimeType: String,
        sourceFile: File,
        skipIfSameSize: Boolean
    ) {
        val existing = existingChildren.firstOrNull { !it.isDirectory && it.name == fileName }
        if (skipIfSameSize && existing != null && existing.size == sourceFile.length()) {
            return
        }
        val targetUri = if (existing != null) {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, existing.docId)
        } else {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName) ?: return
        }
        context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
            FileInputStream(sourceFile).use { input ->
                input.copyTo(out)
            }
        }
    }

    private fun downloadBinaryFile(treeUri: Uri, docId: String, destFile: File) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output)
            }
        }
        if (tmp.exists()) {
            tmp.renameTo(destFile)
        }
    }

    fun resolveSingleFileDisplayName(fileUri: Uri): String {
        runCatching {
            context.contentResolver.query(
                fileUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return fileUri.lastPathSegment?.substringAfterLast('/') ?: "UfulNoteSync.json"
    }

    /**
     * Single-file bidirectional sync (`UfulNoteSync.json`) 100% compatible with iPadOS / iOS & Web
     * Google Drive / OneDrive single-file sync.
     */
    suspend fun syncWithSingleFileUri(
        fileUri: Uri,
        localFolders: List<String>,
        lastSyncedAtMap: Map<String, Long> = emptyMap(),
        localDeletedNotebooks: Map<String, Long> = emptyMap()
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        runCatching {
            val remoteText = runCatching {
                context.contentResolver.openInputStream(fileUri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            val remoteArchive = remoteText?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString<PortableSyncArchive>(it) }.getOrNull()
            } ?: PortableSyncArchive()

            val mergedFolders = (localFolders + remoteArchive.folders)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()

            val nowMs = System.currentTimeMillis()
            val retentionCutoffMs = nowMs - 180L * 24L * 60L * 60L * 1000L
            val mergedDeletedNotebooks = mutableMapOf<String, Long>()
            for ((id, ts) in localDeletedNotebooks) {
                if (ts > retentionCutoffMs) mergedDeletedNotebooks[id] = maxOf(mergedDeletedNotebooks[id] ?: 0L, ts)
            }
            for ((id, ts) in remoteArchive.deletedNotebooks) {
                if (ts > retentionCutoffMs) mergedDeletedNotebooks[id] = maxOf(mergedDeletedNotebooks[id] ?: 0L, ts)
            }

            val localMap = repository.listNotebooks().associateBy { it.id }
            val remoteMap = remoteArchive.notebooks.associateBy { it.id }
            val allIds = (localMap.keys + remoteMap.keys + mergedDeletedNotebooks.keys).toSortedSet()
            val updatedSyncedAt = lastSyncedAtMap.toMutableMap()
            val finalNotebooks = mutableListOf<Notebook>()
            val finalBlobs = remoteArchive.blobs.toMutableMap()
            var uploaded = 0
            var downloaded = 0
            var merged = 0
            var deleted = 0

            fun collectLocalBlobs(nbId: String) {
                val nbDir = repository.notebookDir(nbId)
                nbDir.listFiles { f -> f.isFile && f.name.endsWith(".pdf", ignoreCase = true) }?.forEach { f ->
                    val key = "$nbId/${f.name}"
                    if (!finalBlobs.containsKey(key)) {
                        finalBlobs[key] = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    }
                }
                repository.assetsDir(nbId).listFiles { f -> f.isFile }?.forEach { f ->
                    val key = "$nbId/assets/${f.name}"
                    if (!finalBlobs.containsKey(key)) {
                        finalBlobs[key] = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    }
                }
            }

            fun restoreBlobsLocally(nbId: String) {
                val prefix = "$nbId/"
                for ((key, b64) in remoteArchive.blobs) {
                    if (!key.startsWith(prefix)) continue
                    val rel = key.removePrefix(prefix)
                    val dest = File(repository.notebookDir(nbId), rel)
                    if (!dest.exists()) {
                        dest.parentFile?.mkdirs()
                        runCatching {
                            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                            dest.writeBytes(bytes)
                        }
                    }
                }
            }

            for (nbId in allIds) {
                val localNb = localMap[nbId]
                val remoteNb = remoteMap[nbId]

                val deletedAt = mergedDeletedNotebooks[nbId] ?: 0L
                if (deletedAt > 0L) {
                    val localNewer = localNb != null && localNb.updatedAt > deletedAt + 1000L
                    val remoteNewer = remoteNb != null && remoteNb.updatedAt > deletedAt + 1000L
                    if (!localNewer && !remoteNewer) {
                        var didDelete = false
                        if (localNb != null) { repository.deleteNotebook(nbId); didDelete = true }
                        if (remoteNb != null) { didDelete = true }
                        finalBlobs.keys.removeAll { it.startsWith("$nbId/") }
                        updatedSyncedAt.remove(nbId)
                        if (didDelete) deleted++
                        continue
                    } else {
                        mergedDeletedNotebooks.remove(nbId)
                    }
                }

                val lastSync = lastSyncedAtMap[nbId] ?: 0L
                val localChanged = localNb != null && localNb.updatedAt > lastSync + 1000L
                val remoteChanged = remoteNb != null && remoteNb.updatedAt > lastSync + 1000L
                val bothModified = localNb != null && remoteNb != null && localChanged && remoteChanged &&
                    (lastSync > 0L || kotlin.math.abs(localNb.updatedAt - remoteNb.updatedAt) > 1000L)

                when {
                    bothModified -> {
                        restoreBlobsLocally(nbId)
                        val combined = mergeNotebooks(localNb!!, remoteNb!!)
                        repository.saveNotebook(combined)
                        collectLocalBlobs(nbId)
                        finalNotebooks.add(combined)
                        merged++
                        updatedSyncedAt[nbId] = combined.updatedAt
                    }
                    localNb != null && (remoteNb == null || localNb.updatedAt > remoteNb.updatedAt + 1000L) -> {
                        collectLocalBlobs(nbId)
                        finalNotebooks.add(localNb)
                        uploaded++
                        updatedSyncedAt[nbId] = localNb.updatedAt
                    }
                    remoteNb != null && (localNb == null || remoteNb.updatedAt > localNb.updatedAt + 1000L) -> {
                        restoreBlobsLocally(nbId)
                        repository.saveNotebook(remoteNb)
                        finalNotebooks.add(remoteNb)
                        downloaded++
                        updatedSyncedAt[nbId] = remoteNb.updatedAt
                    }
                    else -> {
                        val kept = localNb ?: remoteNb
                        if (kept != null) {
                            finalNotebooks.add(kept)
                            updatedSyncedAt[nbId] = kept.updatedAt
                        }
                    }
                }
            }

            val outArchive = PortableSyncArchive(
                formatVersion = 2,
                updatedAtEpochMs = nowMs,
                folders = mergedFolders,
                deletedNotebooks = mergedDeletedNotebooks,
                notebooks = finalNotebooks,
                blobs = finalBlobs
            )
            val encoded = json.encodeToString(outArchive)
            context.contentResolver.openOutputStream(fileUri, "wt")?.use { out ->
                out.write(encoded.toByteArray(Charsets.UTF_8))
            } ?: error("同期ファイルに書き込めませんでした")

            val parts = buildList {
                if (uploaded > 0) add("↑${uploaded}件アップロード")
                if (downloaded > 0) add("↓${downloaded}件ダウンロード")
                if (merged > 0) add("⇄${merged}件自動マージ")
                if (deleted > 0) add("🗑${deleted}件削除")
            }
            val summary = if (parts.isEmpty()) "最新の状態です（変更なし）" else parts.joinToString(" / ")
            CloudSyncResult(
                success = true,
                uploadedCount = uploaded,
                downloadedCount = downloaded,
                mergedCount = merged,
                deletedCount = deleted,
                mergedFolders = mergedFolders,
                mergedDeletedNotebooks = mergedDeletedNotebooks,
                updatedSyncedAtMap = updatedSyncedAt,
                message = "同期完了: $summary"
            )
        }.getOrElse { err ->
            CloudSyncResult(
                success = false,
                message = "同期エラー: ${err.localizedMessage ?: "同期ファイルにアクセスできません"}"
            )
        }
    }

    private fun deleteDocumentRecursive(treeUri: Uri, docId: String, isDir: Boolean) {
        if (isDir) {
            for (child in listChildren(treeUri, docId)) {
                deleteDocumentRecursive(treeUri, child.docId, child.isDirectory)
            }
        }
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }
}
