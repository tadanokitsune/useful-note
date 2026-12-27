package com.usefulnote.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom recognizable Eraser vector icon (tilted block eraser + base surface line),
 * replacing the broom-like CleaningServices icon.
 */
val EraserVectorIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "EraserVectorIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Outer tilted eraser body outline
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(16.24f, 3.56f)
            lineTo(20.44f, 7.76f)
            curveTo(21.22f, 8.54f, 21.22f, 9.81f, 20.44f, 10.59f)
            lineTo(11.15f, 19.88f)
            lineTo(6.34f, 19.88f)
            lineTo(3.56f, 17.10f)
            curveTo(2.78f, 16.32f, 2.78f, 15.05f, 3.56f, 14.27f)
            lineTo(13.41f, 4.42f)
            curveTo(14.19f, 3.64f, 15.46f, 3.64f, 16.24f, 3.56f)
            close()
        }
        // Filled upper sleeve part of the eraser (classic two-tone look)
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 0.28f
        ) {
            moveTo(9.2f, 8.6f)
            lineTo(15.4f, 14.8f)
            lineTo(20.4f, 9.8f)
            lineTo(14.2f, 3.6f)
            close()
        }
        // Divider line between eraser rubber and sleeve
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(9.2f, 8.6f)
            lineTo(15.4f, 14.8f)
        }
        // Bottom desk/erase line
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(11.15f, 19.88f)
            lineTo(20.5f, 19.88f)
        }
    }.build()
}
