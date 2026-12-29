package com.usefulnote.app.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.usefulnote.app.data.ExportAction
import com.usefulnote.app.data.ExportFormat
import com.usefulnote.app.data.ExportScope

enum class PresentationMirrorMode(
    val titleJa: String,
    val subtitleJa: String,
    val icon: ImageVector
) {
    FULL_SCREEN(
        "画面全体をミラーリング",
        "聴衆に講演者が見ている画面がそのまま表示されます",
        Icons.Default.ScreenShare
    ),
    PRESENTER_PAGE(
        "講演者が見るページをミラーリング",
        "聴衆にはツールバー等の不要なUIは表示されません",
        Icons.Default.WebAsset
    ),
    FULL_PAGE(
        "ページ全体をミラーリング",
        "聴衆には不要なUIや拡大/縮小は表示されません",
        Icons.Default.Slideshow
    )
}

@Composable
fun ExportDialog(
    notebookTitle: String,
    currentPageNumber: Int,
    hasLassoSelection: Boolean,
    selectedPageCount: Int = 0,
    initialScope: ExportScope = ExportScope.CURRENT_PAGE,
    initialFormat: ExportFormat = ExportFormat.PDF,
    startInDetailStep: Boolean = false,
    pageCount: Int,
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onExecuteExport: (
        format: ExportFormat,
        scope: ExportScope,
        action: ExportAction,
        includePaperBg: Boolean,
        includeAnnotations: Boolean,
        packAsZip: Boolean,
        customFileName: String,
        pdfFlattened: Boolean,
        includeSearchableOcr: Boolean
    ) -> Unit
) {
    var step by remember { mutableStateOf(if (startInDetailStep || selectedPageCount > 0 || initialScope == ExportScope.LASSO_SELECTION) 2 else 1) }
    var format by remember { mutableStateOf(initialFormat) }
    var scope by remember { mutableStateOf(initialScope) }
    var fileName by remember {
        mutableStateOf(
            if (initialScope == ExportScope.CURRENT_PAGE) "${notebookTitle}_P$currentPageNumber" else notebookTitle
        )
    }
    var showOptions by remember { mutableStateOf(true) }
    var includePaperBg by remember { mutableStateOf(true) }
    var includeAnnotations by remember { mutableStateOf(true) }
    var pdfFlattened by remember { mutableStateOf(true) }
    var includeSearchableOcr by remember { mutableStateOf(true) }
    var packAsZip by remember { mutableStateOf(false) }

    val isPdf = format == ExportFormat.PDF
    val isMultiImage = !isPdf &&
        ((scope == ExportScope.ALL_PAGES && pageCount > 1) ||
            (scope == ExportScope.SELECTED_PAGES && selectedPageCount > 1))

    if (step == 1) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("書き出す", fontWeight = FontWeight.Bold) },
            text = {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ExportMenuRow(
                            icon = Icons.Default.Description,
                            label = "このページを書き出す",
                            onClick = {
                                scope = ExportScope.CURRENT_PAGE
                                fileName = "${notebookTitle}_P$currentPageNumber"
                                step = 2
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 52.dp))
                        ExportMenuRow(
                            icon = Icons.Default.MenuBook,
                            label = "すべてを書き出す",
                            onClick = {
                                scope = ExportScope.ALL_PAGES
                                fileName = notebookTitle
                                step = 2
                            }
                        )
                        if (hasLassoSelection) {
                            HorizontalDivider(modifier = Modifier.padding(start = 52.dp))
                            ExportMenuRow(
                                icon = Icons.Default.Image,
                                label = "投げ縄選択範囲を書き出す",
                                onClick = {
                                    scope = ExportScope.LASSO_SELECTION
                                    if (format == ExportFormat.PDF) format = ExportFormat.PNG
                                    fileName = "${notebookTitle}_clip"
                                    step = 2
                                }
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(start = 52.dp))
                        ExportMenuRow(
                            icon = Icons.Default.Print,
                            label = "プリント",
                            onClick = {
                                onExecuteExport(
                                    ExportFormat.PDF,
                                    ExportScope.ALL_PAGES,
                                    ExportAction.PRINT,
                                    includePaperBg,
                                    includeAnnotations,
                                    false,
                                    notebookTitle,
                                    false,
                                    false
                                )
                            }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("閉じる") }
            }
        )
        return
    }

    val pdfAccent = Color(0xFFC83E2B)
    val imgAccent = MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!startInDetailStep && selectedPageCount == 0 && initialScope != ExportScope.LASSO_SELECTION) {
                    IconButton(onClick = { step = 1 }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "戻る")
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    when (scope) {
                        ExportScope.CURRENT_PAGE -> "このページを書き出す"
                        ExportScope.ALL_PAGES -> "すべてを書き出す"
                        ExportScope.SELECTED_PAGES -> "選択した${selectedPageCount}ページを書き出す"
                        ExportScope.LASSO_SELECTION -> "投げ縄選択範囲を書き出す"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Format cards (PDF / Image)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val pdfEnabled = scope != ExportScope.LASSO_SELECTION
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = pdfEnabled) { format = ExportFormat.PDF },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isPdf) pdfAccent.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = if (isPdf) 1.8.dp else 1.dp,
                            color = if (isPdf) pdfAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isPdf) pdfAccent else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (pdfFlattened) "フラット化済み" else "ベクター（編集可）",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPdf) pdfAccent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Icon(
                                    Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = if (isPdf) pdfAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (isPdf) format = ExportFormat.PNG
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (!isPdf) imgAccent.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = if (!isPdf) 1.8.dp else 1.dp,
                            color = if (!isPdf) imgAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "イメージ",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (!isPdf) imgAccent else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (format == ExportFormat.JPEG) "JPEG" else "PNG",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!isPdf) imgAccent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Icon(
                                    Icons.Default.Image,
                                    contentDescription = null,
                                    tint = if (!isPdf) imgAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = when {
                        isPdf && pdfFlattened -> "ページ内容を1つのレイヤーとして固定し、他のビューアでも崩れにくく保存します。"
                        isPdf -> "手書きやテキストをベクターデータとして保持したまま高精細PDFとして保存します。"
                        else -> "高画質な画像ファイル（PNG / JPEG）として書き出します。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                // Collapsible options toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showOptions = !showOptions }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (showOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (showOptions) "オプションを隠す" else "オプションを表示",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (showOptions) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("ファイル名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("ページ背景を含める", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = includePaperBg, onCheckedChange = { includePaperBg = it })
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("注釈を含める", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = includeAnnotations, onCheckedChange = { includeAnnotations = it })
                            }
                            if (isPdf) {
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { pdfFlattened = !pdfFlattened }
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("PDFデータフォーマット", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (pdfFlattened) "フラット化済み" else "ベクター（編集可）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("手書き認識をオンにする", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = includeSearchableOcr, onCheckedChange = { includeSearchableOcr = it })
                                }
                            } else {
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("画像形式", style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(
                                            selected = format == ExportFormat.PNG,
                                            onClick = { format = ExportFormat.PNG },
                                            label = { Text("PNG") }
                                        )
                                        FilterChip(
                                            selected = format == ExportFormat.JPEG,
                                            onClick = { format = ExportFormat.JPEG },
                                            label = { Text("JPEG") }
                                        )
                                    }
                                }
                                if (isMultiImage) {
                                    HorizontalDivider()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("まとめて ZIP で出力", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = packAsZip, onCheckedChange = { packAsZip = it })
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            onExecuteExport(
                                format, scope, ExportAction.DOWNLOAD,
                                includePaperBg, includeAnnotations, packAsZip,
                                fileName, pdfFlattened, includeSearchableOcr
                            )
                        },
                        enabled = !isExporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isMultiImage && packAsZip) "ZIP をダウンロード保存" else "ダウンロード保存")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onExecuteExport(
                                    format, scope, ExportAction.COPY,
                                    includePaperBg, includeAnnotations, packAsZip,
                                    fileName, pdfFlattened, includeSearchableOcr
                                )
                            },
                            enabled = !isExporting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("コピー")
                        }
                        OutlinedButton(
                            onClick = {
                                onExecuteExport(
                                    format, scope, ExportAction.SHARE,
                                    includePaperBg, includeAnnotations, packAsZip,
                                    fileName, pdfFlattened, includeSearchableOcr
                                )
                            },
                            enabled = !isExporting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("共有")
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}

@Composable
private fun ExportMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun PresentationMirrorDialog(
    currentMode: PresentationMirrorMode,
    isPresenting: Boolean,
    onSelectMode: (PresentationMirrorMode) -> Unit,
    onTogglePresentation: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("プレゼンテーションモード", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        PresentationMirrorMode.entries.forEachIndexed { idx, mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectMode(mode) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(mode.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        mode.titleJa,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        mode.subtitleJa,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (currentMode == mode) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (idx < PresentationMirrorMode.entries.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(start = 48.dp))
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        onTogglePresentation()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (isPresenting) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text(if (isPresenting) "プレゼンテーションを終了" else "プレゼンテーションを開始")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}
