package com.usefulnote.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.usefulnote.app.engine.StrokeRenderer
import com.usefulnote.app.model.DefaultPalettes
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.StickerItem
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bottom sheet for browsing, placing, creating (text), and deleting Stickers
 * (supports both handwritten stroke stickers and horizontal/vertical text stickers).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StickerPickerSheet(
    stickers: List<StickerItem>,
    onDismiss: () -> Unit,
    onSelectSticker: (StickerItem) -> Unit,
    onCreateTextSticker: (name: String, text: String, fontSizePt: Float, colorArgb: Int, isVertical: Boolean, category: String) -> Unit,
    onDeleteSticker: (String) -> Unit
) {
    val categories = remember(stickers) {
        listOf("すべて") + stickers.map { it.category }.distinct()
    }
    var selectedCategory by remember { mutableStateOf("すべて") }
    var showCreateTextDialog by remember { mutableStateOf(false) }

    val filtered = remember(stickers, selectedCategory) {
        if (selectedCategory == "すべて") stickers else stickers.filter { it.category == selectedCategory }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("ステッカー", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "投げ縄で囲んだ手書き・テキストも登録できます",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { showCreateTextDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("テキスト作成", style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "ステッカーがありません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { sticker ->
                        StickerPreviewCard(
                            sticker = sticker,
                            onClick = {
                                onSelectSticker(sticker)
                                onDismiss()
                            },
                            onDelete = { onDeleteSticker(sticker.id) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateTextDialog) {
        var name by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }
        var fontSize by remember { mutableFloatStateOf(16f) }
        var colorArgb by remember { mutableIntStateOf(0xFFDC2626.toInt()) }
        var isVertical by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showCreateTextDialog = false },
            title = { Text("テキストステッカーを作成") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("ステッカー文字") },
                        placeholder = { Text("例: 重要! / 要復習") },
                        minLines = 1,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("名前（任意）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isVertical, onClick = { isVertical = false }, label = { Text("横書き") })
                        FilterChip(selected = isVertical, onClick = { isVertical = true }, label = { Text("縦書き") })
                    }
                    Text("文字サイズ: ${fontSize.roundToInt()} pt", style = MaterialTheme.typography.labelMedium)
                    Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 10f..32f)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DefaultPalettes.penColors.take(8).forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (colorArgb == argb) 2.5.dp else 1.dp,
                                        color = if (colorArgb == argb) MaterialTheme.colorScheme.primary else Color(0x44000000),
                                        shape = CircleShape
                                    )
                                    .clickable { colorArgb = argb }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateTextSticker(name, text, fontSize, colorArgb, isVertical, "マイステッカー")
                        showCreateTextDialog = false
                    },
                    enabled = text.isNotBlank()
                ) { Text("登録") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateTextDialog = false }) { Text("キャンセル") }
            }
        )
    }
}

@Composable
private fun StickerPreviewCard(
    sticker: StickerItem,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val previewBmp = remember(sticker.id, sticker.strokes, sticker.textBoxes) {
        renderStickerPreviewBitmap(sticker)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(8.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = sticker.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .padding(4.dp)
                    )
                }
                Text(
                    text = sticker.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "削除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private fun renderStickerPreviewBitmap(sticker: StickerItem): Bitmap {
    val wPt = sticker.widthPt.coerceAtLeast(24f)
    val hPt = sticker.heightPt.coerceAtLeast(24f)
    val scale = min(220f / max(wPt, hPt), 3.0f).coerceAtLeast(1.0f)
    val bmpW = ceil(wPt * scale).toInt().coerceIn(32, 256)
    val bmpH = ceil(hPt * scale).toInt().coerceIn(32, 256)
    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.TRANSPARENT)
    val canvas = Canvas(bmp)
    canvas.scale(scale, scale)
    val fakePage = PageData(
        widthPt = wPt,
        heightPt = hPt,
        template = PaperTemplate.BLANK,
        backgroundColor = PaperBackgroundColor.WHITE,
        strokes = sticker.strokes,
        textBoxes = sticker.textBoxes
    )
    StrokeRenderer.renderPage(
        canvas = canvas,
        page = fakePage,
        pdfBackground = null,
        imageProvider = { null },
        includePaperBackground = false
    )
    return bmp
}
