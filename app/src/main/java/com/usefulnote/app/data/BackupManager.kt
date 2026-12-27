package com.usefulnote.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and restores all UsefulNote data (notebooks, assets, imported PDFs, and preferences)
 * as a single portable ZIP archive. Also makes migrating to a future Web app seamless.
 */
class BackupManager(private val context: Context) {

    suspend fun exportBackupToUri(destUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val filesRoot = context.filesDir
            val notebooksDir = File(filesRoot, "notebooks")
            val prefsFile = File(filesRoot, "preferences.json")
            var fileCount = 0

            val outStream = context.contentResolver.openOutputStream(destUri)
                ?: error("保存先を開けませんでした")

            ZipOutputStream(BufferedOutputStream(outStream)).use { zos ->
                if (prefsFile.exists()) {
                    writeFileToZip(zos, prefsFile, "preferences.json")
                    fileCount++
                }
                if (notebooksDir.exists()) {
                    notebooksDir.walkTopDown().forEach { file ->
                        if (file.isFile) {
                            val relPath = file.relativeTo(filesRoot).path.replace('\\', '/')
                            writeFileToZip(zos, file, relPath)
                            fileCount++
                        }
                    }
                }
            }
            fileCount
        }
    }

    suspend fun restoreBackupFromUri(srcUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val filesRoot = context.filesDir.canonicalFile
            var restoredFiles = 0

            val inStream = context.contentResolver.openInputStream(srcUri)
                ?: error("バックアップファイルを開けませんでした")

            ZipInputStream(BufferedInputStream(inStream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/')
                        if (name == "preferences.json" || name.startsWith("notebooks/")) {
                            val destFile = File(filesRoot, name).canonicalFile
                            if (destFile.path.startsWith(filesRoot.path + File.separator)) {
                                destFile.parentFile?.mkdirs()
                                FileOutputStream(destFile).use { fos ->
                                    zis.copyTo(fos)
                                }
                                restoredFiles++
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            restoredFiles
        }
    }

    private fun writeFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { fis ->
            fis.copyTo(zos)
        }
        zos.closeEntry()
    }
}
