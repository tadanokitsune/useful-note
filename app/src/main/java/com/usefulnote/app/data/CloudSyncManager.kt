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

@Serializable
data class CloudSyncManifest(
    val formatVersion: Int = 1,
    val updatedAtEpochMs: Long = 0L,
    val folders: List<String> = emptyList()
)

data class CloudSyncResult(
    val success: Boolean,
    val uploadedCount: Int = 0,
    val downloadedCount: Int = 0,
    val mergedFolders: List<String> = emptyList(),
    val message: String
)

/**
 * Bidirectional cloud sync engine powered by Android's Storage Access Framework (SAF).
 *
 * Works out-of-the-box with each user's own Google Drive, OneDrive, Dropbox, Nextcloud,
 * or synced local folder (without requiring central servers or OAuth secrets), and uses
 * a portable open directory layout (`UsefulNoteSync/notebooks/<id>/...`) designed to be
 * directly compatible with a future Web / iCloud Drive client.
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
        localFolders: List<String>
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val syncDirId = findOrCreateDirectory(treeUri, rootDocId, "UsefulNoteSync")
                ?: return@withContext CloudSyncResult(
                    success = false,
                    message = "同期フォルダへのアクセス権限がありません。フォルダを再選択してください"
                )
            val notebooksDirId = findOrCreateDirectory(treeUri, syncDirId, "notebooks")
                ?: return@withContext CloudSyncResult(
                    success = false,
                    message = "同期用サブフォルダの作成に失敗しました"
                )

            // 1. Merge folder list via manifest.json
            val syncChildren = listChildren(treeUri, syncDirId)
            val remoteManifest = syncChildren.firstOrNull { it.name == "manifest.json" && !it.isDirectory }
                ?.let { entry ->
                    readTextFile(treeUri, entry.docId)?.let { text ->
                        runCatching { json.decodeFromString<CloudSyncManifest>(text) }.getOrNull()
                    }
                }
            val mergedFolders = (localFolders + (remoteManifest?.folders ?: emptyList()))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()

            // 2. Index local & remote notebooks
            val localNotebooks = repository.listNotebooks().associateBy { it.id }
            val remoteNotebookDirs = listChildren(treeUri, notebooksDirId)
                .filter { it.isDirectory }
                .associateBy { it.name }

            val allIds = (localNotebooks.keys + remoteNotebookDirs.keys).toSortedSet()
            var uploaded = 0
            var downloaded = 0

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

                when {
                    localNb != null && (remoteNb == null || localNb.updatedAt > remoteNb.updatedAt + 1000L) -> {
                        // Upload local -> cloud
                        val targetDirId = remoteDir?.docId
                            ?: findOrCreateDirectory(treeUri, notebooksDirId, nbId)
                            ?: continue
                        uploadNotebookDir(treeUri, targetDirId, nbId)
                        uploaded++
                    }
                    remoteNb != null && (localNb == null || remoteNb.updatedAt > localNb.updatedAt + 1000L) -> {
                        // Download cloud -> local
                        if (remoteDir != null) {
                            downloadNotebookDir(treeUri, remoteDir.docId, nbId)
                            downloaded++
                        }
                    }
                }
            }

            // 3. Write updated manifest.json
            val newManifest = CloudSyncManifest(
                formatVersion = 1,
                updatedAtEpochMs = System.currentTimeMillis(),
                folders = mergedFolders
            )
            writeTextFile(
                treeUri = treeUri,
                parentDocId = syncDirId,
                existingChildren = syncChildren,
                fileName = "manifest.json",
                mimeType = "application/json",
                content = json.encodeToString(newManifest)
            )

            val summary = when {
                uploaded == 0 && downloaded == 0 -> "最新の状態です（変更なし）"
                else -> "↑${uploaded}件アップロード / ↓${downloaded}件ダウンロード"
            }
            CloudSyncResult(
                success = true,
                uploadedCount = uploaded,
                downloadedCount = downloaded,
                mergedFolders = mergedFolders,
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
}
