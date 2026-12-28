package com.usefulnote.app.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Switch
import com.usefulnote.app.model.CoverTemplate
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewNotebookDialog(
    availableFolders: List<String> = emptyList(),
    initialFolder: String = "",
    defaultSize: PaperSize = PaperSize.A4,
    defaultTemplate: PaperTemplate = PaperTemplate.GRID_5MM,
    defaultBgColor: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    onDismiss: () -> Unit,
    onCreate: (
        title: String,
        size: PaperSize,
        orientation: PaperOrientation,
        template: PaperTemplate,
        bgColor: PaperBackgroundColor,
        folderName: String,
        coverTemplate: String?
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedSize by remember { mutableStateOf(defaultSize) }
    var selectedOrientation by remember { mutableStateOf(PaperOrientation.PORTRAIT) }
    var selectedTemplate by remember { mutableStateOf(defaultTemplate) }
    var selectedBgColor by remember { mutableStateOf(defaultBgColor) }
    var selectedFolder by remember { mutableStateOf(initialFolder) }
    var hasCover by remember { mutableStateOf(true) }
    var selectedCover by remember { mutableStateOf(CoverTemplate.KRAFT_BLUE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新規ノート作成") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("ノート名") },
                    placeholder = { Text("例: 講義メモ、アイデア帳") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Live cover + paper preview side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasCover) {
                        Box(
                            modifier = Modifier
                                .height(104.dp)
                                .aspectRatio(0.76f)
                        ) {
                            NotebookCoverPreview(
                                cover = selectedCover,
                                title = title.ifBlank { "My Notebook" },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    val (w, h) = selectedSize.dimensionsFor(selectedOrientation)
                    val ratio = (w / h).coerceIn(0.6f, 1.5f)
                    Box(
                        modifier = Modifier
                            .height(104.dp)
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                    ) {
                        PaperMiniPreview(
                            template = selectedTemplate,
                            bgColor = selectedBgColor,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Cover ON/OFF toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("表紙を付ける", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "OFFにすると1ページ目の用紙を表示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = hasCover, onCheckedChange = { hasCover = it })
                }

                if (hasCover) {
                    Text("表紙テンプレート", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CoverTemplate.entries.forEach { cover ->
                            val isSel = selectedCover == cover
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { selectedCover = cover }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 74.dp)
                                        .clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 8.dp, bottomEnd = 8.dp))
                                        .border(
                                            width = if (isSel) 2.5.dp else 1.dp,
                                            color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                                        )
                                ) {
                                    NotebookCoverPreview(cover = cover, title = "", modifier = Modifier.fillMaxSize())
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    cover.labelJa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (availableFolders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("保存先フォルダ", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedFolder.isEmpty(),
                                onClick = { selectedFolder = "" },
                                label = { Text("なし") }
                            )
                            availableFolders.forEach { folder ->
                                FilterChip(
                                    selected = selectedFolder == folder,
                                    onClick = { selectedFolder = folder },
                                    label = { Text(folder) }
                                )
                            }
                        }
                    }
                }

                Text("用紙サイズ", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PaperSize.entries.forEach { size ->
                        FilterChip(
                            selected = selectedSize == size,
                            onClick = { selectedSize = size },
                            label = { Text(size.labelJa) }
                        )
                    }
                }
                Text(
                    text = "${selectedSize.labelJa} (${selectedSize.dimensionsLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("用紙の向き", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperOrientation.entries.forEach { ori ->
                        FilterChip(
                            selected = selectedOrientation == ori,
                            onClick = { selectedOrientation = ori },
                            label = { Text(ori.labelJa) }
                        )
                    }
                }

                Text("テンプレート", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PaperTemplate.entries.forEach { tmpl ->
                        FilterChip(
                            selected = selectedTemplate == tmpl,
                            onClick = { selectedTemplate = tmpl },
                            label = { Text(tmpl.labelJa) }
                        )
                    }
                }

                Text("用紙カラー", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperBackgroundColor.entries.forEach { bg ->
                        val isSel = selectedBgColor == bg
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { selectedBgColor = bg }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(bg.argb))
                                    .border(
                                        width = if (isSel) 2.5.dp else 1.dp,
                                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(bg.labelJa, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        title,
                        selectedSize,
                        selectedOrientation,
                        selectedTemplate,
                        selectedBgColor,
                        selectedFolder,
                        if (hasCover) selectedCover.name else null
                    )
                }
            ) {
                Text("作成")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )
}

@Composable
fun NotebookCoverPreview(
    cover: CoverTemplate,
    title: String = "",
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(cover.baseArgb))
    ) {
        // Left spine band
        Box(
            modifier = Modifier
                .fillMaxWidth(0.16f)
                .fillMaxSize()
                .background(Color(cover.spineArgb))
        )
        // Subtle decorative lines in bottom-right
        Canvas(modifier = Modifier.fillMaxSize()) {
            val accent = Color(cover.accentArgb).copy(alpha = 0.55f)
            val lineW = size.width * 0.22f
            val rightX = size.width - size.width * 0.12f
            val baseY = size.height - size.height * 0.12f
            for (i in 0..2) {
                val y = baseY - i * (size.height * 0.045f)
                drawLine(accent, Offset(rightX - lineW, y), Offset(rightX, y), strokeWidth = 2.2f)
            }
        }
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (cover.isDark) Color(0xFFF8FAFC) else Color(0xFF1E293B),
                maxLines = 3,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 14.dp, end = 24.dp)
            )
        }
    }
}

