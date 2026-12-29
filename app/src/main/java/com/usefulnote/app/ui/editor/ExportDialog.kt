package com.usefulnote.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.usefulnote.app.data.ExportAction
import com.usefulnote.app.data.ExportFormat
import com.usefulnote.app.data.ExportScope

@Composable
fun ExportDialog(
    hasLassoSelection: Boolean,
    selectedPageCount: Int = 0,
    initialScope: ExportScope = ExportScope.CURRENT_PAGE,
    initialFormat: ExportFormat = ExportFormat.PDF,
    pageCount: Int,
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onExecuteExport: (ExportFormat, ExportScope, ExportAction, Boolean, Boolean, Boolean) -> Unit
) {
    var format by remember { mutableStateOf(initialFormat) }
    var scope by remember { mutableStateOf(initialScope) }
    var includePaperBg by remember { mutableStateOf(true) }
    var includeAnnotations by remember { mutableStateOf(true) }
    var packAsZip by remember { mutableStateOf(false) }

    val isMultiImage = format != ExportFormat.PDF &&
        ((scope == ExportScope.ALL_PAGES && pageCount > 1) ||
            (scope == ExportScope.SELECTED_PAGES && selectedPageCount > 1))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("書き出し・スクショ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("形式", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        val enabled = !(scope == ExportScope.LASSO_SELECTION && fmt == ExportFormat.PDF)
                        FilterChip(
                            selected = format == fmt,
                            enabled = enabled,
                            onClick = { format = fmt },
                            label = { Text(fmt.labelJa) }
                        )
                    }
                }

                Text("対象範囲", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = scope == ExportScope.CURRENT_PAGE,
                            onClick = { scope = ExportScope.CURRENT_PAGE },
                            label = { Text("現在のページ") }
                        )
                        if (pageCount > 1) {
                            FilterChip(
                                selected = scope == ExportScope.ALL_PAGES,
                                onClick = { scope = ExportScope.ALL_PAGES },
                                label = { Text("全${pageCount}ページ") }
                            )
                        }
                    }
                    if (selectedPageCount > 0) {
                        FilterChip(
                            selected = scope == ExportScope.SELECTED_PAGES,
                            onClick = { scope = ExportScope.SELECTED_PAGES },
                            label = { Text("選択中の${selectedPageCount}ページ") }
                        )
                    }
                    if (hasLassoSelection) {
                        FilterChip(
                            selected = scope == ExportScope.LASSO_SELECTION,
                            onClick = {
                                scope = ExportScope.LASSO_SELECTION
                                if (format == ExportFormat.PDF) format = ExportFormat.JPEG
                            },
                            label = { Text("投げ縄選択範囲をスクショ") }
                        )
                    }
                }

                if (isMultiImage) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("まとめて ZIP で出力", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (packAsZip) "ON: 全画像を1つのZIPにまとめる" else "OFF: ページごとに個別画像で出力",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = packAsZip, onCheckedChange = { packAsZip = it })
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("罫線・方眼・用紙背景を含める", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (includePaperBg) "ON: 罫線・方眼・用紙色を出力" else "OFF: 白紙背景にして出力",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = includePaperBg, onCheckedChange = { includePaperBg = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("手書き注釈・貼付画像等を含める", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (includeAnnotations) "ON: 手書き・画像・テキストを含める" else "OFF: 元のPDF・用紙のみ出力",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = includeAnnotations, onCheckedChange = { includeAnnotations = it })
                }

                Text("出力方法", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onExecuteExport(format, scope, ExportAction.DOWNLOAD, includePaperBg, includeAnnotations, packAsZip) },
                        enabled = !isExporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isMultiImage && packAsZip) "ZIP をダウンロード保存" else "ダウンロード保存")
                    }
                    FilledTonalButton(
                        onClick = { onExecuteExport(format, scope, ExportAction.COPY, includePaperBg, includeAnnotations, packAsZip) },
                        enabled = !isExporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("クリップボードにコピー")
                    }
                    OutlinedButton(
                        onClick = { onExecuteExport(format, scope, ExportAction.SHARE, includePaperBg, includeAnnotations, packAsZip) },
                        enabled = !isExporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("他のアプリに共有")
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
