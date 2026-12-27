package com.usefulnote.app.engine

import com.usefulnote.app.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class RecognizedShapeKind(val labelJa: String) {
    LINE("直線"),
    CURVE("曲線"),
    CIRCLE("円"),
    ELLIPSE("楕円"),
    RECTANGLE("四角形")
}

data class RecognizedShape(
    val kind: RecognizedShapeKind,
    val points: List<StrokePoint>,
    val startX: Float,
    val startY: Float,
    val controlX: Float = 0f,
    val controlY: Float = 0f,
    val baseWidth: Float = 2f
)

/**
 * Recognizes geometric lines, smooth Bezier curves, circles/ellipses, and rectangles when the user
 * draws a stroke and holds their finger/stylus still for ~450ms.
 */
object ShapeRecognizer {

    fun recognize(rawPoints: List<StrokePoint>, baseWidth: Float): RecognizedShape? {
        if (rawPoints.size < 4) return null

        val pathLen = StrokeStabilizer.polylineLength(rawPoints)
        if (pathLen < 18f) return null

        val first = rawPoints.first()
        val last = rawPoints.last()
        val chordDist = hypot(last.x - first.x, last.y - first.y)

        // 1. Check if the stroke is a closed loop (Circle / Ellipse / Rectangle)
        val isClosed = chordDist < max(24f, pathLen * 0.20f) && pathLen > 45f
        if (isClosed) {
            tryRecognizeClosedShape(rawPoints, baseWidth)?.let { return it }
        }

        // 2. Open stroke: check straight line vs smooth quadratic Bezier curve
        if (chordDist < 12f) return null

        var maxDev = 0f
        var maxDevSigned = 0f
        var maxDevIdx = rawPoints.size / 2
        val ux = (last.x - first.x) / chordDist
        val uy = (last.y - first.y) / chordDist

        for (i in 1 until rawPoints.size - 1) {
            val px = rawPoints[i].x - first.x
            val py = rawPoints[i].y - first.y
            val cross = ux * py - uy * px // signed perpendicular distance
            val d = abs(cross)
            if (d > maxDev) {
                maxDev = d
                maxDevSigned = cross
                maxDevIdx = i
            }
        }

        // Straight line threshold: deviation < 9% of chord (or < 7pt) and path isn't super wiggly
        val linearity = chordDist / pathLen
        if (maxDev < max(7f, chordDist * 0.09f) && linearity > 0.90f) {
            val (snappedEndX, snappedEndY) = snapLineAngle(first.x, first.y, last.x, last.y)
            val linePts = generateLinePoints(first.x, first.y, snappedEndX, snappedEndY, baseWidth)
            return RecognizedShape(
                kind = RecognizedShapeKind.LINE,
                points = linePts,
                startX = first.x,
                startY = first.y,
                baseWidth = baseWidth
            )
        }

        // Smooth single-arch curve (Quadratic Bezier)
        // Compute quadratic Bezier control point so curve passes through maxDev point at t=0.5:
        // B(0.5) = 0.25*P0 + 0.5*C + 0.25*P2  =>  C = 2*M - 0.5*(P0 + P2)
        val midPt = rawPoints[maxDevIdx]
        val ctrlX = 2f * midPt.x - 0.5f * (first.x + last.x)
        val ctrlY = 2f * midPt.y - 0.5f * (first.y + last.y)

        val curvePts = generateQuadBezierPoints(
            first.x, first.y, ctrlX, ctrlY, last.x, last.y, baseWidth
        )
        return RecognizedShape(
            kind = RecognizedShapeKind.CURVE,
            points = curvePts,
            startX = first.x,
            startY = first.y,
            controlX = ctrlX,
            controlY = ctrlY,
            baseWidth = baseWidth
        )
    }

    /**
     * Allows live adjustment of a snapped line or curve while the user keeps dragging after snap.
     */
    fun adjustSnappedShape(shape: RecognizedShape, newEndX: Float, newEndY: Float): RecognizedShape {
        return when (shape.kind) {
            RecognizedShapeKind.LINE -> {
                val (sx, sy) = snapLineAngle(shape.startX, shape.startY, newEndX, newEndY)
                shape.copy(
                    points = generateLinePoints(shape.startX, shape.startY, sx, sy, shape.baseWidth)
                )
            }
            RecognizedShapeKind.CURVE -> {
                shape.copy(
                    points = generateQuadBezierPoints(
                        shape.startX, shape.startY,
                        shape.controlX, shape.controlY,
                        newEndX, newEndY,
                        shape.baseWidth
                    )
                )
            }
            else -> shape
        }
    }

