package com.usefulnote.app.ui.editor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.usefulnote.app.model.ActiveTool
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.DefaultPalettes
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.HighlighterSettings
import com.usefulnote.app.model.InputMode
import com.usefulnote.app.model.PenSettings
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.StabilizationLevel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PenSettingsSheet(
    activeTool: ActiveTool,
    penSettings: PenSettings,
    highlighterSettings: HighlighterSettings,
    eraserMode: EraserMode,
    eraserRadiusPt: Float,
    preferences: AppPreferences,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSelectPenType: (PenType) -> Unit,
    onSelectColor: (Int) -> Unit,
    onAddCustomColor: (Int) -> Unit,
    onChangeWidth: (Float) -> Unit,
    onChangeAlpha: (Float) -> Unit,
    onSelectEraserMode: (EraserMode) -> Unit,
    onChangeEraserRadius: (Float) -> Unit,
    onSelectInputMode: (InputMode) -> Unit,
    onSelectStabilizationLevel: (StabilizationLevel) -> Unit,
    onUpdateStabilization: ((StabilizationConfig) -> StabilizationConfig) -> Unit,
    onToggleHoldToSnap: (Boolean) -> Unit,
    onToggleHighlighterStraightLine: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleBottomToolbar: () -> Unit,
    onSelectLineStyle: (com.usefulnote.app.model.StrokeLineStyle) -> Unit = {},
    onSelectQuickPresetSlot: (Int) -> Unit = {},
    onSaveCurrentToQuickPreset: (Int) -> Unit = {},
    onSelectStabilizationLevelForPen: (PenType, StabilizationLevel) -> Unit = { _, lvl -> onSelectStabilizationLevel(lvl) },
    onUpdateStabilizationForPen: (PenType, (StabilizationConfig) -> StabilizationConfig) -> Unit = { _, fn -> onUpdateStabilization(fn) },
    onToggleZoomLock: (Boolean) -> Unit = {},
    onSelectStylusSideButton: (com.usefulnote.app.model.StylusButtonAction) -> Unit = {},
    onSelectStylusDoubleTap: (com.usefulnote.app.model.StylusButtonAction) -> Unit = {},
    onSelectFingerRole: (com.usefulnote.app.model.FingerRole) -> Unit = {},
    onToggleAutoFillClosedShapes: (Boolean) -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var showCustomColorPicker by remember { mutableStateOf(false) }
    val initialEditPen = if (activeTool == ActiveTool.HIGHLIGHTER) PenType.HIGHLIGHTER else penSettings.penType
    var stabEditPenType by remember(initialEditPen) { mutableStateOf(initialEditPen) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_pen_color")) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(com.usefulnote.app.ui.theme.tr("tab_input_stab")) })
            }

            if (selectedTab == 0) {
                if (activeTool == ActiveTool.ERASER) {
                    Text("消しゴムモード", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        EraserMode.entries.forEach { mode ->
                            FilterChip(
                                selected = eraserMode == mode,
                                onClick = { onSelectEraserMode(mode) },
                                label = { Text(mode.labelJa) }
                            )
                        }
                    }
                    Text("消しゴムサイズ（ズーム連動）: ${eraserRadiusPt.roundToInt()} pt", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = eraserRadiusPt,
                        onValueChange = onChangeEraserRadius,
                        valueRange = 5f..36f
                    )
                } else {
                    Text("ペンの種類", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PenType.entries.forEach { type ->
                            val isSelected = if (activeTool == ActiveTool.HIGHLIGHTER) {
                                type == PenType.HIGHLIGHTER
                            } else {
                                penSettings.penType == type
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectPenType(type) },
                                label = { Text(type.labelJa) }
                            )
                        }
                    }

                    val isHl = activeTool == ActiveTool.HIGHLIGHTER
                    val activePenType = if (isHl) PenType.HIGHLIGHTER else penSettings.penType
                    val barCfg = preferences.penBarConfigs[activePenType]
                        ?: DefaultPalettes.defaultQuickBarConfig(activePenType)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("保存プリセット（太さ・色・線種）", style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(
                            onClick = { onSaveCurrentToQuickPreset(barCfg.selectedWidthIndex) }
                        ) {
                            Text("スロット${barCfg.selectedWidthIndex + 1}に保存")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        barCfg.widthPresets.forEachIndexed { idx, w ->
                            val selectedSlot = idx == barCfg.selectedWidthIndex
                            val slotColor = barCfg.colorForSlot(idx)
                            val slotStyle = if (isHl) com.usefulnote.app.model.StrokeLineStyle.SOLID else barCfg.lineStyleForSlot(idx)
                            val styleMark = when (slotStyle) {
                                com.usefulnote.app.model.StrokeLineStyle.SOLID -> "━"
                                com.usefulnote.app.model.StrokeLineStyle.DASHED -> "╌"
                                com.usefulnote.app.model.StrokeLineStyle.DOTTED -> "⋯"
                            }
                            FilterChip(
                                selected = selectedSlot,
                                onClick = { onSelectQuickPresetSlot(idx) },
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (slotColor != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(slotColor))
                                            )
                                        }
                                        Text("${idx + 1}: ${"%.1f".format(w)}pt $styleMark")
                                    }
                                }
                            )
                        }
                    }

                    if (!isHl) {
                        Text("線の種類", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.usefulnote.app.model.StrokeLineStyle.entries.forEach { style ->
                                val iconStr = when (style) {
                                    com.usefulnote.app.model.StrokeLineStyle.SOLID -> "━━"
                                    com.usefulnote.app.model.StrokeLineStyle.DASHED -> "━ ━"
                                    com.usefulnote.app.model.StrokeLineStyle.DOTTED -> "・・・"
                                }
                                FilterChip(
                                    selected = penSettings.lineStyle == style,
                                    onClick = { onSelectLineStyle(style) },
                                    label = { Text("$iconStr ${style.labelJa}") }
                                )
                            }
                        }
                    }
                    val currentColor = if (isHl) highlighterSettings.colorArgb else penSettings.colorArgb
                    val currentWidth = if (isHl) highlighterSettings.widthPt else penSettings.widthPt
                    val currentAlpha = if (isHl) highlighterSettings.alpha else penSettings.alpha
                    val minW = if (isHl) PenType.HIGHLIGHTER.minWidthPt else penSettings.penType.minWidthPt
                    val maxW = if (isHl) PenType.HIGHLIGHTER.maxWidthPt else penSettings.penType.maxWidthPt

                    // Width & Opacity
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("太さ: ${"%.1f".format(currentWidth)} pt", style = MaterialTheme.typography.labelLarge)
                        Box(
                            modifier = Modifier
                                .height((currentWidth * 1.3f).coerceIn(3f, 24f).dp)
                                .width(72.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(currentColor).copy(alpha = currentAlpha))
                        )
                    }
                    Slider(
                        value = currentWidth.coerceIn(minW, maxW),
                        onValueChange = onChangeWidth,
                        valueRange = minW..maxW
                    )

                    Text("不透明度: ${(currentAlpha * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = currentAlpha,
                        onValueChange = onChangeAlpha,
                        valueRange = if (isHl) 0.15f..0.65f else 0.25f..1.0f
                    )

                    if (isHl) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("蛍光マーカー直線ロック", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "長押ししなくても最初からまっすぐ引けます",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = highlighterSettings.straightLineMode,
                                onCheckedChange = { onToggleHighlighterStraightLine() }
                            )
                        }
                    }

                    HorizontalDivider()

                    // Preset Color Palette
                    Text("カラーパレット", style = MaterialTheme.typography.labelLarge)
                    val palette = if (isHl) DefaultPalettes.highlighterColors else DefaultPalettes.penColors
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        palette.forEach { argb ->
                            ColorDot(
                                argb = argb,
                                selected = currentColor == argb,
                                onClick = { onSelectColor(argb) }
                            )
                        }
                    }

                    // Custom Colors
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("カスタムカラー", style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(onClick = { showCustomColorPicker = !showCustomColorPicker }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showCustomColorPicker) "閉じる" else "自由に色を作成")
                        }
                    }

                    if (preferences.customColors.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            preferences.customColors.forEach { argb ->
                                ColorDot(
                                    argb = argb,
                                    selected = currentColor == argb,
                                    onClick = { onSelectColor(argb) }
                                )
                            }
                        }
                    }

                    if (showCustomColorPicker) {
                        CustomHsvColorPicker(
                            initialArgb = currentColor,
                            onApply = { newColor ->
                                onAddCustomColor(newColor)
                                onSelectColor(newColor)
                                showCustomColorPicker = false
                            }
                        )
                    }
                }
            } else {
                // Tab 1: Stabilization MAX & Input Mode
                Text("入力デバイス最適化", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InputMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.inputMode == mode,
                            onClick = { onSelectInputMode(mode) },
                            label = { Text(mode.labelJa) }
                        )
                    }
                }
                Text(
                    text = preferences.inputMode.descriptionJa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()

                Text("ペンごとの手ブレ補正設定", style = MaterialTheme.typography.labelLarge)
                Text(
                    "ボールペン・万年筆・筆ペン・えんぴつ毎に補正レベルを個別に保存します",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PenType.entries.forEach { pt ->
                        val pct = preferences.stabilizationFor(pt).toPercent()
                        FilterChip(
                            selected = stabEditPenType == pt,
                            onClick = { stabEditPenType = pt },
                            label = { Text("${pt.labelJa} (${pct}%)") }
                        )
                    }
                }

                val stab = preferences.stabilizationFor(stabEditPenType)
                val stabPercent = stab.toPercent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${stabEditPenType.labelJa} の手ブレ補正", style = MaterialTheme.typography.labelLarge)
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
                        onUpdateStabilizationForPen(stabEditPenType) { cur ->
                            com.usefulnote.app.model.StabilizationConfig.fromPercent(
                                percent = p,
                                velocityDynamics = cur.velocityWidthDynamics,
                                preserveTailFlick = cur.tailFlickCorrection,
                                pressureSensitivity = cur.pressureSensitivity
                            )
                        }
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

                val pressPercent = stab.pressurePercent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${stabEditPenType.labelJa} の筆圧検知", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = when (pressPercent) {
                            0 -> "0% (OFF)"
                            100 -> "100% (MAX)"
                            else -> "${pressPercent}%"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = pressPercent.toFloat(),
                    onValueChange = { v ->
                        val p = (v / 5f).roundToInt() * 5
                        onUpdateStabilizationForPen(stabEditPenType) { cur ->
                            cur.copy(pressureSensitivity = p / 100f)
                        }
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("はね・抜き異常補正（${stabEditPenType.labelJa}）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "指を離すときの長い「はね」やガタつきを自動修正",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = stab.tailFlickCorrection,
                        onCheckedChange = { checked ->
                            onUpdateStabilizationForPen(stabEditPenType) { it.copy(tailFlickCorrection = checked) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("図形・数式曲線 自動補正（長押し）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "直線・矢印・三角形・四角形・円・放物線・x³・sin・cosに自動変換",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.holdToSnapEnabled,
                        onCheckedChange = onToggleHoldToSnap
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("閉じた図形を自動で半透明塗りつぶし", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "円・楕円・三角形・四角形を長押し補正したときに自動で半透明に塗ります",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.autoFillClosedShapes,
                        onCheckedChange = onToggleAutoFillClosedShapes
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ズームロック（横幅フィット固定）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "筆記中の意図しない左右ズレ・拡大縮小を防ぎ、縦スクロールのみに制限",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.zoomLockEnabled,
                        onCheckedChange = onToggleZoomLock
                    )
                }

                Text("パームリジェクション時の「指1本」の役割", style = MaterialTheme.typography.labelLarge)
                Text(
                    preferences.fingerRole.descriptionJa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    com.usefulnote.app.model.FingerRole.entries.forEach { role ->
                        FilterChip(
                            selected = preferences.fingerRole == role,
                            onClick = { onSelectFingerRole(role) },
                            label = { Text(role.labelJa) }
                        )
                    }
                }

                HorizontalDivider()

                Text("ペンのサイドボタン割り当て（クリック）", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    com.usefulnote.app.model.StylusButtonAction.entries.forEach { act ->
                        FilterChip(
                            selected = preferences.stylusSideButtonAction == act,
                            onClick = { onSelectStylusSideButton(act) },
                            label = { Text(act.labelJa) }
                        )
                    }
                }

                Text("ペンのダブルタップ割り当て（2回押し）", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    com.usefulnote.app.model.StylusButtonAction.entries.forEach { act ->
                        FilterChip(
                            selected = preferences.stylusDoubleTapAction == act,
                            onClick = { onSelectStylusDoubleTap(act) },
                            label = { Text(act.labelJa) }
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("親指操作モード（下部ツールバー）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "ツールバーを画面下部に配置して片手で操作しやすくします",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.bottomToolbarMode,
                        onCheckedChange = { onToggleBottomToolbar() }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ダークモード UI", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "アプリ全体の配色をダークテーマに切り替え",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.darkMode,
                        onCheckedChange = { onToggleDarkMode() }
                    )
                }

                Text("スムージング強度: ${(stab.smoothingStrength * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = stab.smoothingStrength,
                    onValueChange = { v -> onUpdateStabilization { it.copy(smoothingStrength = v) } }
                )

                Text("ガタつき除去（フィルタ）: ${(stab.jitterFilterStrength * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = stab.jitterFilterStrength,
                    onValueChange = { v -> onUpdateStabilization { it.copy(jitterFilterStrength = v) } }
                )

                Text("はね補正の強さ: ${(stab.tailFlickStrength * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = stab.tailFlickStrength,
                    onValueChange = { v -> onUpdateStabilization { it.copy(tailFlickStrength = v) } }
                )

                Text("角の保持（漢字の折れをくっきり）: ${(stab.cornerPreservation * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = stab.cornerPreservation,
                    onValueChange = { v -> onUpdateStabilization { it.copy(cornerPreservation = v) } }
                )

                Text("万年筆・筆ペンの強弱表現: ${(stab.velocityWidthDynamics * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = stab.velocityWidthDynamics,
                    onValueChange = { v -> onUpdateStabilization { it.copy(velocityWidthDynamics = v) } }
                )
            }
        }
    }
}

@Composable
private fun ColorDot(
    argb: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color(0x44000000),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun CustomHsvColorPicker(
    initialArgb: Int,
    onApply: (Int) -> Unit
) {
    val hsv = remember(initialArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }

    val previewArgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    val hexText = String.format("#%06X", 0xFFFFFF and previewArgb)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(previewArgb))
                        .border(1.dp, Color(0x44000000), CircleShape)
                )
                Text(hexText, style = MaterialTheme.typography.titleSmall)
            }
            Button(onClick = { onApply(previewArgb) }) {
                Text("この色を追加")
            }
        }
        Text("色相 (Hue): ${hue.roundToInt()}°", style = MaterialTheme.typography.labelSmall)
        Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
        Text("彩度 (Saturation): ${(sat * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)
        Text("明度 (Brightness): ${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        Slider(value = value, onValueChange = { value = it }, valueRange = 0f..1f)
    }
}
