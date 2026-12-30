package com.usefulnote.app.ui.settings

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.CloudSyncProvider
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.PageScrollDirection
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.StabilizationLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalSettingsDialog(
    preferences: AppPreferences,
    isSyncing: Boolean,
    currentVersionName: String = "1.0.1",
    isCheckingUpdate: Boolean = false,
    isDownloadingUpdate: Boolean = false,
    updateDownloadProgress: Float = 0f,
    updateCheckResult: com.usefulnote.app.data.UpdateCheckResult? = null,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSelectAppLanguage: (com.usefulnote.app.model.AppLanguage) -> Unit = {},
    onToggleDarkMode: () -> Unit,
    onToggleBottomToolbar: () -> Unit,
    onSelectPageScrollDirection: (PageScrollDirection) -> Unit = {},
    onSelectInputMode: (InputMode) -> Unit,
    onSelectStabilizationLevel: (StabilizationLevel) -> Unit,
    onSelectStabilizationPercent: (Int) -> Unit = {},
    onToggleHoldToSnap: (Boolean) -> Unit,
    onChangeHoldToSnapDelay: (Long) -> Unit,
    onToggleScratchToErase: (Boolean) -> Unit = {},
    onSelectTwoFingerTapAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerTapAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerSwipeLeftAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerSwipeRightAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectHomeItemSize: (com.usefulnote.app.model.HomeItemSize) -> Unit = {},
    onUpdateDefaultPaper: (PaperSize, PaperTemplate, PaperBackgroundColor) -> Unit,
    onMoveToolInOrder: (Int, Int) -> Unit,
    onToggleToolVisibility: (ActiveTool) -> Unit = {},
    onResetToolOrder: () -> Unit,
    onSelectCloudProvider: (CloudSyncProvider) -> Unit,
    onPickCloudFolder: () -> Unit,
    onPickCloudSyncFile: () -> Unit = {},
    onCreateCloudSyncFile: () -> Unit = {},
    onSyncNow: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDisconnectCloud: () -> Unit,
    onExportBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    onSaveGithubToken: (String) -> Unit = {},
    onCheckForUpdate: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onOpenReleasesInBrowser: () -> Unit = {}
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(com.usefulnote.app.ui.theme.tr("settings"), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = com.usefulnote.app.ui.theme.tr("close"))
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_general")) })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_tool_order")) })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_sync")) })
                    Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_update")) })
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (selectedTab) {
                        0 -> GeneralSettingsTab(
                            preferences = preferences,
                            onSelectAppLanguage = onSelectAppLanguage,
                            onToggleDarkMode = onToggleDarkMode,
                            onToggleBottomToolbar = onToggleBottomToolbar,
                            onSelectPageScrollDirection = onSelectPageScrollDirection,
                            onSelectInputMode = onSelectInputMode,
                            onSelectStabilizationLevel = onSelectStabilizationLevel,
                            onSelectStabilizationPercent = onSelectStabilizationPercent,
                            onToggleHoldToSnap = onToggleHoldToSnap,
                            onChangeHoldToSnapDelay = onChangeHoldToSnapDelay,
                            onToggleScratchToErase = onToggleScratchToErase,
                            onSelectTwoFingerTapAction = onSelectTwoFingerTapAction,
                            onSelectThreeFingerTapAction = onSelectThreeFingerTapAction,
                            onSelectThreeFingerSwipeLeftAction = onSelectThreeFingerSwipeLeftAction,
                            onSelectThreeFingerSwipeRightAction = onSelectThreeFingerSwipeRightAction,
                            onSelectHomeItemSize = onSelectHomeItemSize,
                            onUpdateDefaultPaper = onUpdateDefaultPaper
                        )
                        1 -> ToolOrderSettingsTab(
                            toolOrder = preferences.normalizedToolOrder(),
                            hiddenTools = preferences.hiddenTools,
                            onMoveToolInOrder = onMoveToolInOrder,
                            onToggleToolVisibility = onToggleToolVisibility,
                            onResetToolOrder = onResetToolOrder
                        )
                        2 -> CloudSyncSettingsTab(
                            preferences = preferences,
                            isSyncing = isSyncing,
                            onSelectCloudProvider = onSelectCloudProvider,
                            onPickCloudFolder = onPickCloudFolder,
                            onPickCloudSyncFile = onPickCloudSyncFile,
                            onCreateCloudSyncFile = onCreateCloudSyncFile,
                            onSyncNow = onSyncNow,
                            onToggleAutoSync = onToggleAutoSync,
                            onDisconnectCloud = onDisconnectCloud,
                            onExportBackupClick = onExportBackupClick,
                            onRestoreBackupClick = onRestoreBackupClick
                        )
                        3 -> AppUpdateSettingsTab(
                            currentVersionName = currentVersionName,
                            savedToken = preferences.githubUpdateToken,
                            isCheckingUpdate = isCheckingUpdate,
                            isDownloadingUpdate = isDownloadingUpdate,
                            downloadProgress = updateDownloadProgress,
                            checkResult = updateCheckResult,
                            onSaveGithubToken = onSaveGithubToken,
                            onCheckForUpdate = onCheckForUpdate,
                            onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                            onOpenReleasesInBrowser = onOpenReleasesInBrowser
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralSettingsTab(
    preferences: AppPreferences,
    onSelectAppLanguage: (com.usefulnote.app.model.AppLanguage) -> Unit = {},
    onToggleDarkMode: () -> Unit,
    onToggleBottomToolbar: () -> Unit,
    onSelectPageScrollDirection: (PageScrollDirection) -> Unit = {},
    onSelectInputMode: (InputMode) -> Unit,
    onSelectStabilizationLevel: (StabilizationLevel) -> Unit,
    onSelectStabilizationPercent: (Int) -> Unit = {},
    onToggleHoldToSnap: (Boolean) -> Unit,
    onChangeHoldToSnapDelay: (Long) -> Unit,
    onToggleScratchToErase: (Boolean) -> Unit = {},
    onSelectTwoFingerTapAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerTapAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerSwipeLeftAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectThreeFingerSwipeRightAction: (com.usefulnote.app.model.GestureAction) -> Unit = {},
    onSelectHomeItemSize: (com.usefulnote.app.model.HomeItemSize) -> Unit = {},
    onUpdateDefaultPaper: (PaperSize, PaperTemplate, PaperBackgroundColor) -> Unit
) {
    // Language & OCR
    Text("言語・OCR設定 / Language", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        com.usefulnote.app.model.AppLanguage.entries.forEach { lang ->
            FilterChip(
                selected = preferences.appLanguage == lang,
                onClick = { onSelectAppLanguage(lang) },
                label = { Text(lang.nativeLabel) }
            )
        }
    }

    HorizontalDivider()

    // Appearance & Layout
    Text("表示・レイアウト", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text("ホーム画面の表示サイズ", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        com.usefulnote.app.model.HomeItemSize.entries.forEach { sz ->
            FilterChip(
                selected = preferences.homeItemSize == sz,
                onClick = { onSelectHomeItemSize(sz) },
                label = { Text(sz.labelJa) }
            )
        }
    }
    SettingSwitchRow(
        title = "ダークモード",
        subtitle = "暗い背景で夜の筆記でも目に優しく表示",
        checked = preferences.darkMode,
        onCheckedChange = { onToggleDarkMode() }
    )
    SettingSwitchRow(
        title = "下部ツールバー（片手・親指操作）",
        subtitle = "ツールバーを画面下に配置して片手で切り替えやすく",
        checked = preferences.bottomToolbarMode,
        onCheckedChange = { onToggleBottomToolbar() }
    )
    Text("ページ表示方向", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PageScrollDirection.entries.forEach { dir ->
            FilterChip(
                selected = preferences.pageScrollDirection == dir,
                onClick = { onSelectPageScrollDirection(dir) },
                label = { Text(dir.labelJa) }
            )
        }
    }

    HorizontalDivider()

    // Writing & Input
    Text("筆記・補正", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text("入力モード", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InputMode.entries.forEach { mode ->
            FilterChip(
                selected = preferences.inputMode == mode,
                onClick = { onSelectInputMode(mode) },
                label = { Text(mode.labelJa) }
            )
        }
    }

    val stabPercent = preferences.stabilization.toPercent()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("手ブレ補正の強さ", style = MaterialTheme.typography.labelLarge)
        Text(
            text = when (stabPercent) {
                0 -> "0% (OFF)"
                100 -> "100% (MAX)"
                else -> "${stabPercent}%"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
    Slider(
        value = stabPercent.toFloat(),
        onValueChange = { v ->
            val p = (v / 5f).roundToInt() * 5
            onSelectStabilizationPercent(p)
        },
        valueRange = 0f..100f,
        steps = 19
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        listOf("0%", "25%", "50%", "75%", "100%").forEach { tick ->
            Text(tick, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    SettingSwitchRow(
        title = "長押しで図形・数式曲線へ補正",
        subtitle = "直線・円・放物線・x³・sin/cos 等へ自動スナップ",
        checked = preferences.holdToSnapEnabled,
        onCheckedChange = onToggleHoldToSnap
    )

    if (preferences.holdToSnapEnabled) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("長押し判定時間", style = MaterialTheme.typography.labelMedium)
                Text("${preferences.holdToSnapDelayMs} ms", style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = preferences.holdToSnapDelayMs.toFloat().coerceIn(250f, 900f),
                onValueChange = { onChangeHoldToSnapDelay(it.roundToInt().toLong()) },
                valueRange = 250f..900f
            )
        }
    }

    SettingSwitchRow(
        title = "スクラッチ消し（塗りつぶして消去）",
        subtitle = "手書き文字の上を細かく往復して塗りつぶすと消去",
        checked = preferences.scratchToEraseEnabled,
        onCheckedChange = onToggleScratchToErase
    )

    HorizontalDivider()

    // Gesture Settings
    Text("ジェスチャー設定", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    GestureActionPickerRow("2本指タップ", preferences.twoFingerTapAction, onSelectTwoFingerTapAction)
    GestureActionPickerRow("3本指タップ", preferences.threeFingerTapAction, onSelectThreeFingerTapAction)
    GestureActionPickerRow("3本指左スワイプ", preferences.threeFingerSwipeLeftAction, onSelectThreeFingerSwipeLeftAction)
    GestureActionPickerRow("3本指右スワイプ", preferences.threeFingerSwipeRightAction, onSelectThreeFingerSwipeRightAction)

    HorizontalDivider()

    // Default Paper for New Notebooks
    Text("新規ノートのデフォルト用紙", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperSize.entries.forEach { size ->
            FilterChip(
                selected = preferences.defaultPaperSize == size,
                onClick = { onUpdateDefaultPaper(size, preferences.defaultPaperTemplate, preferences.defaultPaperBg) },
                label = { Text(size.labelJa) }
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperTemplate.entries.forEach { tmpl ->
            FilterChip(
                selected = preferences.defaultPaperTemplate == tmpl,
                onClick = { onUpdateDefaultPaper(preferences.defaultPaperSize, tmpl, preferences.defaultPaperBg) },
                label = { Text(tmpl.labelJa) }
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        PaperBackgroundColor.entries.forEach { bg ->
            val sel = preferences.defaultPaperBg == bg
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable {
                    onUpdateDefaultPaper(preferences.defaultPaperSize, preferences.defaultPaperTemplate, bg)
                }
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(bg.argb))
                        .border(
                            width = if (sel) 2.5.dp else 1.dp,
                            color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                )
                Text(bg.labelJa, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ToolOrderSettingsTab(
    toolOrder: List<ActiveTool>,
    hiddenTools: Set<ActiveTool> = emptySet(),
    onMoveToolInOrder: (Int, Int) -> Unit,
    onToggleToolVisibility: (ActiveTool) -> Unit = {},
    onResetToolOrder: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("ツールバーの表示・並び順", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onResetToolOrder) {
            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("初期設定に戻す")
        }
    }
    Text(
        "よく使うツールを先頭に移動したり、使わないツールを目のアイコンで非表示にできます。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        toolOrder.forEachIndexed { index, tool ->
            val isHidden = tool in hiddenTools && tool != ActiveTool.PEN
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isHidden) 0.3f else 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { onToggleToolVisibility(tool) },
                            enabled = tool != ActiveTool.PEN,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (isHidden) "表示する" else "非表示にする",
                                tint = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            toolIconFor(tool),
                            contentDescription = null,
                            tint = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            tool.labelJa,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isHidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row {
                        IconButton(
                            onClick = { onMoveToolInOrder(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "上へ", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { onMoveToolInOrder(index, index + 1) },
                            enabled = index < toolOrder.lastIndex,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "下へ", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloudSyncSettingsTab(
    preferences: AppPreferences,
    isSyncing: Boolean,
    onSelectCloudProvider: (CloudSyncProvider) -> Unit,
    onPickCloudFolder: () -> Unit,
    onPickCloudSyncFile: () -> Unit,
    onCreateCloudSyncFile: () -> Unit,
    onSyncNow: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDisconnectCloud: () -> Unit,
    onExportBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit
) {
    val cloud = preferences.cloudSync
    val isConnected = !cloud.folderUri.isNullOrBlank()

    Text("各自のクラウドで双方向同期", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(
        "Google Drive や OneDrive 内のフォルダ、または iPad / Web版と共通で使える同期ファイル（UfulNoteSync.json）を選択すると、ノート本体・PDF・画像を安全に双方向同期できます。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Cloud provider selector
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            CloudSyncProvider.GOOGLE_DRIVE,
            CloudSyncProvider.ONEDRIVE,
            CloudSyncProvider.CUSTOM_CLOUD,
            CloudSyncProvider.ICLOUD_WEB
        ).forEach { provider ->
            FilterChip(
                selected = cloud.provider == provider,
                onClick = { onSelectCloudProvider(provider) },
                leadingIcon = {
                    Icon(
                        if (cloud.provider == provider && isConnected) Icons.Default.CloudDone else Icons.Default.Cloud,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(provider.labelJa) }
            )
        }
    }

    if (cloud.provider == CloudSyncProvider.ICLOUD_WEB) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("iPad / iPhone / Webアプリ連携について", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Google Drive / OneDrive 上に「UfulNoteSync.json」を作成して選択すれば、iPad版・Android版・Web版すべてで同じファイルを双方向同期できます。上のタブで Google Drive または OneDrive を選び、同期ファイルを作成または選択してください。",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConnected) {
                                val modeTag = if (cloud.isSingleFileSync) "同期ファイル" else "フォルダ"
                                "連携中 ($modeTag): ${cloud.folderDisplayName}"
                            } else {
                                "同期先未設定"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (cloud.lastSyncEpochMs > 0L) {
                            val fmt = remember(cloud.lastSyncEpochMs) {
                                SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(cloud.lastSyncEpochMs))
                            }
                            Text(
                                text = "最終同期: $fmt（${cloud.lastSyncSummary}）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "iPad / Web版と Google Drive や OneDrive で同期する場合は「同期ファイル (UfulNoteSync.json)」をご利用ください",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Single-file sync buttons (Google Drive / OneDrive cross-platform with iPad & Web)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onCreateCloudSyncFile,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("同期ファイル新規作成", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onPickCloudSyncFile,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("同期ファイル選択", maxLines = 1)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPickCloudFolder,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isConnected && !cloud.isSingleFileSync) "フォルダ変更" else "フォルダ同期")
                    }
                    if (isConnected) {
                        Button(
                            onClick = onSyncNow,
                            enabled = !isSyncing,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(if (isSyncing) "同期中..." else "今すぐ同期")
                        }
                    }
                }

                if (isConnected) {
                    SettingSwitchRow(
                        title = "自動同期（起動時・ノート保存後）",
                        subtitle = "変更があったときに自動でクラウドと同期",
                        checked = cloud.autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync
                    )
                    TextButton(onClick = onDisconnectCloud) {
                        Text("クラウド連携を解除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    HorizontalDivider()

    Text("手動バックアップ (ZIP)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onExportBackupClick, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("ZIP保存")
        }
        OutlinedButton(onClick = onRestoreBackupClick, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("ZIP復元")
        }
    }
}

@Composable
private fun AppUpdateSettingsTab(
    currentVersionName: String,
    savedToken: String,
    isCheckingUpdate: Boolean,
    isDownloadingUpdate: Boolean,
    downloadProgress: Float,
    checkResult: com.usefulnote.app.data.UpdateCheckResult?,
    onSaveGithubToken: (String) -> Unit,
    onCheckForUpdate: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onOpenReleasesInBrowser: () -> Unit
) {
    var tokenInput by remember(savedToken) { androidx.compose.runtime.mutableStateOf(savedToken) }

    Text("アプリ内アップデート", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("現在のバージョン: v$currentVersionName", style = MaterialTheme.typography.titleSmall)

            when {
                isDownloadingUpdate -> {
                    Text(
                        "最新APKをダウンロード中... ${(downloadProgress * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { downloadProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                checkResult?.errorMessage != null -> {
                    Text(
                        checkResult.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                checkResult?.hasUpdate == true -> {
                    Text(
                        "新しいバージョン v${checkResult.latestVersionName} が見つかりました！",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(
                        onClick = onDownloadAndInstallUpdate,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("v${checkResult.latestVersionName} をダウンロードして更新")
                    }
                }
                checkResult != null -> {
                    Text(
                        "お使いのアプリは最新バージョンです。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    Text(
                        "GitHub Releases から最新ビルドを確認し、アプリ内でそのままダウンロード・上書き更新できます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = onCheckForUpdate,
                    enabled = !isCheckingUpdate && !isDownloadingUpdate,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (isCheckingUpdate) "確認中..." else "アップデートを確認")
                }
                OutlinedButton(
                    onClick = onOpenReleasesInBrowser,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ブラウザで開く")
                }
            }
        }
    }

    HorizontalDivider()

    Text("プライベートリポジトリ認証（任意）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(
        "リポジトリが非公開（Private）のままだとGitHubの仕様でトークンが必要です。読み取り専用トークン（Contents: Read）を一度保存しておくと、以降はアプリ内からワンタップで自動更新できます（リポジトリをPublicにしている場合は空欄のままでOK）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    androidx.compose.material3.OutlinedTextField(
        value = tokenInput,
        onValueChange = { tokenInput = it },
        label = { Text("GitHub Personal Access Token") },
        placeholder = { Text("github_pat_... または ghp_...") },
        singleLine = true,
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                onSaveGithubToken(tokenInput)
                onCheckForUpdate()
            },
            enabled = !isCheckingUpdate && !isDownloadingUpdate
        ) {
            Text("保存して確認")
        }
        if (savedToken.isNotBlank()) {
            TextButton(onClick = {
                tokenInput = ""
                onSaveGithubToken("")
            }) {
                Text("クリア", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    HorizontalDivider()

    Text("プライバシー・権利表記・OSSライセンス", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("プライバシーポリシー", style = MaterialTheme.typography.labelLarge)
            Text(
                "本アプリは端末内ストレージおよびユーザー自身が選択したクラウドフォルダのみを使用し、ノート・PDF・手書きデータを開発者サーバーへ一切収集・送信しません。文字認識(OCR)もすべて端末上で完結します。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            Text("オープンソースライセンス", style = MaterialTheme.typography.labelLarge)
            Text(
                "• Kotlin / Coroutines / Serialization (Apache 2.0)\n" +
                    "• AndroidX / Jetpack Compose / Material 3 (Apache 2.0)\n" +
                    "• Google ML Kit On-Device Text Recognition (Apache 2.0 / Google APIs ToS)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            Text("商標について", style = MaterialTheme.typography.labelLarge)
            Text(
                "Google Drive、OneDrive、iCloud、Dropbox、Android 等の製品・サービス名は各社の商標または登録商標です。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun GestureActionPickerRow(
    label: String,
    selected: com.usefulnote.app.model.GestureAction,
    onSelect: (com.usefulnote.app.model.GestureAction) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(selected.labelJa, style = MaterialTheme.typography.labelMedium)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                com.usefulnote.app.model.GestureAction.entries.forEach { act ->
                    DropdownMenuItem(
                        text = { Text(act.labelJa) },
                        onClick = {
                            expanded = false
                            onSelect(act)
                        }
                    )
                }
            }
        }
    }
}

private fun toolIconFor(tool: ActiveTool): ImageVector = when (tool) {
    ActiveTool.PEN -> Icons.Default.Edit
    ActiveTool.HIGHLIGHTER -> Icons.Default.Highlight
    ActiveTool.SHAPE -> Icons.Default.Category
    ActiveTool.ERASER -> com.usefulnote.app.ui.theme.EraserVectorIcon
    ActiveTool.LASSO -> com.usefulnote.app.ui.theme.LassoVectorIcon
    ActiveTool.TEXT -> Icons.Default.TextFields
    ActiveTool.TAPE -> Icons.Default.VisibilityOff
    ActiveTool.LASER -> Icons.Default.Flare
    ActiveTool.HAND -> Icons.Default.PanTool
}
