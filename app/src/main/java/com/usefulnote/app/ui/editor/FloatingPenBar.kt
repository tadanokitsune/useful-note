package com.usefulnote.app.ui.editor

import android.graphics.Color as AndroidColor
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ScreenRotationAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usefulnote.app.model.DefaultPalettes
import com.usefulnote.app.model.PenQuickBarConfig
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.StrokeLineStyle
import kotlin.math.roundToInt

/**
 * Movable floating movable floating bar for the currently active pen:
 * - Drag handle (⋮⋮) to position anywhere over the canvas
 * - Horizontal / Vertical orientation toggle
 * - 3 preset slots per pen type (width + optional color + solid/dashed/dotted): 1-tap to switch, tap active or long-press to edit
 * - Editable color palette per pen type: 1-tap to select, long-press to remove, + to add/manage colors
 * - 1-shot Eyedropper button to sample any color directly from the page / PDF / pasted images
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FloatingPenBar(
    penType: PenType,
    config: PenQuickBarConfig,
    currentColorArgb: Int,
    currentWidthPt: Float,
    currentLineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    customColors: List<Int> = emptyList(),
    containerSize: IntSize,
    isEyedropperActive: Boolean = false,
    onToggleEyedropper: () -> Unit = {},
    onSelectWidthSlot: (Int) -> Unit,
    onUpdateWidthSlot: (Int, Float) -> Unit,
    onUpdatePresetSlot: (Int, Float, Int?, StrokeLineStyle) -> Unit = { idx, w, _, _ -> onUpdateWidthSlot(idx, w) },
    onSelectColor: (Int) -> Unit,
    onAddPaletteColor: (Int) -> Unit,
    onRemovePaletteColor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var offsetX by remember { mutableFloatStateOf(156f) }
    var offsetY by remember { mutableFloatStateOf(14f) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var isVertical by remember { mutableStateOf(false) }
    var isCollapsed by remember { mutableStateOf(false) }

    var editingWidthSlot by remember { mutableIntStateOf(-1) }
    var showPaletteDialog by remember { mutableStateOf(false) }

    // Keep bar cleanly clamped inside container when container or bar resizes
    val maxX = (containerSize.width - barSize.width).coerceAtLeast(0).toFloat()
    val maxY = (containerSize.height - barSize.height).coerceAtLeast(0).toFloat()
    val clampedX = offsetX.coerceIn(0f, maxX)
    val clampedY = offsetY.coerceIn(0f, maxY)

    Surface(
        modifier = modifier
            .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
            .onSizeChanged { barSize = it }
            .animateContentSize()
            .widthIn(max = if (isCollapsed) 48.dp else if (isVertical) 64.dp else 360.dp),
        shape = if (isCollapsed) CircleShape else RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp
    ) {
        val dragModifier = Modifier.pointerInput(containerSize, barSize, isVertical, isCollapsed) {
            detectDragGestures(
                onDrag = { change, dragAmount ->
                    change.consume()
                    val cw = containerSize.width.toFloat().coerceAtLeast(1f)
                    val ch = containerSize.height.toFloat().coerceAtLeast(1f)
                    val mx = (containerSize.width - barSize.width).coerceAtLeast(0).toFloat()
                    val my = (containerSize.height - barSize.height).coerceAtLeast(0).toFloat()
                    val newX = (offsetX + dragAmount.x).coerceIn(0f, mx)
                    val newY = (offsetY + dragAmount.y).coerceIn(0f, my)
                    offsetX = newX
                    offsetY = newY

                    if (!isCollapsed) {
                        val centerX = newX + barSize.width * 0.5f
                        if (!isVertical && (centerX < cw * 0.18f || centerX > cw * 0.82f)) {
                            isVertical = true
                            offsetX = if (centerX < cw * 0.5f) 8f else (cw - 56f).coerceAtLeast(0f)
                            offsetY = newY.coerceIn(0f, (ch - 260f).coerceAtLeast(0f))
                        } else if (isVertical && centerX in (cw * 0.26f)..(cw * 0.74f)) {
                            isVertical = false
                        }
                    }
                },
                onDragEnd = {
                    if (!isCollapsed && isVertical) {
                        val cw = containerSize.width.toFloat().coerceAtLeast(1f)
                        val centerX = offsetX + barSize.width * 0.5f
                        offsetX = if (centerX < cw * 0.5f) {
                            8f
                        } else {
                            (containerSize.width - barSize.width - 8).coerceAtLeast(0).toFloat()
                        }
                    }
                }
            )
        }

        if (isCollapsed) {
            // Compact mini-bubble: tap to expand, drag to move!
            Box(
                modifier = dragModifier
                    .size(40.dp)
                    .clickable { isCollapsed = false },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(currentColorArgb))
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        } else if (!isVertical) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Drag handle (tap to collapse to mini-bubble!)
                Box(
                    modifier = dragModifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { isCollapsed = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.DragIndicator,
                        contentDescription = "移動（タップで折りたたみ）",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // 3 Preset slots (width + color + line style)
                config.widthPresets.forEachIndexed { idx, presetW ->
                    val isSelected = idx == config.selectedWidthIndex
                    WidthBarPresetButton(
                        widthPt = presetW,
                        minWidthPt = penType.minWidthPt,
                        maxWidthPt = penType.maxWidthPt,
                        colorArgb = config.colorForSlot(idx) ?: currentColorArgb,
                        lineStyle = if (penType == PenType.HIGHLIGHTER) StrokeLineStyle.SOLID else config.lineStyleForSlot(idx),
                        selected = isSelected,
                        onClick = {
                            if (isSelected) {
                                editingWidthSlot = idx
                            } else {
                                onSelectWidthSlot(idx)
                            }
                        },
                        onLongClick = { editingWidthSlot = idx }
                    )
                }

                VerticalDivider(modifier = Modifier.height(24.dp))

                // Scrollable Color Palette Dots
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    config.paletteColors.forEach { argb ->
                        PaletteDot(
                            argb = argb,
                            selected = argb == currentColorArgb,
                            onClick = { onSelectColor(argb) },
                            onLongClick = { onRemovePaletteColor(argb) }
                        )
                    }
                }

                // Add / Manage Palette Color button
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { showPaletteDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "パレット追加・削除",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // 1-shot Eyedropper button
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (isEyedropperActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable(onClick = onToggleEyedropper),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Colorize,
                        contentDescription = "スポイトで色を取得",
                        tint = if (isEyedropperActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Horizontal / Vertical Orientation toggle
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { isVertical = !isVertical },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.ScreenRotationAlt,
                        contentDescription = "縦横切替",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Drag handle (tap to collapse to mini-bubble!)
                Box(
                    modifier = dragModifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { isCollapsed = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.DragIndicator,
                        contentDescription = "バーを移動",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // 3 Preset slots (width + color + line style)
                config.widthPresets.forEachIndexed { idx, presetW ->
                    val isSelected = idx == config.selectedWidthIndex
                    WidthBarPresetButton(
                        widthPt = presetW,
                        minWidthPt = penType.minWidthPt,
                        maxWidthPt = penType.maxWidthPt,
                        colorArgb = config.colorForSlot(idx) ?: currentColorArgb,
                        lineStyle = if (penType == PenType.HIGHLIGHTER) StrokeLineStyle.SOLID else config.lineStyleForSlot(idx),
                        selected = isSelected,
                        onClick = {
                            if (isSelected) {
                                editingWidthSlot = idx
                            } else {
                                onSelectWidthSlot(idx)
                            }
                        },
                        onLongClick = { editingWidthSlot = idx }
                    )
                }

                HorizontalDivider(modifier = Modifier.width(26.dp))

                // Color Palette Dots
                Column(
                    modifier = Modifier
                        .height(140.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    config.paletteColors.forEach { argb ->
                        PaletteDot(
                            argb = argb,
                            selected = argb == currentColorArgb,
                            onClick = { onSelectColor(argb) },
                            onLongClick = { onRemovePaletteColor(argb) }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { showPaletteDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "パレット追加・削除",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (isEyedropperActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable(onClick = onToggleEyedropper),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Colorize,
                        contentDescription = "スポイトで色を取得",
                        tint = if (isEyedropperActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { isVertical = !isVertical },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.ScreenRotationAlt,
                        contentDescription = "縦横切替",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }

    // Dialog to customize one of the 3 preset slots (width + color + line style)
    if (editingWidthSlot in config.widthPresets.indices) {
        var sliderVal by remember(editingWidthSlot, penType) {
            mutableFloatStateOf(
                config.widthPresets[editingWidthSlot].coerceIn(penType.minWidthPt, penType.maxWidthPt)
            )
        }
        var slotColor by remember(editingWidthSlot, penType) {
            mutableStateOf<Int?>(config.colorForSlot(editingWidthSlot))
        }
        var slotLineStyle by remember(editingWidthSlot, penType) {
            mutableStateOf(
                if (penType == PenType.HIGHLIGHTER) StrokeLineStyle.SOLID
                else config.lineStyleForSlot(editingWidthSlot)
            )
        }
        val previewColorArgb = slotColor ?: currentColorArgb
        AlertDialog(
            onDismissRequest = { editingWidthSlot = -1 },
            title = { Text("${penType.labelJa} プリセット ${editingWidthSlot + 1}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${"%.1f".format(sliderVal)} pt", style = MaterialTheme.typography.titleMedium)
                        Canvas(
                            modifier = Modifier
                                .width(110.dp)
                                .height(24.dp)
                        ) {
                            val strokePx = (sliderVal * 1.4f).coerceIn(2f, 18f).dp.toPx()
                            val pe = when (slotLineStyle) {
                                StrokeLineStyle.SOLID -> null
                                StrokeLineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.6f, strokePx * 1.6f), 0f)
                                StrokeLineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1f, strokePx * 2.0f), 0f)
                            }
                            drawLine(
                                color = Color(previewColorArgb),
                                start = Offset(6f, size.height * 0.5f),
                                end = Offset(size.width - 6f, size.height * 0.5f),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                                pathEffect = pe
                            )
                        }
                    }
                    Slider(
                        value = sliderVal,
                        onValueChange = {
                            sliderVal = it
                            onUpdatePresetSlot(editingWidthSlot, it, slotColor, slotLineStyle)
                        },
                        valueRange = penType.minWidthPt..penType.maxWidthPt
                    )

                    if (penType != PenType.HIGHLIGHTER) {
                        Text("線の種類", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            StrokeLineStyle.entries.forEach { style ->
                                val iconStr = when (style) {
                                    StrokeLineStyle.SOLID -> "━━"
                                    StrokeLineStyle.DASHED -> "━ ━"
                                    StrokeLineStyle.DOTTED -> "・・・"
                                }
                                FilterChip(
                                    selected = slotLineStyle == style,
                                    onClick = {
                                        slotLineStyle = style
                                        onUpdatePresetSlot(editingWidthSlot, sliderVal, slotColor, style)
                                    },
                                    label = { Text("$iconStr ${style.labelJa}") }
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("保存する色", style = MaterialTheme.typography.labelLarge)
                        TextButton(
                            onClick = {
                                slotColor = currentColorArgb
                                val curStyle = if (penType == PenType.HIGHLIGHTER) StrokeLineStyle.SOLID else currentLineStyle
                                slotLineStyle = curStyle
                                sliderVal = currentWidthPt.coerceIn(penType.minWidthPt, penType.maxWidthPt)
                                onUpdatePresetSlot(editingWidthSlot, sliderVal, slotColor, curStyle)
                            }
                        ) {
                            Text("現在のペンを取込")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = slotColor == null,
                            onClick = {
                                slotColor = null
                                onUpdatePresetSlot(editingWidthSlot, sliderVal, null, slotLineStyle)
                            },
                            label = { Text("色固定なし") }
                        )
                        val candidateColors = (config.paletteColors + customColors + if (penType == PenType.HIGHLIGHTER) {
                            DefaultPalettes.highlighterColors
                        } else {
                            DefaultPalettes.penColors
                        }).distinct()
                        candidateColors.forEach { argb ->
                            PaletteDot(
                                argb = argb,
                                selected = slotColor == argb,
                                onClick = {
                                    slotColor = argb
                                    onUpdatePresetSlot(editingWidthSlot, sliderVal, argb, slotLineStyle)
                                },
                                onLongClick = {}
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { editingWidthSlot = -1 }) { Text("完了") }
            }
        )
    }

    // Dialog to add / delete colors in the current pen's palette
    if (showPaletteDialog) {
        PaletteManagerDialog(
            penType = penType,
            currentPalette = config.paletteColors,
            initialColorArgb = currentColorArgb,
            onDismiss = { showPaletteDialog = false },
            onAddColor = { argb ->
                onAddPaletteColor(argb)
            },
            onRemoveColor = { argb ->
                onRemovePaletteColor(argb)
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WidthBarPresetButton(
    widthPt: Float,
    minWidthPt: Float,
    maxWidthPt: Float,
    colorArgb: Int,
    lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }

    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(width = if (selected) 1.5.dp else 0.8.dp, color = borderColor, shape = RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        val ratio = ((widthPt - minWidthPt) / (maxWidthPt - minWidthPt).coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        val strokeDp = (1.6f + ratio * 5.2f)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Canvas(modifier = Modifier.size(width = 24.dp, height = 14.dp)) {
                val strokePx = strokeDp.dp.toPx()
                val pe = when (lineStyle) {
                    StrokeLineStyle.SOLID -> null
                    StrokeLineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.0f, strokePx * 1.4f), 0f)
                    StrokeLineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1f, strokePx * 1.8f), 0f)
                }
                drawLine(
                    color = Color(colorArgb),
                    start = Offset(2f, size.height * 0.5f),
                    end = Offset(size.width - 2f, size.height * 0.5f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = pe
                )
            }
            Text(
                text = "%.1f".format(widthPt),
                fontSize = 8.sp,
                lineHeight = 9.sp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaletteDot(
    argb: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(25.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color(0x44000000),
                shape = CircleShape
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteManagerDialog(
    penType: PenType,
    currentPalette: List<Int>,
    initialColorArgb: Int,
    onDismiss: () -> Unit,
    onAddColor: (Int) -> Unit,
    onRemoveColor: (Int) -> Unit
) {
    val hsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val previewArgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${penType.labelJa}のパレット編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("現在のパレット（×で削除・長押しでも削除可）", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    currentPalette.forEach { argb ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(1.dp, Color(0x44000000), CircleShape)
                                )
                                IconButton(
                                    onClick = { onRemoveColor(argb) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "削除", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text("おすすめカラーから追加", style = MaterialTheme.typography.labelMedium)
                val presets = if (penType == PenType.HIGHLIGHTER) {
                    DefaultPalettes.highlighterColors
                } else {
                    DefaultPalettes.penColors
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(1.dp, Color(0x44000000), CircleShape)
                                .clickable { onAddColor(argb) }
                        )
                    }
                }

                HorizontalDivider()

                Text("カスタムカラーを作って追加", style = MaterialTheme.typography.labelMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(previewArgb))
                            .border(1.dp, Color(0x44000000), CircleShape)
                    )
                    Text(String.format("#%06X", 0xFFFFFF and previewArgb), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { onAddColor(previewArgb) }) {
                        Text("追加")
                    }
                }
                Text("色相: ${hue.roundToInt()}°", style = MaterialTheme.typography.labelSmall)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
                Text("彩度: ${(sat * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)
                Text("明度: ${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(value = value, onValueChange = { value = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}
