package com.usefulnote.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Imports PDF documents into UsefulNote for full handwriting/highlighter annotation,
 * and renders crisp high-DPI page bitmaps using Android's native PdfRenderer.
 */
class PdfImporter(
    private val context: Context,
    private val repository: NotebookRepository
) {
    private val pdfPageCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun importPdfAsNotebook(uri: Uri): Notebook? = withContext(Dispatchers.IO) {
        runCatching {
            val notebookId = UUID.randomUUID().toString()
            val pdfFileName = "source.pdf"
            val destFile = repository.pdfFile(notebookId, pdfFileName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            val pages = mutableListOf<PageData>()
            ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) return@withContext null
                    for (i in 0 until count) {
                        renderer.openPage(i).use { pdfPage ->
                            pages.add(
                                PageData(
                                    widthPt = pdfPage.width.toFloat().coerceAtLeast(100f),
                                    heightPt = pdfPage.height.toFloat().coerceAtLeast(100f),
                                    template = PaperTemplate.BLANK,
                                    backgroundColor = PaperBackgroundColor.WHITE,
                                    pdfFileName = pdfFileName,
                                    pdfPageIndex = i
                                )
                            )
                        }
                    }
                }
            }

            val title = queryDisplayName(uri)?.removeSuffix(".pdf")?.removeSuffix(".PDF")
                ?: "PDFノート"

            val notebook = Notebook(
                id = notebookId,
                title = title,
                isPdfNotebook = true,
                pages = pages
            )
            repository.saveNotebook(notebook)
            notebook
        }.getOrNull()
    }

    suspend fun renderPdfPage(
        notebookId: String,
        pdfFileName: String,
        pageIndex: Int,
        scale: Float = 2.5f
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$notebookId/$pdfFileName/$pageIndex/$scale"
        pdfPageCache.get(key)?.let { return@withContext it }

        val file = repository.pdfFile(notebookId, pdfFileName)
        if (!file.exists()) return@withContext null

        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                    renderer.openPage(pageIndex).use { page ->
                        val bmpW = (page.width * scale).roundToInt().coerceIn(64, 3200)
                        val bmpH = (page.height * scale).roundToInt().coerceIn(64, 3200)
                        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pdfPageCache.put(key, bmp)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * Renders a specific cropped region of a PDF page directly at ultra-high resolution
     * using RENDER_MODE_FOR_PRINT so PDF text and diagrams stay razor-sharp in screenshots.
     */
    fun renderPdfCropSync(
        notebookId: String,
        pdfFileName: String,
        pageIndex: Int,
        cropRectPt: com.usefulnote.app.model.RectBounds,
        outWidthPx: Int,
        outHeightPx: Int
    ): Bitmap? {
        val file = repository.pdfFile(notebookId, pdfFileName)
        if (!file.exists()) return null

        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return null
                    renderer.openPage(pageIndex).use { page ->
                        val bmp = Bitmap.createBitmap(
                            outWidthPx.coerceIn(32, 4096),
                            outHeightPx.coerceIn(32, 4096),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(Color.WHITE)
                        val scaleX = bmp.width.toFloat() / cropRectPt.width.coerceAtLeast(1f)
                        val scaleY = bmp.height.toFloat() / cropRectPt.height.coerceAtLeast(1f)
                        val matrix = android.graphics.Matrix().apply {
                            postTranslate(-cropRectPt.left, -cropRectPt.top)
                            postScale(scaleX, scaleY)
                        }
                        page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