    private fun tryRecognizeClosedShape(points: List<StrokePoint>, baseWidth: Float): RecognizedShape? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        val w = maxX - minX
        val h = maxY - minY
        if (w < 14f || h < 14f) return null

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = w * 0.5f
        val ry = h * 0.5f

        // Compare error against ellipse vs rectangle
        var ellipseErrSum = 0f
        var rectErrSum = 0f
        for (p in points) {
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            val rNorm = hypot(nx, ny)
            ellipseErrSum += abs(rNorm - 1f)

            val distToRect = min(
                min(abs(p.x - minX), abs(p.x - maxX)),
                min(abs(p.y - minY), abs(p.y - maxY))
            ) / max(rx, ry)
            rectErrSum += distToRect
        }

        val avgEllipseErr = ellipseErrSum / points.size
        val avgRectErr = rectErrSum / points.size

        if (avgRectErr < avgEllipseErr && avgRectErr < 0.16f) {
            val rectPts = generateRectPoints(minX, minY, maxX, maxY, baseWidth)
            return RecognizedShape(
                kind = RecognizedShapeKind.RECTANGLE,
                points = rectPts,
                startX = minX,
                startY = minY,
                baseWidth = baseWidth
            )
        }

        if (avgEllipseErr < 0.22f) {
            val aspect = min(rx, ry) / max(rx, ry)
            val isCircle = aspect > 0.84f
            val finalRx = if (isCircle) (rx + ry) * 0.5f else rx
            val finalRy = if (isCircle) (rx + ry) * 0.5f else ry
            val ellipsePts = generateEllipsePoints(cx, cy, finalRx, finalRy, baseWidth)
            return RecognizedShape(
                kind = if (isCircle) RecognizedShapeKind.CIRCLE else RecognizedShapeKind.ELLIPSE,
                points = ellipsePts,
                startX = cx,
                startY = cy,
                baseWidth = baseWidth
            )
        }

        return null
    }

    private fun snapLineAngle(x0: Float, y0: Float, x1: Float, y1: Float): Pair<Float, Float> {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)
        if (dist < 1f) return x1 to y1
        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        val nearest45 = (deg / 45.0).roundToInt() * 45.0
        if (abs(deg - nearest45) <= 6.0) {
            val rad = Math.toRadians(nearest45)
            return (x0 + dist * cos(rad).toFloat()) to (y0 + dist * sin(rad).toFloat())
        }
        return x1 to y1
    }

    fun generateLinePoints(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        width: Float
    ): List<StrokePoint> {
        val dist = hypot(x1 - x0, y1 - y0)
        val steps = max(2, (dist / 4f).toInt()).coerceAtMost(80)
        return List(steps + 1) { i ->
            val t = i.toFloat() / steps.toFloat()
            StrokePoint(
                x = x0 + (x1 - x0) * t,
                y = y0 + (y1 - y0) * t,
                pressure = 0.5f,
                width = width
            )
        }
    }

    fun generateQuadBezierPoints(
        x0: Float,
        y0: Float,
        cx: Float,
        cy: Float,
        x1: Float,
        y1: Float,
        width: Float
    ): List<StrokePoint> {
        val steps = 48
        return List(steps + 1) { i ->
            val t = i.toFloat() / steps.toFloat()
            val inv = 1f - t
            val x = inv * inv * x0 + 2f * inv * t * cx + t * t * x1
            val y = inv * inv * y0 + 2f * inv * t * cy + t * t * y1
            StrokePoint(x = x, y = y, pressure = 0.5f, width = width)
        }
    }

    private fun generateEllipsePoints(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        width: Float
    ): List<StrokePoint> {
        val steps = 72
        return List(steps + 1) { i ->
            val angle = (2.0 * PI * i / steps).toFloat()
            StrokePoint(
                x = cx + rx * cos(angle),
                y = cy + ry * sin(angle),
                pressure = 0.5f,
                width = width
            )
        }
    }

    private fun generateRectPoints(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        width: Float
    ): List<StrokePoint> {
        val corners = listOf(
            left to top,
            right to top,
            right to bottom,
            left to bottom,
            left to top
        )
        val out = mutableListOf<StrokePoint>()
        for (i in 0 until corners.size - 1) {
            val (x0, y0) = corners[i]
            val (x1, y1) = corners[i + 1]
            val seg = generateLinePoints(x0, y0, x1, y1, width)
            if (i > 0) out.addAll(seg.drop(1)) else out.addAll(seg)
        }
        return out
    }
}
