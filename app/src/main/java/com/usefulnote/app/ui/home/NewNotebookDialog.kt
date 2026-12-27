package com.usefulnote.app.ui.home

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewNotebookDialog(
    onDismiss: () -> Unit,
    onCreate: (
        title: String,
        size: PaperSize,
        orientation: PaperOrientation,
        template: PaperTemplate,
        bgColor: PaperBackgroundColor
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedSize by remember { mutableStateOf(PaperSize.A4) }
    var selectedOrientation by remember { mutableStateOf(PaperOrientation.PORTRAIT) }
    var selectedTemplate by remember { mutableStateOf(PaperTemplate.GRID_5MM) }
    var selectedBgColor by remember { mutableStateOf(PaperBackgroundColor.WHITE) }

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

                // Live paper preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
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
                    onCreate(title, selectedSize, selectedOrientation, selectedTemplate, selectedBgColor)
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
        }
    }
}

/**
 * Lightweight Compose thumbnail rendering the paper template plus a scaled-down preview
 * of actual handwritten strokes on the page, used in HomeScreen & PageManagerSheet.
 */
@Composable
fun PageStrokeThumbnail(
    page: com.usefulnote.app.model.PageData,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        PaperMiniPreview(
            template = page.template,
            bgColor = page.backgroundColor,
            modifier = Modifier.fillMaxSize()
        )
        if (page.strokes.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / page.widthPt.coerceAtLeast(1f)
                val sy = size.height / page.heightPt.coerceAtLeast(1f)
                val scale = minOf(sx, sy)
                val offX = (size.width - page.widthPt * scale) * 0.5f
                val offY = (size.height - page.heightPt * scale) * 0.5f

                // Render up to 160 strokes smoothly for crisp instant grid thumbnails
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
        }
    }
}