@Composable
fun PaperMiniPreview(
    template: PaperTemplate,
    bgColor: PaperBackgroundColor,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(Color(bgColor.argb))
        val lineColor = Color(bgColor.lineColorArgb)
        val accentColor = Color(bgColor.accentLineColorArgb)
        val w = size.width
        val h = size.height

        when (template) {
            PaperTemplate.BLANK -> Unit
            PaperTemplate.GRID_5MM, PaperTemplate.GRID_10MM -> {
                val step = if (template == PaperTemplate.GRID_5MM) w / 9f else w / 5f
                var x = step
                while (x < w) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    x += step
                }
                var y = step
                while (y < h) {
                    drawLine(lineColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    y += step
                }
            }
            PaperTemplate.RULED_6MM, PaperTemplate.RULED_7MM, PaperTemplate.RULED_8MM -> {
                val step = when (template) {
                    PaperTemplate.RULED_6MM -> h / 11f
                    PaperTemplate.RULED_7MM -> h / 9f
                    else -> h / 7f
                }
                var y = step * 1.5f
                while (y < h - 4f) {
                    drawLine(lineColor, Offset(6f, y), Offset(w - 6f, y), strokeWidth = 1f)
                    y += step
                }
                drawLine(accentColor, Offset(w * 0.18f, 0f), Offset(w * 0.18f, h), strokeWidth = 1.2f)
            }
            PaperTemplate.DOTTED_5MM -> {
                val step = w / 8f
                var y = step
                while (y < h) {
                    var x = step
                    while (x < w) {
                        drawCircle(lineColor, radius = 1.5f, center = Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            PaperTemplate.CORNELL -> {
                val headerY = h * 0.18f
                val footerY = h * 0.80f
                val cueX = w * 0.30f
                drawLine(accentColor, Offset(4f, headerY), Offset(w - 4f, headerY), strokeWidth = 1.4f)
                drawLine(accentColor, Offset(4f, footerY), Offset(w - 4f, footerY), strokeWidth = 1.4f)
                drawLine(accentColor, Offset(cueX, headerY), Offset(cueX, footerY), strokeWidth = 1.4f)
                var y = headerY + h / 10f
                while (y < footerY) {
                    drawLine(lineColor, Offset(cueX + 4f, y), Offset(w - 4f, y), strokeWidth = 1f)
                    y += h / 10f
                }
            }
            PaperTemplate.TODO_LIST -> {
                val step = h / 8f
                var y = step * 1.4f
                while (y < h - 4f) {
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(6f, y - 5f),
                        size = Size(5f, 5f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
                    )
                    drawLine(lineColor, Offset(14f, y), Offset(w - 6f, y), strokeWidth = 1f)
                    y += step
                }
            }
            PaperTemplate.MUSIC_STAFF -> {
                val staffCount = 4
                val groupH = h / (staffCount + 1)
                for (g in 0 until staffCount) {
                    val baseY = groupH * (g + 0.7f)
                    for (i in 0 until 5) {
                        val ly = baseY + i * 2.6f
                        drawLine(lineColor, Offset(6f, ly), Offset(w - 6f, ly), strokeWidth = 0.8f)
                    }
                }
            }
            PaperTemplate.GENKOU -> {
                val cols = 6
                val colW = (w - 12f) / cols
                for (c in 0 until cols) {
                    val x = 6f + c * colW
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(x, 6f),
                        size = Size(colW * 0.72f, h - 12f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8f)
                    )
                }
            }
        }
    }
}

/**
 * Full-content page thumbnail rendering:
 * - Paper template background
 * - PDF page content (asynchronously loaded & cached)
 * - Pasted images at exact scaled bounds
 * - Mask tapes & subtle text blocks
 * - Handwritten strokes
 */
@Composable
fun PageStrokeThumbnail(
    notebookId: String = "",
    page: com.usefulnote.app.model.PageData,
    imageProvider: ((String, String) -> Bitmap?)? = null,
    pdfThumbnailLoader: (suspend (String, String, Int) -> Bitmap?)? = null,
    modifier: Modifier = Modifier
) {
    var pdfBitmap by remember(notebookId, page.pdfFileName, page.pdfPageIndex) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(notebookId, page.pdfFileName, page.pdfPageIndex, pdfThumbnailLoader) {
        val pdfName = page.pdfFileName
        val pdfIdx = page.pdfPageIndex
        if (pdfName != null && pdfIdx != null && pdfThumbnailLoader != null && notebookId.isNotEmpty()) {
            pdfBitmap = pdfThumbnailLoader(notebookId, pdfName, pdfIdx)
        } else {
            pdfBitmap = null
        }
    }

    var loadedImages by remember(notebookId, page.images) {
        mutableStateOf<Map<String, Bitmap>>(emptyMap())
    }

    LaunchedEffect(notebookId, page.images, imageProvider) {
        if (imageProvider == null || notebookId.isEmpty() || page.images.isEmpty()) {
            loadedImages = emptyMap()
        } else {
            loadedImages = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                page.images.mapNotNull { img ->
                    imageProvider(notebookId, img.fileName)?.let { bmp -> img.id to bmp }
                }.toMap()
            }
        }
    }

    Box(modifier = modifier) {
        PaperMiniPreview(
            template = page.template,
            bgColor = page.backgroundColor,
            modifier = Modifier.fillMaxSize()
        )

        val currentPdf = pdfBitmap
        if (currentPdf != null) {
            Image(
                bitmap = currentPdf.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = page.rotationDeg.toFloat() }
            )
        }

        if (loadedImages.isNotEmpty() || page.strokes.isNotEmpty() || page.maskTapes.isNotEmpty() || page.textBoxes.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / page.widthPt.coerceAtLeast(1f)
                val sy = size.height / page.heightPt.coerceAtLeast(1f)
                val scale = minOf(sx, sy)
                val offX = (size.width - page.widthPt * scale) * 0.5f
                val offY = (size.height - page.heightPt * scale) * 0.5f

                // 1. Pasted images
                page.images.forEach { img ->
                    val bmp = loadedImages[img.id] ?: return@forEach
                    val b = img.bounds()
                    val dstX = (offX + b.left * scale).roundToInt()
                    val dstY = (offY + b.top * scale).roundToInt()
                    val dstW = (b.width * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (b.height * scale).roundToInt().coerceAtLeast(1)
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH)
                    )
                }

                // 2. Text boxes (compact visual bars)
                page.textBoxes.forEach { tb ->
                    val tx = offX + tb.x * scale
                    val ty = offY + tb.y * scale
                    val tw = (tb.text.length.coerceIn(3, 18) * tb.fontSizePt * 0.55f * scale).coerceAtLeast(8f)
                    val th = (tb.fontSizePt * 0.85f * scale).coerceIn(2f, 10f)
                    drawRect(
                        color = Color(tb.colorArgb).copy(alpha = 0.55f),
                        topLeft = Offset(tx, ty),
                        size = Size(tw.coerceAtMost(size.width - tx), th)
                    )
                }

                // 3. Handwritten strokes (up to 160 strokes smoothly)
                if (page.strokes.isNotEmpty()) {
                    val step = (page.strokes.size / 160).coerceAtLeast(1)
                    var idx = 0
                    while (idx < page.strokes.size) {
                        val stroke = page.strokes[idx]
                        idx += step
                        val pts = stroke.points
                        if (pts.size < 2) continue
                        val path = androidx.compose.ui.graphics.Path()
                        path.moveTo(offX + pts[0].x * scale, offY + pts[0].y * scale)
                        val ptStep = (pts.size / 36).coerceAtLeast(1)
                        var pi = ptStep
                        while (pi < pts.size) {
                            path.lineTo(offX + pts[pi].x * scale, offY + pts[pi].y * scale)
                            pi += ptStep
                        }
                        path.lineTo(offX + pts.last().x * scale, offY + pts.last().y * scale)
                        drawPath(
                            path = path,
                            color = Color(stroke.colorArgb).copy(alpha = stroke.alpha.coerceIn(0.2f, 1f)),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = (stroke.baseWidth * scale).coerceIn(1.0f, 8f),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                join = androidx.compose.ui.graphics.StrokeJoin.Round
                            )
                        )
                    }
                }

                // 4. Study mask tapes
                page.maskTapes.forEach { tape ->
                    val tb = tape.bounds()
                    val alpha = if (tape.isRevealed) 0.2f else 0.85f
                    drawRect(
                        color = Color(tape.colorArgb).copy(alpha = alpha),
                        topLeft = Offset(offX + tb.left * scale, offY + tb.top * scale),
                        size = Size(
                            (tb.width * scale).coerceAtLeast(2f),
                            (tb.height * scale).coerceAtLeast(2f)
                        )
                    )
                }
            }
        }
    }
}
