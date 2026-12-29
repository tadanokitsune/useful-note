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

/**
 * iOS-style Lasso vector icon (oval rope loop + knot + trailing cord),
 * unified across iOS, Android, and Web.
 */
val LassoVectorIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "LassoVectorIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Main lasso oval loop
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(7f, 16.5f)
            curveTo(3.8f, 15.2f, 2.5f, 12.6f, 3.2f, 9.7f)
            curveTo(4.0f, 6.2f, 8.2f, 4.0f, 13.0f, 4.5f)
            curveTo(17.8f, 5.0f, 21.2f, 8.0f, 20.5f, 11.6f)
            curveTo(19.9f, 14.8f, 16.1f, 17.0f, 11.4f, 16.8f)
        }
        // Small knot ring at lower-left
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(9.0f, 16.6f)
            curveTo(9.0f, 17.7f, 8.1f, 18.6f, 7.0f, 18.6f)
            curveTo(5.9f, 18.6f, 5.0f, 17.7f, 5.0f, 16.6f)
            curveTo(5.0f, 15.5f, 5.9f, 14.6f, 7.0f, 14.6f)
            curveTo(8.1f, 14.6f, 9.0f, 15.5f, 9.0f, 16.6f)
            close()
        }
        // Trailing rope tail curving down-right
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(7.0f, 18.6f)
            curveTo(7.2f, 20.4f, 8.9f, 21.4f, 10.8f, 20.8f)
            curveTo(11.9f, 20.4f, 12.6f, 19.8f, 13.2f, 19.3f)
        }
    }.build()
}

