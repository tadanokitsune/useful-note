package com.usefulnote.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

private enum class CropDragHandle {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT,
    LEFT, RIGHT, TOP, BOTTOM, MOVE
}

/**
 * Interactive image cropping dialog with draggable corner/edge handles, rule-of-thirds overlay,
 * and quick aspect-ratio presets (Free, 1:1, 4:3, 16:9).
 */
@Composable
fun ImageCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onConfirmCrop: (leftFrac: Float, topFrac: Float, rightFrac: Float, bottomFrac: Float) -> Unit
) {
    var left by remember { mutableFloatStateOf(0.05f) }
    var top by remember { mutableFloatStateOf(0.05f) }
    var right by remember { mutableFloatStateOf(0.95f) }
    var bottom by remember { mutableFloatStateOf(0.95f) }
    var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

    val imageAspect = remember(bitmap) {
        (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 2.8f)
    }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    fun applyAspectPreset(targetRatio: Float) {
        // targetRatio = (cropW * imgW) / (cropH * imgH) => (cropW / cropH) = targetRatio / imageAspect
        val normRatio = targetRatio / imageAspect
        val w: Float
        val h: Float
        if (normRatio >= 1f) {
            w = 0.90f
            h = (w / normRatio).coerceIn(0.12f, 0.90f)
        } else {
            h = 0.90f
            w = (h * normRatio).coerceIn(0.12f, 0.90f)
        }
        left = (1f - w) * 0.5f
        right = left + w
        top = (1f - h) * 0.5f
        bottom = top + h
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("画像をトリミング") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "四隅や辺をドラッグして切り抜き範囲を調整できます",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(onClick = {
                        left = 0f; top = 0f; right = 1f; bottom = 1f
                    }, label = { Text("全体") })
                    AssistChip(onClick = { applyAspectPreset(1f) }, label = { Text("1:1") })
                    AssistChip(onClick = { applyAspectPreset(4f / 3f) }, label = { Text("4:3") })
                    AssistChip(onClick = { applyAspectPreset(16f / 9f) }, label = { Text("16:9") })
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 340.dp)
                        .aspectRatio(imageAspect, matchHeightConstraintsFirst = false)
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "トリミング対象画像",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val lx = left * w
                                        val rx = right * w
                                        val ty = top * h
                                        val by = bottom * h
                                        val cornerTol = min(w, h) * 0.14f
                                        val edgeTol = min(w, h) * 0.10f

                                        activeHandle = when {
                                            hypot(pos.x - lx, pos.y - ty) <= cornerTol -> CropDragHandle.TOP_LEFT
                                            hypot(pos.x - rx, pos.y - ty) <= cornerTol -> CropDragHandle.TOP_RIGHT
                                            hypot(pos.x - lx, pos.y - by) <= cornerTol -> CropDragHandle.BOTTOM_LEFT
                                            hypot(pos.x - rx, pos.y - by) <= cornerTol -> CropDragHandle.BOTTOM_RIGHT
                                            abs(pos.x - lx) <= edgeTol && pos.y in ty..by -> CropDragHandle.LEFT
                                            abs(pos.x - rx) <= edgeTol && pos.y in ty..by -> CropDragHandle.RIGHT
                                            abs(pos.y - ty) <= edgeTol && pos.x in lx..rx -> CropDragHandle.TOP
                                            abs(pos.y - by) <= edgeTol && pos.x in lx..rx -> CropDragHandle.BOTTOM
                                            pos.x in lx..rx && pos.y in ty..by -> CropDragHandle.MOVE
                                            else -> CropDragHandle.NONE
                                        }
                                    },
                                    onDragEnd = { activeHandle = CropDragHandle.NONE },
                                    onDragCancel = { activeHandle = CropDragHandle.NONE },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val dx = dragAmount.x / w
                                        val dy = dragAmount.y / h
                                        val minSpan = 0.08f

                                        when (activeHandle) {
                                            CropDragHandle.TOP_LEFT -> {
                                                left = (left + dx).coerceIn(0f, right - minSpan)
                                                top = (top + dy).coerceIn(0f, bottom - minSpan)
                                            }
                                            CropDragHandle.TOP_RIGHT -> {
                                                right = (right + dx).coerceIn(left + minSpan, 1f)
                                                top = (top + dy).coerceIn(0f, bottom - minSpan)
                                            }
                                            CropDragHandle.BOTTOM_LEFT -> {
                                                left = (left + dx).coerceIn(0f, right - minSpan)
                                                bottom = (bottom + dy).coerceIn(top + minSpan, 1f)
                                            }
                                            CropDragHandle.BOTTOM_RIGHT -> {
                                                right = (right + dx).coerceIn(left + minSpan, 1f)
                                                bottom = (bottom + dy).coerceIn(top + minSpan, 1f)
                                            }
                                            CropDragHandle.LEFT -> {
                                                left = (left + dx).coerceIn(0f, right - minSpan)
                                            }
                                            CropDragHandle.RIGHT -> {
                                                right = (right + dx).coerceIn(left + minSpan, 1f)
                                            }
                                            CropDragHandle.TOP -> {
                                                top = (top + dy).coerceIn(0f, bottom - minSpan)
                                            }
                                            CropDragHandle.BOTTOM -> {
                                                bottom = (bottom + dy).coerceIn(top + minSpan, 1f)
                                            }
                                            CropDragHandle.MOVE -> {
                                                val cw = right - left
                                                val ch = bottom - top
                                                val nl = (left + dx).coerceIn(0f, 1f - cw)
                                                val nt = (top + dy).coerceIn(0f, 1f - ch)
                                                left = nl
                                                right = nl + cw
                                                top = nt
                                                bottom = nt + ch
                                            }
                                            CropDragHandle.NONE -> Unit
                                        }
                                    }
                                )
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val lx = left * w
                        val rx = right * w
                        val ty = top * h
                        val by = bottom * h
                        val scrim = Color(0x88000000)

                        // Dark scrim outside crop region
                        drawRect(scrim, Offset(0f, 0f), Size(w, ty))
                        drawRect(scrim, Offset(0f, by), Size(w, (h - by).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(0f, ty), Size(lx, (by - ty).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(rx, ty), Size((w - rx).coerceAtLeast(0f), (by - ty).coerceAtLeast(0f)))

                        // Crop rectangle border
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(lx, ty),
                            size = Size((rx - lx).coerceAtLeast(1f), (by - ty).coerceAtLeast(1f)),
                            style = Stroke(width = 2.5f)
                        )

                        // Subtle rule-of-thirds grid
                        val gridColor = Color(0x66FFFFFF)
                        val thirdW = (rx - lx) / 3f
                        val thirdH = (by - ty) / 3f
                        for (i in 1..2) {
                            drawLine(gridColor, Offset(lx + thirdW * i, ty), Offset(lx + thirdW * i, by), 1f)
                            drawLine(gridColor, Offset(lx, ty + thirdH * i), Offset(rx, ty + thirdH * i), 1f)
                        }

                        // Corner handles
                        val handleRadius = 9f
                        val accent = Color(0xFF3B82F6)
                        listOf(
                            Offset(lx, ty),
                            Offset(rx, ty),
                            Offset(lx, by),
                            Offset(rx, by)
                        ).forEach { pt ->
                            drawCircle(Color.White, radius = handleRadius, center = pt)
                            drawCircle(accent, radius = handleRadius - 2.5f, center = pt)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirmCrop(left, top, right, bottom) }) {
                Text("トリミング適用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("キャンセル") }
        }
    )
}
