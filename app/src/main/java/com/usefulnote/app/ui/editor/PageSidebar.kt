package com.usefulnote.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.ui.home.PageStrokeThumbnail

/**
 * Left-docked vertical Page List Sidebar:
 * - Tap any page thumbnail to jump immediately
 * - Long-press any page thumbnail to enter Multi-Select Mode
 * - Multi-select actions: Export selected pages, Copy (duplicate), Rotate 90°, Delete
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PageSidebar(
    notebook: Notebook,
    currentPageIndex: Int,
    imageProvider: (String) -> Bitmap?,
    pdfThumbnailLoader: (suspend (String, Int) -> Bitmap?)?,
    onSelectPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onOpenFullPageManager: () -> Unit,
    onExportSelectedPages: (Set<Int>) -> Unit,
    onDuplicateSelectedPages: (Set<Int>) -> Unit,
    onRotateSelectedPages: (Set<Int>) -> Unit,
    onDeleteSelectedPages: (Set<Int>) -> Unit,
    onClearCurrentPage: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIndices by remember(notebook.id) { mutableStateOf<Set<Int>>(emptySet()) }

    // Keep selectedIndices clamped to valid range if pages were deleted
    val validSelected = remember(selectedIndices, notebook.pages.size) {
        selectedIndices.filter { it in notebook.pages.indices }.toSet()
    }

    Surface(
        modifier = modifier
            .width(174.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (isSelectionMode) {
                    Text(
                        text = "${validSelected.size}件選択",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                selectedIndices = if (validSelected.size == notebook.pages.size) {
                                    emptySet()
                                } else {
                                    notebook.pages.indices.toSet()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (validSelected.size == notebook.pages.size) "解除" else "全選択",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedIndices = emptySet()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "選択終了", modifier = Modifier.size(16.dp))
                        }
                    }
                } else {
                    Text(
                        text = "ページ (${notebook.pages.size})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onAddPage, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "ページ追加", modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = onOpenFullPageManager, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.GridView, contentDescription = "一覧管理", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "閉じる", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!isSelectionMode) {
                Text(
                    text = "長押しで複数選択",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, bottom = 4.dp)
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

            // Vertical Page Thumbnail List (auto-scrolls to current page on open)
            val listState = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = currentPageIndex.coerceAtLeast(0)
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(notebook.pages, key = { _, p -> p.id }) { idx, page ->
                    val isCurrent = idx == currentPageIndex
                    val isSelected = idx in validSelected
                    val ratio = (page.widthPt / page.heightPt.coerceAtLeast(1f)).coerceIn(0.62f, 1.45f)

                    val borderColor = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isCurrent -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    }
                    val borderWidth = if (isSelected || isCurrent) 2.2.dp else 1.dp

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(8.dp))
                            .border(borderWidth, borderColor, RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) {
                                        val next = if (isSelected) validSelected - idx else validSelected + idx
                                        selectedIndices = next
                                        if (next.isEmpty()) isSelectionMode = false
                                    } else {
                                        onSelectPage(idx)
                                    }
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isSelectionMode = true
                                    selectedIndices = validSelected + idx
                                }
                            )
                    ) {
                        PageStrokeThumbnail(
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

                        // Selection tint overlay
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            )
                        }

                        // Page number badge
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
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }

                        // Bookmark indicator (when not in selection mode) or Selection checkbox
                        if (isSelectionMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                    )
                                    .border(
                                        1.5.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "選択済み",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        } else if (page.isBookmarked) {
                            Icon(
                                Icons.Default.Bookmark,
                                contentDescription = "しおり",
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }
            }

            // Bottom Action Bar
            if (isSelectionMode && validSelected.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SidebarActionIcon(
                            icon = Icons.Default.IosShare,
                            label = "書き出し",
                            onClick = { onExportSelectedPages(validSelected) }
                        )
                        SidebarActionIcon(
                            icon = Icons.Default.ContentCopy,
                            label = "コピー",
                            onClick = {
                                onDuplicateSelectedPages(validSelected)
                                isSelectionMode = false
                                selectedIndices = emptySet()
                            }
                        )
                        SidebarActionIcon(
                            icon = Icons.Default.Rotate90DegreesCw,
                            label = "回転",
                            onClick = { onRotateSelectedPages(validSelected) }
                        )
                        SidebarActionIcon(
                            icon = Icons.Default.Delete,
                            label = "削除",
                            enabled = validSelected.size < notebook.pages.size,
                            onClick = {
                                onDeleteSelectedPages(validSelected)
                                isSelectionMode = false
                                selectedIndices = emptySet()
                            }
                        )
                    }
                }
            } else {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                TextButton(
                    onClick = onClearCurrentPage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("このページをクリア", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun SidebarActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .padding(horizontal = 2.dp, vertical = 2.dp)
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(30.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}
