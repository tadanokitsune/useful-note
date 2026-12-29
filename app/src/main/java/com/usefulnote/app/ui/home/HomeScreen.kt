package com.usefulnote.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    notebooks: List<Notebook>,
    preferences: AppPreferences,
    isCloudSyncing: Boolean,
    statusBanner: String?,
    imageProvider: (String, String) -> Bitmap?,
    pdfThumbnailLoader: suspend (String, String, Int) -> Bitmap?,
    onOpenNotebook: (Notebook, Int) -> Unit,
    onCreateNotebook: (String, PaperSize, PaperOrientation, PaperTemplate, PaperBackgroundColor, String, String?, android.net.Uri?) -> Unit,
    onSetNotebookCover: (String, String?, android.net.Uri?) -> Unit = { _, _, _ -> },
    onImportPdfClick: () -> Unit,
    onRenameNotebook: (String, String) -> Unit,
    onTogglePinNotebook: (String) -> Unit,
    onSetNotebookFolder: (String, String) -> Unit,
    onAddFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onSetFolderColor: (String, Int) -> Unit = { _, _ -> },
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onSelectHomeItemSize: (com.usefulnote.app.model.HomeItemSize) -> Unit = {},
    onDuplicateNotebook: (String) -> Unit = {},
    onDeleteNotebook: (String) -> Unit,
    onToggleDarkMode: () -> Unit,
    onSelectAppLanguage: (com.usefulnote.app.model.AppLanguage) -> Unit = {},
    onOpenGlobalSettings: (Int) -> Unit,
    onSyncCloudNow: () -> Unit,
    onExportBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    isRecognizingText: Boolean = false,
    ocrProgressLabel: String? = null,
    onRecognizeAllNotebooks: () -> Unit = {},
    onReorderNotebook: (String, String) -> Unit = { _, _ -> },
    onReorderFolder: (String, String) -> Unit = { _, _ -> },
    initialFolderFilter: String? = null,
    updateCheckResult: com.usefulnote.app.data.UpdateCheckResult? = null,
    isDownloadingUpdate: Boolean = false,
    updateDownloadProgress: Float = 0f,
    onDownloadAndInstallUpdate: () -> Unit = {}
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var showNewCardMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var deleteFolderTarget by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Notebook?>(null) }
    var folderTarget by remember { mutableStateOf<Notebook?>(null) }
    var coverTarget by remember { mutableStateOf<Notebook?>(null) }
    var deleteTarget by remember { mutableStateOf<Notebook?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Long-press drag reorder & drop-into-folder state
    val haptic = LocalHapticFeedback.current
    val itemBoundsMap = remember { mutableMapOf<String, Rect>() }
    var gridRootOrigin by remember { mutableStateOf(Offset.Zero) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var draggingLabel by remember { mutableStateOf("") }
    var dragFingerRootPos by remember { mutableStateOf(Offset.Zero) }
    var hoverDropKey by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(initialFolderFilter?.takeIf { it.isNotBlank() } ?: "ALL") } // "ALL" or folder name
    androidx.compose.runtime.LaunchedEffect(initialFolderFilter) {
        if (!initialFolderFilter.isNullOrBlank()) {
            selectedFilter = initialFolderFilter
        }
    }
    var sortMode by remember { mutableIntStateOf(0) } // 0=Date, 1=Name, 2=Type

    val allFolders = remember(notebooks, preferences.customFolders) {
        val ordered = preferences.customFolders.map { it.trim() }.filter { it.isNotBlank() }.distinct().toMutableList()
        notebooks.map { it.folderName.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
            .forEach { f -> if (f !in ordered) ordered.add(f) }
        ordered
    }

    val visibleFolders = remember(allFolders, notebooks, selectedFilter, searchQuery, sortMode) {
        if (selectedFilter != "ALL" || searchQuery.isNotBlank()) {
            emptyList()
        } else {
            val mapped = allFolders.map { fname ->
                val members = notebooks.filter { it.folderName == fname }
                val latest = members.maxOfOrNull { it.updatedAt } ?: 0L
                Triple(fname, members.size, latest)
            }
            when (sortMode) {
                1 -> mapped.sortedBy { it.first.lowercase() }
                else -> mapped
            }
        }
    }

    val contentMatchesByNbId = remember(notebooks, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            emptyMap()
        } else {
            buildMap {
                for (nb in notebooks) {
                    val match = findNotebookContentMatch(nb, q)
                    if (match != null) {
                        put(nb.id, match)
                    }
                }
            }
        }
    }

    val filteredNotebooks = remember(notebooks, preferences.notebookOrder, searchQuery, selectedFilter, sortMode, contentMatchesByNbId) {
        val q = searchQuery.trim()
        val base = notebooks.filter { nb ->
            if (q.isNotEmpty()) {
                nb.title.contains(q, ignoreCase = true) ||
                    nb.folderName.contains(q, ignoreCase = true) ||
                    contentMatchesByNbId.containsKey(nb.id)
            } else if (selectedFilter == "ALL") {
                // Root Unified Documents view: folders are cards, root shows unfiled notebooks
                nb.folderName.isBlank()
            } else {
                nb.folderName == selectedFilter
            }
        }
        val orderIdx = preferences.notebookOrder.withIndex().associate { it.value to it.index }
        when (sortMode) {
            1 -> base.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenBy { it.title.lowercase() })
            2 -> base.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenBy { if (it.isPdfNotebook) 1 else 0 }.thenByDescending { it.updatedAt })
            else -> base.sortedWith(
                compareByDescending<Notebook> { it.isPinned }
                    .thenBy { orderIdx[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { it.updatedAt }
            )
        }
    }

    val isCloudConnected = !preferences.cloudSync.folderUri.isNullOrBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("UfulNote", style = MaterialTheme.typography.titleLarge)
                        Text(
                            statusBanner ?: "スマホでもきれいに書けるノート",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onImportPdfClick) {
                        Icon(
                            Icons.Default.Upload,
                            contentDescription = com.usefulnote.app.ui.theme.tr("import_pdf")
                        )
                    }
                    IconButton(
                        onClick = {
                            if (isCloudConnected) onSyncCloudNow() else onOpenGlobalSettings(2)
                        },
                        enabled = !isCloudSyncing
                    ) {
                        if (isCloudSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                if (isCloudConnected) Icons.Default.CloudDone else Icons.Default.CloudSync,
                                contentDescription = "クラウド同期",
                                tint = if (isCloudConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    com.usefulnote.app.ui.theme.LanguagePickerButton(
                        currentLanguage = preferences.appLanguage,
                        onSelectLanguage = onSelectAppLanguage
                    )
                    IconButton(onClick = { onOpenGlobalSettings(0) }) {
                        Icon(Icons.Default.Settings, contentDescription = com.usefulnote.app.ui.theme.tr("settings"))
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(com.usefulnote.app.ui.theme.tr("add_folder")) },
                                leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showNewFolderDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(com.usefulnote.app.ui.theme.tr("dark_mode")) },
                                leadingIcon = {
                                    Icon(
                                        if (preferences.darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onToggleDarkMode()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(com.usefulnote.app.ui.theme.tr("backup")) },
                                leadingIcon = { Icon(Icons.Default.Backup, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onExportBackupClick()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(com.usefulnote.app.ui.theme.tr("restore")) },
                                leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onRestoreBackupClick()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("アプリ更新を確認") },
                                leadingIcon = { Icon(Icons.Default.CloudSync, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenGlobalSettings(3)
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Update available banner
            if (updateCheckResult?.hasUpdate == true || isDownloadingUpdate) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isDownloadingUpdate) {
                                    "更新をダウンロード中... ${(updateDownloadProgress * 100).toInt()}%"
                                } else {
                                    "新しいバージョン v${updateCheckResult?.latestVersionName} があります"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (!isDownloadingUpdate) {
                            Button(
                                onClick = onDownloadAndInstallUpdate,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("今すぐ更新", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            // Documents Title Bar + Date / Name / Type Segmented Control
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    if (selectedFilter != "ALL") {
                        IconButton(onClick = { selectedFilter = "ALL" }) {
                            Icon(
                                androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = com.usefulnote.app.ui.theme.tr("back")
                            )
                        }
                    }
                    Text(
                        text = if (selectedFilter == "ALL") com.usefulnote.app.ui.theme.tr("documents") else selectedFilter,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(
                            com.usefulnote.app.ui.theme.tr("sort_date"),
                            com.usefulnote.app.ui.theme.tr("sort_name"),
                            com.usefulnote.app.ui.theme.tr("sort_type")
                        ).forEachIndexed { idx, label ->
                            val isSel = sortMode == idx
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) MaterialTheme.colorScheme.surface else Color.Transparent,
                                shadowElevation = if (isSel) 1.dp else 0.dp,
                                modifier = Modifier.clickable { sortMode = idx }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Search bar
            if (notebooks.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(com.usefulnote.app.ui.theme.tr("search_placeholder")) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "クリア")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (isRecognizingText) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            ocrProgressLabel ?: "文字認識中...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            var renameFolderTarget by remember { mutableStateOf<String?>(null) }
            val homeMinCell = when (preferences.homeItemSize) {
                com.usefulnote.app.model.HomeItemSize.SMALL -> 104.dp
                com.usefulnote.app.model.HomeItemSize.MEDIUM -> 148.dp
                com.usefulnote.app.model.HomeItemSize.LARGE -> 212.dp
            }
            val homeGridGap = when (preferences.homeItemSize) {
                com.usefulnote.app.model.HomeItemSize.SMALL -> 10.dp
                com.usefulnote.app.model.HomeItemSize.MEDIUM -> 14.dp
                com.usefulnote.app.model.HomeItemSize.LARGE -> 18.dp
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.usefulnote.app.model.HomeItemSize.entries.forEach { sz ->
                    FilterChip(
                        selected = preferences.homeItemSize == sz,
                        onClick = { onSelectHomeItemSize(sz) },
                        label = { Text(sz.labelJa, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            if (renameFolderTarget != null) {
                val targetName = renameFolderTarget!!
                var folderRenameText by remember(targetName) { mutableStateOf(targetName) }
                AlertDialog(
                    onDismissRequest = { renameFolderTarget = null },
                    title = { Text("フォルダ名を変更") },
                    text = {
                        OutlinedTextField(
                            value = folderRenameText,
                            onValueChange = { folderRenameText = it },
                            singleLine = true,
                            label = { Text("フォルダ名") }
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            onRenameFolder(targetName, folderRenameText)
                            renameFolderTarget = null
                        }) { Text("保存") }
                    },
                    dismissButton = {
                        TextButton(onClick = { renameFolderTarget = null }) { Text("キャンセル") }
                    }
                )
            }

            // Unified Documents Grid: + New... card + Folders + Notebooks coexist (with long-press drag reorder & drop-into-folder)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        gridRootOrigin = Offset(b.left, b.top)
                    }
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = homeMinCell),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(homeGridGap),
                    verticalArrangement = Arrangement.spacedBy(homeGridGap + 4.dp)
                ) {
                    // 1. Blue Dashed "+ New..." Card with chooser dropdown
                    item(key = "__new_card__") {
                        Box {
                            HomeNewItemCard(
                                label = com.usefulnote.app.ui.theme.tr("new_ellipsis"),
                                onClick = { showNewCardMenu = true }
                            )
                            DropdownMenu(
                                expanded = showNewCardMenu,
                                onDismissRequest = { showNewCardMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(com.usefulnote.app.ui.theme.tr("new_note")) },
                                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                                    onClick = {
                                        showNewCardMenu = false
                                        showNewDialog = true
                                    }
                                )
                                if (selectedFilter == "ALL") {
                                    DropdownMenuItem(
                                        text = { Text(com.usefulnote.app.ui.theme.tr("add_folder")) },
                                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                        onClick = {
                                            showNewCardMenu = false
                                            showNewFolderDialog = true
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(com.usefulnote.app.ui.theme.tr("import_pdf")) },
                                    leadingIcon = { Icon(Icons.Default.Upload, contentDescription = null) },
                                    onClick = {
                                        showNewCardMenu = false
                                        onImportPdfClick()
                                    }
                                )
                            }
                        }
                    }

                    // 2. Customizable-Color 3D Folder Cards
                    items(visibleFolders, key = { "folder_${it.first}" }) { (fname, count, latestTs) ->
                        val dragKey = "folder:$fname"
                        val isDraggingThis = draggingKey == dragKey
                        val isDropHover = hoverDropKey == dragKey
                        val isNbOverFolder = isDropHover && (draggingKey?.startsWith("nb:") == true)
                        Box(
                            modifier = Modifier
                                .onGloballyPositioned { itemBoundsMap[dragKey] = it.boundsInRoot() }
                                .graphicsLayer {
                                    alpha = if (isDraggingThis) 0.45f else 1f
                                    scaleX = if (isDropHover) 1.04f else 1f
                                    scaleY = if (isDropHover) 1.04f else 1f
                                }
                                .then(
                                    if (isDropHover) {
                                        Modifier.border(
                                            2.5.dp,
                                            MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape(16.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .pointerInput(dragKey) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingKey = dragKey
                                            draggingLabel = fname
                                            val b = itemBoundsMap[dragKey]
                                            dragFingerRootPos = if (b != null) Offset(b.left + localOffset.x, b.top + localOffset.y) else localOffset
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragFingerRootPos += dragAmount
                                            hoverDropKey = itemBoundsMap.entries.firstOrNull { (k, rect) ->
                                                k != dragKey && k.startsWith("folder:") && rect.contains(dragFingerRootPos)
                                            }?.key
                                        },
                                        onDragEnd = {
                                            val target = hoverDropKey
                                            if (target != null && target.startsWith("folder:")) {
                                                onReorderFolder(fname, target.removePrefix("folder:"))
                                            }
                                            draggingKey = null
                                            hoverDropKey = null
                                        },
                                        onDragCancel = {
                                            draggingKey = null
                                            hoverDropKey = null
                                        }
                                    )
                                }
                        ) {
                            HomeFolderCard(
                                folderName = fname,
                                itemCount = count,
                                updatedAt = latestTs,
                                colorArgb = preferences.folderColors[fname],
                                onOpen = { selectedFilter = fname },
                                onRename = { renameFolderTarget = fname },
                                onSelectColor = { argb -> onSetFolderColor(fname, argb) },
                                onDelete = { deleteFolderTarget = fname }
                            )
                            if (isNbOverFolder) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 4.dp)
                                ) {
                                    Text(
                                        "フォルダへ移動",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3. Notebook Cards (Cover Template or 1st Page Preview)
                    items(filteredNotebooks, key = { it.id }) { nb ->
                        val matchInfo = contentMatchesByNbId[nb.id]
                        val dragKey = "nb:${nb.id}"
                        val isDraggingThis = draggingKey == dragKey
                        val isDropHover = hoverDropKey == dragKey
                        Box(
                            modifier = Modifier
                                .onGloballyPositioned { itemBoundsMap[dragKey] = it.boundsInRoot() }
                                .graphicsLayer {
                                    alpha = if (isDraggingThis) 0.45f else 1f
                                    scaleX = if (isDropHover) 1.03f else 1f
                                    scaleY = if (isDropHover) 1.03f else 1f
                                }
                                .then(
                                    if (isDropHover) {
                                        Modifier.border(
                                            2.5.dp,
                                            MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape(14.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .pointerInput(dragKey) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingKey = dragKey
                                            draggingLabel = nb.title
                                            val b = itemBoundsMap[dragKey]
                                            dragFingerRootPos = if (b != null) Offset(b.left + localOffset.x, b.top + localOffset.y) else localOffset
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragFingerRootPos += dragAmount
                                            hoverDropKey = itemBoundsMap.entries.firstOrNull { (k, rect) ->
                                                k != dragKey && rect.contains(dragFingerRootPos)
                                            }?.key
                                        },
                                        onDragEnd = {
                                            val target = hoverDropKey
                                            if (target != null) {
                                                if (target.startsWith("folder:")) {
                                                    onSetNotebookFolder(nb.id, target.removePrefix("folder:"))
                                                } else if (target.startsWith("nb:")) {
                                                    onReorderNotebook(nb.id, target.removePrefix("nb:"))
                                                }
                                            }
                                            draggingKey = null
                                            hoverDropKey = null
                                        },
                                        onDragCancel = {
                                            draggingKey = null
                                            hoverDropKey = null
                                        }
                                    )
                                }
                        ) {
                            NotebookCard(
                                notebook = nb,
                                matchedSnippet = matchInfo,
                                imageProvider = imageProvider,
                                pdfThumbnailLoader = pdfThumbnailLoader,
                                onClick = { onOpenNotebook(nb, matchInfo?.first ?: 0) },
                                onTogglePin = { onTogglePinNotebook(nb.id) },
                                onChangeCover = { coverTarget = nb },
                                onSetFolder = { folderTarget = nb },
                                onDuplicate = { onDuplicateNotebook(nb.id) },
                                onRename = { renameTarget = nb },
                                onDelete = { deleteTarget = nb }
                            )
                        }
                    }
                }

                // Floating drag indicator pill following the finger
                if (draggingKey != null) {
                    val relX = (dragFingerRootPos.x - gridRootOrigin.x - 60f).roundToInt().coerceAtLeast(8)
                    val relY = (dragFingerRootPos.y - gridRootOrigin.y - 44f).roundToInt().coerceAtLeast(8)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        shadowElevation = 8.dp,
                        modifier = Modifier.offset { IntOffset(relX, relY) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                if (draggingKey?.startsWith("folder:") == true) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                draggingLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        val activeFolder = if (selectedFilter != "ALL" && selectedFilter != "PINNED") selectedFilter else ""
        NewNotebookDialog(
            availableFolders = allFolders,
            initialFolder = activeFolder,
            defaultSize = preferences.defaultPaperSize,
            defaultTemplate = preferences.defaultPaperTemplate,
            defaultBgColor = preferences.defaultPaperBg,
            onDismiss = { showNewDialog = false },
            onCreate = { title, size, ori, tmpl, bg, folder, cover, coverUri ->
                showNewDialog = false
                onCreateNotebook(title, size, ori, tmpl, bg, folder, cover, coverUri)
            }
        )
    }

    coverTarget?.let { target ->
        val coverImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) {
                onSetNotebookCover(target.id, null, uri)
                coverTarget = null
            }
        }
        @OptIn(ExperimentalLayoutApi::class)
        AlertDialog(
            onDismissRequest = { coverTarget = null },
            title = { Text("表紙を変更") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    androidx.compose.material3.Button(
                        onClick = { coverImagePicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("自分の画像を表紙にする")
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            onSetNotebookCover(target.id, null, null)
                            coverTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("表紙なし（1ページ目を表示）")
                    }
                    Text("テンプレート表紙", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        com.usefulnote.app.model.CoverTemplate.entries.forEach { tmpl ->
                            val isSel = target.coverImageFileName == null && target.coverTemplate == tmpl.name
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(72.dp)
                                    .clickable {
                                        onSetNotebookCover(target.id, tmpl.name, null)
                                        coverTarget = null
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.76f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (isSel) 2.5.dp else 1.dp,
                                            color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                ) {
                                    NotebookCoverPreview(cover = tmpl, title = "", modifier = Modifier.fillMaxSize())
                                }
                                Text(tmpl.labelJa, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { coverTarget = null }) { Text("閉じる") }
            }
        )
    }

    if (showNewFolderDialog) {
        var newFolderName by remember { mutableStateOf("") }
        var selectedColor by remember { mutableStateOf(FOLDER_COLOR_OPTIONS.first().argb) }
        val previewPalette = remember(selectedColor) {
            FOLDER_COLOR_OPTIONS.firstOrNull { it.argb == selectedColor } ?: FOLDER_COLOR_OPTIONS.first()
        }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text(com.usefulnote.app.ui.theme.tr("add_folder")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier.size(width = 76.dp, height = 64.dp)
                        ) {
                            val w = size.width
                            val h = size.height
                            val tabH = h * 0.16f
                            drawRoundRect(
                                color = previewPalette.bottomColor,
                                topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                                size = androidx.compose.ui.geometry.Size(w * 0.44f, tabH * 1.8f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f)
                            )
                            drawRoundRect(
                                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(previewPalette.topColor, previewPalette.bottomColor)
                                ),
                                topLeft = androidx.compose.ui.geometry.Offset(0f, tabH * 0.85f),
                                size = androidx.compose.ui.geometry.Size(w, h - tabH * 0.85f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text(com.usefulnote.app.ui.theme.tr("folder")) },
                        placeholder = { Text("例: 数学、資格勉強、PDF資料") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = com.usefulnote.app.ui.theme.tr("change_folder_color"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FOLDER_COLOR_OPTIONS.forEach { opt ->
                            val isSel = opt.argb == selectedColor
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .border(
                                        width = if (isSel) 2.5.dp else 0.dp,
                                        color = if (isSel) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = androidx.compose.foundation.shape.CircleShape
                                    )
                                    .padding(if (isSel) 3.dp else 0.dp)
                                    .clickable { selectedColor = opt.argb }
                            ) {
                                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawCircle(opt.bottomColor)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddFolder(trimmed)
                            onSetFolderColor(trimmed, selectedColor)
                            selectedFilter = trimmed
                        }
                        showNewFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank()
                ) { Text(com.usefulnote.app.ui.theme.tr("create")) }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text(com.usefulnote.app.ui.theme.tr("cancel"))
                }
            }
        )
    }

    deleteFolderTarget?.let { targetFolder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text("フォルダを削除しますか？") },
            text = { Text("フォルダ「$targetFolder」を削除します（中のノート自体は削除されず「すべて」に残ります）。") },
            confirmButton = {
                Button(onClick = {
                    onDeleteFolder(targetFolder)
                    if (selectedFilter == targetFolder) selectedFilter = "ALL"
                    deleteFolderTarget = null
                }) { Text("削除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text("キャンセル") }
            }
        )
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("ノート名を変更") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameNotebook(target.id, text)
                    renameTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("キャンセル") }
            }
        )
    }

    folderTarget?.let { target ->
        var folderText by remember(target.id) { mutableStateOf(target.folderName) }
        AlertDialog(
            onDismissRequest = { folderTarget = null },
            title = { Text("フォルダを設定") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = folderText,
                        onValueChange = { folderText = it },
                        label = { Text("フォルダ名（空欄で解除）") },
                        placeholder = { Text("例: 数学、仕事、PDF資料") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (allFolders.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            allFolders.forEach { existing ->
                                FilterChip(
                                    selected = folderText == existing,
                                    onClick = { folderText = existing },
                                    label = { Text(existing) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSetNotebookFolder(target.id, folderText)
                    folderTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { folderTarget = null }) { Text("キャンセル") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("ノートを削除しますか？") },
            text = { Text("「${target.title}」は完全に削除されます。") },
            confirmButton = {
                Button(onClick = {
                    onDeleteNotebook(target.id)
                    deleteTarget = null
                }) { Text("削除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("キャンセル") }
            }
        )
    }
}

private fun findNotebookContentMatch(nb: Notebook, query: String): Pair<Int, String>? {
    if (query.isBlank()) return null
    nb.pages.forEachIndexed { idx, p ->
        if (p.isBookmarked && p.bookmarkTitle.contains(query, ignoreCase = true)) {
            return idx to "しおり: ${p.bookmarkTitle}"
        }
        p.textBoxes.forEach { tb ->
            if (tb.text.contains(query, ignoreCase = true)) {
                return idx to tb.text.replace('\n', ' ')
            }
        }
        if (p.recognizedText.isNotBlank()) {
            val pos = p.recognizedText.indexOf(query, ignoreCase = true)
            if (pos >= 0) {
                val flat = p.recognizedText.replace('\n', ' ')
                val start = (pos - 10).coerceAtLeast(0)
                val end = (pos + query.length + 18).coerceAtMost(flat.length)
                val prefix = if (start > 0) "…" else ""
                val suffix = if (end < flat.length) "…" else ""
                return idx to "$prefix${flat.substring(start, end)}$suffix"
            }
        }
    }
    return null
}

@Composable
private fun NotebookCard(
    notebook: Notebook,
    matchedSnippet: Pair<Int, String>? = null,
    imageProvider: (String, String) -> Bitmap?,
    pdfThumbnailLoader: suspend (String, String, Int) -> Bitmap?,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onChangeCover: () -> Unit,
    onSetFolder: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(notebook.updatedAt) {
        SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).format(Date(notebook.updatedAt))
    }
    val firstPage = notebook.pages.firstOrNull()
    val pageRatio = remember(firstPage?.widthPt, firstPage?.heightPt, notebook.defaultOrientation) {
        if (firstPage != null && firstPage.widthPt > 1f && firstPage.heightPt > 1f) {
            (firstPage.widthPt / firstPage.heightPt).coerceIn(0.58f, 1.55f)
        } else if (notebook.defaultOrientation == PaperOrientation.LANDSCAPE) {
            1.41f
        } else {
            0.72f
        }
    }
    val customCoverBmp = remember(notebook.id, notebook.coverImageFileName) {
        notebook.coverImageFileName?.takeIf { it.isNotBlank() }?.let { imageProvider(notebook.id, it) }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(pageRatio, matchHeightConstraintsFirst = pageRatio < 0.78f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                ) {
                    val cover = com.usefulnote.app.model.CoverTemplate.fromNameOrNull(notebook.coverTemplate)
                    if (customCoverBmp != null) {
                        Image(
                            bitmap = customCoverBmp.asImageBitmap(),
                            contentDescription = notebook.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (cover != null) {
                        NotebookCoverPreview(
                            cover = cover,
                            title = notebook.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (firstPage != null) {
                        PageStrokeThumbnail(
                            notebookId = notebook.id,
                            page = firstPage,
                            imageProvider = imageProvider,
                            pdfThumbnailLoader = pdfThumbnailLoader,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        PaperMiniPreview(
                            template = notebook.defaultTemplate,
                            bgColor = notebook.defaultBackgroundColor,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (customCoverBmp == null && cover == null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (notebook.isPdfNotebook) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = if (notebook.isPdfNotebook) "PDF" else notebook.defaultPaperSize.labelJa,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .clickable { onTogglePin() }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = if (notebook.isPinned) Icons.Default.Star else Icons.Outlined.StarOutline,
                                contentDescription = com.usefulnote.app.ui.theme.tr("pin"),
                                tint = if (notebook.isPinned) Color(0xFFF59E0B) else Color(0xFF475569),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (notebook.folderName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = "📁 ${notebook.folderName}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = "${notebook.pages.size}P",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = notebook.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateStr ・ ${if (notebook.isPdfNotebook) "PDF注釈" else notebook.defaultTemplate.labelJa}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (matchedSnippet != null) {
                        Spacer(Modifier.height(3.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "P.${matchedSnippet.first + 1}: ${matchedSnippet.second}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "メニュー", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("表紙を変更") },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onChangeCover()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (notebook.isPinned) "お気に入り解除" else "お気に入り登録") },
                            leadingIcon = {
                                Icon(
                                    if (notebook.isPinned) Icons.Outlined.StarOutline else Icons.Default.Star,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onTogglePin()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("フォルダを設定") },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onSetFolder()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("複製") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("名前変更") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("削除") },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeNewItemCard(
    label: String,
    onClick: () -> Unit
) {
    val accentBlue = Color(0xFF3B82F6)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 4f,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                )
                drawRoundRect(
                    color = accentBlue.copy(alpha = 0.05f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(28f, 28f)
                )
                drawRoundRect(
                    color = accentBlue,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(28f, 28f),
                    style = stroke
                )
            }
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = label,
                tint = accentBlue,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = accentBlue
        )
    }
}

private data class FolderColorOption(val argb: Int, val topColor: Color, val bottomColor: Color)

private val FOLDER_COLOR_OPTIONS = listOf(
    FolderColorOption(0xFF39B8F5.toInt(), Color(0xFF5FD0FF), Color(0xFF39B8F5)),
    FolderColorOption(0xFF3B82F6.toInt(), Color(0xFF60A5FA), Color(0xFF2563EB)),
    FolderColorOption(0xFF10B981.toInt(), Color(0xFF34D399), Color(0xFF059669)),
    FolderColorOption(0xFFF59E0B.toInt(), Color(0xFFFCD34D), Color(0xFFF59E0B)),
    FolderColorOption(0xFFF43F5E.toInt(), Color(0xFFFDA4AF), Color(0xFFFB7185)),
    FolderColorOption(0xFF8B5CF6.toInt(), Color(0xFFC4B5FD), Color(0xFF8B5CF6)),
    FolderColorOption(0xFFF97316.toInt(), Color(0xFFFDBA74), Color(0xFFF97316)),
    FolderColorOption(0xFF64748B.toInt(), Color(0xFF94A3B8), Color(0xFF64748B))
)

@Composable
private fun HomeFolderCard(
    folderName: String,
    itemCount: Int,
    updatedAt: Long,
    colorArgb: Int?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onSelectColor: (Int) -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val palette = remember(colorArgb) {
        FOLDER_COLOR_OPTIONS.firstOrNull { it.argb == colorArgb } ?: FOLDER_COLOR_OPTIONS.first()
    }
    val dateStr = remember(updatedAt) {
        if (updatedAt <= 0L) "$itemCount"
        else SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).format(Date(updatedAt))
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f),
            contentAlignment = Alignment.BottomCenter
        ) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.18f)
            ) {
                val w = size.width
                val h = size.height
                val tabH = h * 0.16f
                // Top folder tab
                drawRoundRect(
                    color = palette.bottomColor,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                    size = androidx.compose.ui.geometry.Size(w * 0.44f, tabH * 1.8f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f, 20f)
                )
                // Main folder body
                drawRoundRect(
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(palette.topColor, palette.bottomColor)
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, tabH * 0.85f),
                    size = androidx.compose.ui.geometry.Size(w, h - tabH * 0.85f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(26f, 26f)
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.16f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "$itemCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF2563EB),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = " ∨",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF2563EB)
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                Text(
                    text = com.usefulnote.app.ui.theme.tr("change_folder_color"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FOLDER_COLOR_OPTIONS.forEach { opt ->
                        val isSel = opt.argb == palette.argb
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .border(
                                    width = if (isSel) 2.dp else 0.dp,
                                    color = if (isSel) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = androidx.compose.foundation.shape.CircleShape
                                )
                                .clickable {
                                    onSelectColor(opt.argb)
                                    menuExpanded = false
                                }
                        ) {
                            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(opt.bottomColor)
                            }
                        }
                    }
                }
                DropdownMenuItem(
                    text = { Text("名前を変更") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text(com.usefulnote.app.ui.theme.tr("delete")) },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
        Text(
            text = dateStr,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

