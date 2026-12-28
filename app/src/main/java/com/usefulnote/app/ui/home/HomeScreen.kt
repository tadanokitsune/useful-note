package com.usefulnote.app.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.Bitmap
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
    onCreateNotebook: (String, PaperSize, PaperOrientation, PaperTemplate, PaperBackgroundColor, String) -> Unit,
    onImportPdfClick: () -> Unit,
    onRenameNotebook: (String, String) -> Unit,
    onTogglePinNotebook: (String) -> Unit,
    onSetNotebookFolder: (String, String) -> Unit,
    onAddFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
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
    initialFolderFilter: String? = null,
    updateCheckResult: com.usefulnote.app.data.UpdateCheckResult? = null,
    isDownloadingUpdate: Boolean = false,
    updateDownloadProgress: Float = 0f,
    onDownloadAndInstallUpdate: () -> Unit = {}
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var deleteFolderTarget by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Notebook?>(null) }
    var folderTarget by remember { mutableStateOf<Notebook?>(null) }
    var deleteTarget by remember { mutableStateOf<Notebook?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(initialFolderFilter?.takeIf { it.isNotBlank() } ?: "ALL") } // "ALL", "PINNED", or folder name
    androidx.compose.runtime.LaunchedEffect(initialFolderFilter) {
        if (!initialFolderFilter.isNullOrBlank()) {
            selectedFilter = initialFolderFilter
        }
    }
    var sortMode by remember { mutableIntStateOf(0) } // 0=更新日順, 1=名前順, 2=作成日順
    val sortLabel = when (sortMode) {
        1 -> "名前順"
        2 -> "作成日順"
        else -> "更新日順"
    }

    val allFolders = remember(notebooks, preferences.customFolders) {
        (preferences.customFolders + notebooks.map { it.folderName })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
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

    val filteredNotebooks = remember(notebooks, searchQuery, selectedFilter, sortMode, contentMatchesByNbId) {
        val base = notebooks.filter { nb ->
            val matchesFilter = when (selectedFilter) {
                "ALL" -> true
                "PINNED" -> nb.isPinned
                else -> nb.folderName == selectedFilter
            }
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                nb.title.contains(q, ignoreCase = true) ||
                nb.folderName.contains(q, ignoreCase = true) ||
                contentMatchesByNbId.containsKey(nb.id)
            matchesFilter && matchesQuery
        }
        when (sortMode) {
            1 -> base.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenBy { it.title.lowercase() })
            2 -> base.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenByDescending { it.createdAt })
            else -> base.sortedWith(compareByDescending<Notebook> { it.isPinned }.thenByDescending { it.updatedAt })
        }
    }

    val isCloudConnected = !preferences.cloudSync.folderUri.isNullOrBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("UsefulNote", style = MaterialTheme.typography.titleLarge)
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
                    FilledTonalButton(
                        onClick = onImportPdfClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF", style = MaterialTheme.typography.labelMedium)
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
        },
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = { showNewFolderDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("フォルダ")
                }
                ExtendedFloatingActionButton(
                    onClick = { showNewDialog = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("新規ノート") }
                )
            }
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

            // Search bar
            if (notebooks.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("ノート名・フォルダ・PDF/手書き文字で検索") },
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
                        .padding(horizontal = 16.dp, vertical = 6.dp)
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

            // Folder filter chips (always shown when notebooks or folders exist, with +フォルダ button)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedFilter == "ALL",
                    onClick = { selectedFilter = "ALL" },
                    label = { Text("すべて (${notebooks.size})") }
                )
                FilterChip(
                    selected = selectedFilter == "PINNED",
                    onClick = { selectedFilter = "PINNED" },
                    leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("お気に入り") }
                )
                allFolders.forEach { folder ->
                    val isSel = selectedFilter == folder
                    FilterChip(
                        selected = isSel,
                        onClick = { selectedFilter = folder },
                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        trailingIcon = if (isSel) {
                            {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "フォルダを削除",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { deleteFolderTarget = folder }
                                )
                            }
                        } else {
                            null
                        },
                        label = { Text(folder) }
                    )
                }
                AssistChip(
                    onClick = { showNewFolderDialog = true },
                    leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("フォルダ追加") }
                )
                AssistChip(
                    onClick = { sortMode = (sortMode + 1) % 3 },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(sortLabel) }
                )
                if (notebooks.isNotEmpty()) {
                    AssistChip(
                        onClick = onRecognizeAllNotebooks,
                        enabled = !isRecognizingText,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isRecognizingText) "認識中..." else "全ノート文字認識") }
                    )
                }
            }

            if (filteredNotebooks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        )
                        Text(
                            if (notebooks.isEmpty()) "ノートがまだありません" else "条件に一致するノートがありません",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (notebooks.isEmpty()) {
                            Text(
                                "A4やB5の方眼・白紙ノートを作成するか、PDFを読み込んで手書き注釈を始めましょう。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { showNewDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("新規ノート")
                                }
                                FilledTonalButton(onClick = onImportPdfClick) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("PDFを読み込む")
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredNotebooks, key = { it.id }) { nb ->
                        val matchInfo = contentMatchesByNbId[nb.id]
                        NotebookCard(
                            notebook = nb,
                            matchedSnippet = matchInfo,
                            imageProvider = imageProvider,
                            pdfThumbnailLoader = pdfThumbnailLoader,
                            onClick = { onOpenNotebook(nb, matchInfo?.first ?: 0) },
                            onTogglePin = { onTogglePinNotebook(nb.id) },
                            onSetFolder = { folderTarget = nb },
                            onDuplicate = { onDuplicateNotebook(nb.id) },
                            onRename = { renameTarget = nb },
                            onDelete = { deleteTarget = nb }
                        )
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
            onCreate = { title, size, ori, tmpl, bg, folder ->
                showNewDialog = false
                onCreateNotebook(title, size, ori, tmpl, bg, folder)
            }
        )
    }

    if (showNewFolderDialog) {
        var newFolderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("新規フォルダを作成") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("フォルダ名") },
                    placeholder = { Text("例: 数学、資格勉強、PDF資料") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddFolder(trimmed)
                            selectedFilter = trimmed
                        }
                        showNewFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank()
                ) { Text("作成") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("キャンセル") }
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
    onSetFolder: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(notebook.updatedAt) {
        SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).format(Date(notebook.updatedAt))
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
                    .aspectRatio(0.78f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            ) {
                val firstPage = notebook.pages.firstOrNull()
                if (firstPage != null) {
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
                if (notebook.isPinned) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = "お気に入り",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                    )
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
