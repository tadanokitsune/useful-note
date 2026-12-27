package com.usefulnote.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.ui.home.PaperMiniPreview

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PageManagerSheet(
    notebook: Notebook,
    currentPageIndex: Int,
    imageProvider: (String) -> android.graphics.Bitmap? = { null },
    pdfThumbnailLoader: (suspend (String, Int) -> android.graphics.Bitmap?)? = null,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onInsertPageAfter: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onChangePageTemplate: (Int, PaperTemplate, PaperBackgroundColor) -> Unit
) {
    var templateEditPageIdx by remember { mutableIntStateOf(-1) }
    var showBookmarksOnly by remember { mutableStateOf(false) }

    val bookmarkedCount = remember(notebook.pages) { notebook.pages.count { it.isBookmarked } }
    val indexedPages = remember(notebook.pages, showBookmarksOnly) {
        notebook.pages.mapIndexed { idx, p -> idx to p }
            .filter { !showBookmarksOnly || it.second.isBookmarked }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ページ管理（${notebook.pages.size}ページ）", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { onInsertPageAfter(notebook.pages.lastIndex) }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("末尾に追加")
                }
            }

            Row(
                modifier = Modifier.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !showBookmarksOnly,
                    onClick = { showBookmarksOnly = false },
                    label = { Text("すべて (${notebook.pages.size})") }
                )
                FilterChip(
                    selected = showBookmarksOnly,
                    onClick = { showBookmarksOnly = true },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Bookmark,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = Color(0xFFD97706)
                        )
                    },
                    label = { Text("しおり ($bookmarkedCount)") }
                )
            }

            if (indexedPages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "しおりが付いたページはまだありません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(indexedPages, key = { _, pair -> pair.second.id }) { _, (idx, page) ->
                        val isCurrent = idx == currentPageIndex
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isCurrent) 2.dp else 1.dp,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onSelectPage(idx)
                                    onDismiss()
                                },
                            shape = RoundedCornerShape(10.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isCurrent) 4.dp else 1.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.76f)
                                        .clip(RoundedCornerShape(6.dp))
                                ) {
                                    com.usefulnote.app.ui.home.PageStrokeThumbnail(
                                        notebookId = notebook.id,
                                        page = page,
                                        imageProvider = { _, fileName -> imageProvider(fileName) },
                                        pdfThumbnailLoader = if (pdfThumbnailLoader != null) {
                                            { _, pdfName, pageIdx -> pdfThumbnailLoader(pdfName, pageIdx) }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = "P.${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (page.isBookmarked) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color(0xFFF59E0B),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Bookmark,
                                                    contentDescription = "しおり",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                if (page.bookmarkTitle.isNotBlank()) {
                                                    Text(
                                                        text = page.bookmarkTitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    } else if (page.pdfFileName != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                        ) {
                                            Text(
                                                text = "PDF",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onMovePage(idx, idx - 1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "前へ", modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    onClick = { onMovePage(idx, idx + 1) },
                                    enabled = idx < notebook.pages.lastIndex,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "後へ", modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    onClick = { onInsertPageAfter(idx) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "後ろに挿入", modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    onClick = { onDuplicatePage(idx) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "複製", modifier = Modifier.size(15.dp))
                                }
                                if (page.pdfFileName == null) {
                                    IconButton(
                                        onClick = { templateEditPageIdx = idx },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(Icons.Default.GridOn, contentDescription = "用紙変更", modifier = Modifier.size(15.dp))
                                    }
                                }
                                IconButton(
                                    onClick = { onDeletePage(idx) },
                                    enabled = notebook.pages.size > 1,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "削除", modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    if (templateEditPageIdx in notebook.pages.indices) {
        val targetPage = notebook.pages[templateEditPageIdx]
        var tmpl by remember(templateEditPageIdx) { mutableStateOf(targetPage.template) }
        var bg by remember(templateEditPageIdx) { mutableStateOf(targetPage.backgroundColor) }

        AlertDialog(
            onDismissRequest = { templateEditPageIdx = -1 },
            title = { Text("P.${templateEditPageIdx + 1} の用紙を変更") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("テンプレート", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaperTemplate.entries.forEach { t ->
                            FilterChip(
                                selected = tmpl == t,
                                onClick = { tmpl = t },
                                label = { Text(t.labelJa) }
                            )
                        }
                    }
                    Text("用紙カラー", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PaperBackgroundColor.entries.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(c.argb))
                                    .border(
                                        width = if (bg == c) 2.5.dp else 1.dp,
                                        color = if (bg == c) MaterialTheme.colorScheme.primary else Color(0x44000000),
                                        shape = CircleShape
                                    )
                                    .clickable { bg = c }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onChangePageTemplate(templateEditPageIdx, tmpl, bg)
                    templateEditPageIdx = -1
                }) { Text("適用") }
            },
            dismissButton = {
                TextButton(onClick = { templateEditPageIdx = -1 }) { Text("キャンセル") }
            }
        )
    }
}
