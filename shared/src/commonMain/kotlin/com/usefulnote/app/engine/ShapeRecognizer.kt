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
    POLYLINE("折れ線"),
    ARROW("矢印"),
    QUADRATIC("放物線 (x²)"),
    CUBIC("3次曲線 (x³)"),
    SIN_WAVE("sin曲線"),
    COS_WAVE("cos曲線"),
    CURVE("曲線"),
    CIRCLE("円"),
    ELLIPSE("楕円"),
    TRIANGLE("三角形"),
    RECTANGLE("四角形")
}

data class RecognizedShape(
    val kind: RecognizedShapeKind,
    val points: List<StrokePoint>,
    val startX: Float,
    val startY: Float,
    val controlX: Float = 0f,
    val controlY: Float = 0f,
    val baseWidth: Float = 2f,
    val originalEndX: Float = 0f,
    val originalEndY: Float = 0f,
    val basePoints: List<StrokePoint> = points
)

/**
 * Recognizes geometric lines, polylines (折れ線), mathematical curves (parabola x², cubic x³, sin, cos),
 * smooth Bezier arcs, circles/ellipses, and rectangles when the user draws a stroke
 * and holds their finger/stylus still for ~450ms.
 */
object ShapeRecognizer {

    fun recognize(rawPoints: List<StrokePoint>, baseWidth: Float): RecognizedShape? {
        if (rawPoints.size < 4) return null

        val pathLen = StrokeStabilizer.polylineLength(rawPoints)
        if (pathLen < 18f) return null

        val first = rawPoints.first()
        val last = rawPoints.last()
        val chordDist = hypot(last.x - first.x, last.y - first.y)

        // 1. Check if the stroke is a closed loop (Triangle / Circle / Ellipse / Rectangle)
        val isClosed = chordDist < max(24f, pathLen * 0.20f) && pathLen > 45f
        if (isClosed) {
            tryRecognizeClosedShape(rawPoints, baseWidth)?.let { return it }
        }

        // 1b. Check for single-stroke arrow (straight shaft + sharp tip turnaround for arrowhead)
        tryRecognizeArrow(rawPoints, baseWidth)?.let { return it }

        // 2. Open stroke: check straight line first
        if (chordDist >= 12f) {
            var maxDev = 0f
            var maxDevIdx = rawPoints.size / 2
            val ux = (last.x - first.x) / chordDist
            val uy = (last.y - first.y) / chordDist

            for (i in 1 until rawPoints.size - 1) {
                val px = rawPoints[i].x - first.x
                val py = rawPoints[i].y - first.y
                val d = abs(ux * py - uy * px)
                if (d > maxDev) {
                    maxDev = d
                    maxDevIdx = i
                }
            }

            val linearity = chordDist / pathLen
            if (maxDev < max(6f, chordDist * 0.055f) && linearity > 0.90f) {
                val (snappedEndX, snappedEndY) = snapLineAngle(first.x, first.y, last.x, last.y)
                val linePts = generateLinePoints(first.x, first.y, snappedEndX, snappedEndY, baseWidth)
                return RecognizedShape(
                    kind = RecognizedShapeKind.LINE,
                    points = linePts,
                    startX = first.x,
                    startY = first.y,
                    baseWidth = baseWidth,
                    originalEndX = snappedEndX,
                    originalEndY = snappedEndY,
                    basePoints = linePts
                )
            }

            // 2. Try mathematical function curves (sin, cos, cubic x³, parabola x²) when stroke is mostly x-monotonic
            tryRecognizeMathFunction(rawPoints, baseWidth)?.let { return it }

            // 3. Check open sharp-cornered polyline (折れ線: L, V, Z, zigzag, multi-segment lines)
            tryRecognizePolyline(rawPoints, pathLen, baseWidth)?.let { return it }

            // 4. Fallback: smooth single-arch Quadratic Bezier curve (e.g. vertical or arbitrary arcs)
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
                baseWidth = baseWidth,
                originalEndX = last.x,
                originalEndY = last.y,
                basePoints = curvePts
            )
        }

        // Try math function first, then polyline even if start and end happen to be close
        tryRecognizeMathFunction(rawPoints, baseWidth)?.let { return it }
        return tryRecognizePolyline(rawPoints, pathLen, baseWidth)
    }

    private fun tryRecognizePolyline(
        rawPoints: List<StrokePoint>,
        pathLen: Float,
        baseWidth: Float
    ): RecognizedShape? {
        if (rawPoints.size < 6 || pathLen < 36f) return null
        val eps = max(8f, pathLen * 0.045f)
        val simplified = rdpSimplify(rawPoints, eps)
        if (simplified.size !in 3..7) return null

        // Every segment must have meaningful length
        for (i in 0 until simplified.size - 1) {
            val len = hypot(simplified[i + 1].x - simplified[i].x, simplified[i + 1].y - simplified[i].y)
            if (len < 16f) return null
        }

        // Check sharp bends at interior vertices (distinguishes intentional polyline corners from smooth curves)
        var sharpCornerCount = 0
        for (i in 1 until simplified.size - 1) {
            val ax = simplified[i].x - simplified[i - 1].x
            val ay = simplified[i].y - simplified[i - 1].y
            val bx = simplified[i + 1].x - simplified[i].x
            val by = simplified[i + 1].y - simplified[i].y
            val la = hypot(ax, ay).coerceAtLeast(1f)
            val lb = hypot(bx, by).coerceAtLeast(1f)
            val dot = ((ax * bx + ay * by) / (la * lb)).coerceIn(-1f, 1f)
            val turnDeg = kotlin.math.acos(dot.toDouble()) * 180.0 / PI
            if (turnDeg < 24.0 || turnDeg > 165.0) return null
            if (turnDeg >= 32.0) sharpCornerCount++
        }
        if (sharpCornerCount == 0) return null

        // Measure average perpendicular deviation of raw points from simplified polyline segments
        var errSum = 0f
        for (p in rawPoints) {
            var bestD = Float.POSITIVE_INFINITY
            for (i in 0 until simplified.size - 1) {
                val d = pointToSegmentDist(p.x, p.y, simplified[i].x, simplified[i].y, simplified[i + 1].x, simplified[i + 1].y)
                if (d < bestD) bestD = d
            }
            errSum += bestD
        }
        val meanErr = errSum / rawPoints.size
        if (meanErr > max(4.8f, pathLen * 0.022f)) return null

        // Build crisp polyline points
        val verts = simplified.map { it.x to it.y }
        val pts = generatePolylinePoints(verts, baseWidth)
        return RecognizedShape(
            kind = RecognizedShapeKind.POLYLINE,
            points = pts,
            startX = verts.first().first,
            startY = verts.first().second,
            baseWidth = baseWidth,
            originalEndX = verts.last().first,
            originalEndY = verts.last().second,
            basePoints = pts
        )
    }

    private fun generatePolylinePoints(vertices: List<Pair<Float, Float>>, baseWidth: Float): List<StrokePoint> {
        if (vertices.size < 2) return emptyList()
        val out = ArrayList<StrokePoint>()
        for (i in 0 until vertices.size - 1) {
            val seg = generateLinePoints(vertices[i].first, vertices[i].second, vertices[i + 1].first, vertices[i + 1].second, baseWidth)
            out.addAll(if (i == 0) seg else seg.drop(1))
        }
        return out
    }

    private fun pointToSegmentDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    private fun rdpSimplify(pts: List<StrokePoint>, eps: Float): List<StrokePoint> {
        if (pts.size <= 2) return pts
        var maxD = 0f
        var idx = 0
        val a = pts.first()
        val b = pts.last()
        for (i in 1 until pts.size - 1) {
            val d = pointToSegmentDist(pts[i].x, pts[i].y, a.x, a.y, b.x, b.y)
            if (d > maxD) {
                maxD = d
                idx = i
            }
        }
        return if (maxD > eps) {
            val left = rdpSimplify(pts.subList(0, idx + 1), eps)
            val right = rdpSimplify(pts.subList(idx, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    /**
     * Fits mathematical curves y = f(x):
     * - Parabola (x²): y = c0 + c1*u + c2*u²
     * - Cubic (x³):    y = c0 + c1*u + c2*u² + c3*u³
     * - Sine / Cosine: y = a*sin(ω*u) + b*cos(ω*u) + c
     * Picks the best-fitting model with parsimony bias so simple curves stay simple and
     * S-curves / waves snap cleanly to x³ / sin / cos.
     */
    private fun tryRecognizeMathFunction(rawPoints: List<StrokePoint>, baseWidth: Float): RecognizedShape? {
        if (rawPoints.size < 8) return null

        // Check x-monotonicity (allow small finger wobble backwards, require overall progression along X)
        val xStart = rawPoints.first().x
        val xEnd = rawPoints.last().x
        val xSpan = abs(xEnd - xStart)
        if (xSpan < 24f) return null

        val dir = if (xEnd >= xStart) 1f else -1f
        var monotonicSteps = 0
        for (i in 1 until rawPoints.size) {
            if ((rawPoints[i].x - rawPoints[i - 1].x) * dir >= -3.5f) {
                monotonicSteps++
            }
        }
        val monotonicRatio = monotonicSteps.toFloat() / (rawPoints.size - 1).toFloat()
        if (monotonicRatio < 0.80f) return null

        val minY = rawPoints.minOf { it.y }
        val maxY = rawPoints.maxOf { it.y }
        val ySpan = (maxY - minY).coerceAtLeast(1f)
        if (ySpan < 8f) return null

        val minX = min(xStart, xEnd)
        val maxX = max(xStart, xEnd)
        val rangeX = (maxX - minX).coerceAtLeast(1f)

        // Normalize u in [-1, 1] for numerically stable polynomial fitting
        val n = rawPoints.size
        val us = DoubleArray(n) { i -> 2.0 * (rawPoints[i].x - minX) / rangeX - 1.0 }
        val ys = DoubleArray(n) { i -> rawPoints[i].y.toDouble() }

        // Fit Quadratic (degree 2)
        val quadCoeffs = fitPolynomial(us, ys, degree = 2)
        val quadRmse = quadCoeffs?.let { evalPolyRmse(us, ys, it) } ?: Double.POSITIVE_INFINITY

        // Fit Cubic (degree 3)
        val cubicCoeffs = fitPolynomial(us, ys, degree = 3)
        val cubicRmse = cubicCoeffs?.let { evalPolyRmse(us, ys, it) } ?: Double.POSITIVE_INFINITY

        // Fit Sinusoid: y = a*sin(w*u) + b*cos(w*u) + c, where u in [-1, 1] (span = 2)
        val sinFit = fitSinusoid(us, ys)
        val sinRmse = sinFit?.rmse ?: Double.POSITIVE_INFINITY

        val normQuad = quadRmse / ySpan
        val normCubic = cubicRmse / ySpan
        val normSin = sinRmse / ySpan

        // Count local extrema in smoothed y to help distinguish waves vs cubic vs parabola
        val extremaCount = countSmoothedExtrema(ys)

        val chosenKind: RecognizedShapeKind
        val sampleCount = 72
        val fittedPoints: List<StrokePoint>

        // Decide best mathematical model:
        // 1) Sin/Cos wins if it fits well AND (has >=2 extrema / >=0.85 full cycles OR clearly beats cubic)
        val sinTotalCycles = sinFit?.let { (it.omega * 2.0) / (2.0 * PI) } ?: 0.0
        val preferSin = sinFit != null &&
            normSin < 0.14 &&
            sinTotalCycles >= 0.72 &&
            (
                (extremaCount >= 2 && normSin < normCubic * 0.92) ||
                    (sinTotalCycles >= 1.15 && normSin < normCubic * 1.05)
                )

        // 2) Cubic (x³) wins if it significantly improves over quadratic (inflection / S-shape)
        val preferCubic = !preferSin &&
            cubicCoeffs != null &&
            normCubic < 0.13 &&
            normCubic < normQuad * 0.68 &&
            abs(cubicCoeffs[3]) > ySpan * 0.08

        // 3) Quadratic (parabola x²) wins if it fits cleanly
        val preferQuad = !preferSin && !preferCubic &&
            quadCoeffs != null &&
            normQuad < 0.12

        when {
            preferSin -> {
                val sf = sinFit ?: return null
                // Distinguish sin vs cos by checking phase at the left endpoint (u = -1):
                // y(u) = A * sin(omega * (u + 1) + phase0) + c
                val u0 = -1.0
                val sinAtStart = sf.a * sin(sf.omega * u0) + sf.b * cos(sf.omega * u0)
                val amp = hypot(sf.a, sf.b).coerceAtLeast(1e-6)
                val normalizedStart = abs(sinAtStart / amp) // ~0 for sin, ~1 for cos
                chosenKind = if (normalizedStart > 0.58) RecognizedShapeKind.COS_WAVE else RecognizedShapeKind.SIN_WAVE

                fittedPoints = List(sampleCount + 1) { i ->
                    val frac = i.toDouble() / sampleCount
                    val x = xStart + (xEnd - xStart) * frac
                    val u = 2.0 * (x - minX) / rangeX - 1.0
                    val y = sf.a * sin(sf.omega * u) + sf.b * cos(sf.omega * u) + sf.c
                    StrokePoint(x = x.toFloat(), y = y.toFloat(), pressure = 0.5f, width = baseWidth)
                }
            }

            preferCubic -> {
                val cc = cubicCoeffs ?: return null
                chosenKind = RecognizedShapeKind.CUBIC
                fittedPoints = List(sampleCount + 1) { i ->
                    val frac = i.toDouble() / sampleCount
                    val x = xStart + (xEnd - xStart) * frac
                    val u = 2.0 * (x - minX) / rangeX - 1.0
                    val y = evalPoly(cc, u)
                    StrokePoint(x = x.toFloat(), y = y.toFloat(), pressure = 0.5f, width = baseWidth)
                }
            }

            preferQuad -> {
                val qc = quadCoeffs ?: return null
                chosenKind = RecognizedShapeKind.QUADRATIC
                fittedPoints = List(sampleCount + 1) { i ->
                    val frac = i.toDouble() / sampleCount
                    val x = xStart + (xEnd - xStart) * frac
                    val u = 2.0 * (x - minX) / rangeX - 1.0
                    val y = evalPoly(qc, u)
                    StrokePoint(x = x.toFloat(), y = y.toFloat(), pressure = 0.5f, width = baseWidth)
                }
            }

            else -> return null
        }

        val endPt = fittedPoints.last()
        return RecognizedShape(
            kind = chosenKind,
            points = fittedPoints,
            startX = fittedPoints.first().x,
            startY = fittedPoints.first().y,
            baseWidth = baseWidth,
            originalEndX = endPt.x,
            originalEndY = endPt.y,
            basePoints = fittedPoints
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
            RecognizedShapeKind.ARROW -> {
                val (sx, sy) = snapLineAngle(shape.startX, shape.startY, newEndX, newEndY)
                shape.copy(
                    points = generateArrowPoints(shape.startX, shape.startY, sx, sy, shape.baseWidth)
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
            RecognizedShapeKind.QUADRATIC,
            RecognizedShapeKind.CUBIC,
            RecognizedShapeKind.SIN_WAVE,
            RecognizedShapeKind.COS_WAVE -> {
                // Stretch/scale the snapped math curve from its start anchor toward the dragged finger
                val origDx = (shape.originalEndX - shape.startX)
                val scaleX = if (abs(origDx) > 10f) ((newEndX - shape.startX) / origDx).coerceIn(0.25f, 3.0f) else 1f
                val dyShift = newEndY - shape.originalEndY
                val stretched = shape.basePoints.mapIndexed { idx, p ->
                    val frac = idx.toFloat() / max(1, shape.basePoints.lastIndex).toFloat()
                    p.copy(
                        x = shape.startX + (p.x - shape.startX) * scaleX,
                        y = p.y + dyShift * frac
                    )
                }
                shape.copy(points = stretched)
            }
            else -> shape
        }
    }

    private data class SinusoidFit(
        val a: Double,
        val b: Double,
        val c: Double,
        val omega: Double,
        val rmse: Double
    )

    private fun fitSinusoid(us: DoubleArray, ys: DoubleArray): SinusoidFit? {
        var best: SinusoidFit? = null

        // Coarse grid search: omega in [0.7*PI .. 5.5*PI] for u in [-1, 1] (0.7 to 5.5 half-waves)
        val steps = 48
        val minW = 0.70 * PI
        val maxW = 5.50 * PI
        for (k in 0..steps) {
            val w = minW + (maxW - minW) * k / steps
            val candidate = solveSinusoidForOmega(us, ys, w) ?: continue
            if (best == null || candidate.rmse < best.rmse) {
                best = candidate
            }
        }

        // Local fine refinement around best omega
        val centerW = best?.omega ?: return null
        val stepSize = (maxW - minW) / steps
        for (k in -8..8) {
            val w = (centerW + stepSize * k / 8.0).coerceIn(minW, maxW)
            val candidate = solveSinusoidForOmega(us, ys, w) ?: continue
            if (candidate.rmse < best!!.rmse) {
                best = candidate
            }
        }
        return best
    }

    private fun solveSinusoidForOmega(us: DoubleArray, ys: DoubleArray, omega: Double): SinusoidFit? {
        val m = Array(3) { DoubleArray(3) }
        val rhs = DoubleArray(3)
        for (i in us.indices) {
            val s = sin(omega * us[i])
            val c = cos(omega * us[i])
            val y = ys[i]
            m[0][0] += s * s
            m[0][1] += s * c
            m[0][2] += s
            m[1][1] += c * c
            m[1][2] += c
            m[2][2] += 1.0
            rhs[0] += s * y
            rhs[1] += c * y
            rhs[2] += y
        }
        m[1][0] = m[0][1]
        m[2][0] = m[0][2]
        m[2][1] = m[1][2]

        val sol = solveLinearSystem(m, rhs) ?: return null
        val a = sol[0]
        val b = sol[1]
        val c = sol[2]
        var errSq = 0.0
        for (i in us.indices) {
            val pred = a * sin(omega * us[i]) + b * cos(omega * us[i]) + c
            val d = pred - ys[i]
            errSq += d * d
        }
        return SinusoidFit(a, b, c, omega, sqrt(errSq / us.size))
    }

    private fun fitPolynomial(us: DoubleArray, ys: DoubleArray, degree: Int): DoubleArray? {
        val dim = degree + 1
        val m = Array(dim) { DoubleArray(dim) }
        val rhs = DoubleArray(dim)

        val powCache = DoubleArray(2 * degree + 1)
        for (i in us.indices) {
            var p = 1.0
            for (k in 0..2 * degree) {
                powCache[k] = p
                p *= us[i]
            }
            for (r in 0 until dim) {
                rhs[r] += powCache[r] * ys[i]
                for (c in 0 until dim) {
                    m[r][c] += powCache[r + c]
                }
            }
        }
        return solveLinearSystem(m, rhs)
    }

    private fun evalPoly(coeffs: DoubleArray, u: Double): Double {
        var acc = 0.0
        var p = 1.0
        for (c in coeffs) {
            acc += c * p
            p *= u
        }
        return acc
    }

    private fun evalPolyRmse(us: DoubleArray, ys: DoubleArray, coeffs: DoubleArray): Double {
        var errSq = 0.0
        for (i in us.indices) {
            val d = evalPoly(coeffs, us[i]) - ys[i]
            errSq += d * d
        }
        return sqrt(errSq / us.size)
    }

    /**
     * Gaussian elimination with partial pivoting for small dense systems (3x3 / 4x4).
     */
    private fun solveLinearSystem(matrix: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
        val n = rhs.size
        val a = Array(n) { r -> matrix[r].copyOf() }
        val b = rhs.copyOf()

        for (col in 0 until n) {
            var pivot = col
            for (row in col + 1 until n) {
                if (abs(a[row][col]) > abs(a[pivot][col])) pivot = row
            }
            if (abs(a[pivot][col]) < 1e-9) return null
            if (pivot != col) {
                val tmpRow = a[col]; a[col] = a[pivot]; a[pivot] = tmpRow
                val tmpVal = b[col]; b[col] = b[pivot]; b[pivot] = tmpVal
            }
            val diag = a[col][col]
            for (row in col + 1 until n) {
                val factor = a[row][col] / diag
                for (k in col until n) {
                    a[row][k] -= factor * a[col][k]
                }
                b[row] -= factor * b[col]
            }
        }

        val x = DoubleArray(n)
        for (row in n - 1 downTo 0) {
            var sum = b[row]
            for (k in row + 1 until n) {
                sum -= a[row][k] * x[k]
            }
            x[row] = sum / a[row][row]
        }
        return x
    }

    private fun countSmoothedExtrema(ys: DoubleArray): Int {
        if (ys.size < 7) return 0
        // Simple 3-point moving average to ignore noise
        val smooth = DoubleArray(ys.size) { i ->
            val l = ys[max(0, i - 1)]
            val m = ys[i]
            val r = ys[min(ys.lastIndex, i + 1)]
            (l + 2.0 * m + r) * 0.25
        }
        val minY = smooth.minOrNull() ?: 0.0
        val maxY = smooth.maxOrNull() ?: 0.0
        val threshold = (maxY - minY) * 0.06
        var count = 0
        var lastDir = 0
        var lastVal = smooth[0]
        for (i in 1 until smooth.size) {
            val diff = smooth[i] - lastVal
            if (abs(diff) >= threshold) {
                val dir = if (diff > 0) 1 else -1
                if (lastDir != 0 && dir != lastDir) {
                    count++
                }
                lastDir = dir
                lastVal = smooth[i]
            }
        }
        return count
    }

    private fun tryRecognizeArrow(points: List<StrokePoint>, baseWidth: Float): RecognizedShape? {
        if (points.size < 8) return null
        val first = points.first()

        // Find the farthest point from start (candidate arrow tip)
        var tipIdx = -1
        var maxDist = 0f
        for (i in 3 until points.size - 2) {
            val d = hypot(points[i].x - first.x, points[i].y - first.y)
            if (d > maxDist) {
                maxDist = d
                tipIdx = i
            }
        }
        if (tipIdx == -1 || maxDist < 36f) return null
        // Tip must occur after at least 45% of the points and leave a tail for the arrowhead
        val tipRatio = tipIdx.toFloat() / points.lastIndex.toFloat()
        if (tipRatio < 0.45f || tipRatio > 0.90f) return null

        val tip = points[tipIdx]
        val shaftPts = points.subList(0, tipIdx + 1)
        val shaftLen = StrokeStabilizer.polylineLength(shaftPts)
        if (maxDist / shaftLen.coerceAtLeast(1f) < 0.90f) return null

        // Verify shaft is straight
        val ux = (tip.x - first.x) / maxDist
        val uy = (tip.y - first.y) / maxDist
        var maxShaftDev = 0f
        for (i in 1 until tipIdx) {
            val px = points[i].x - first.x
            val py = points[i].y - first.y
            val d = abs(ux * py - uy * px)
            if (d > maxShaftDev) maxShaftDev = d
        }
        if (maxShaftDev > max(8f, maxDist * 0.09f)) return null

        // Verify tail reverses back from the tip like an arrowhead (distance from tip > 8pt, moves back toward start)
        val tailPts = points.subList(tipIdx, points.size)
        val tailLen = StrokeStabilizer.polylineLength(tailPts)
        if (tailLen < 10f || tailLen > maxDist * 0.95f) return null

        val last = points.last()
        val backDot = (last.x - tip.x) * (-ux) + (last.y - tip.y) * (-uy)
        if (backDot < 6f) return null

        val (snappedTipX, snappedTipY) = snapLineAngle(first.x, first.y, tip.x, tip.y)
        val arrowPts = generateArrowPoints(first.x, first.y, snappedTipX, snappedTipY, baseWidth)
        return RecognizedShape(
            kind = RecognizedShapeKind.ARROW,
            points = arrowPts,
            startX = first.x,
            startY = first.y,
            baseWidth = baseWidth,
            originalEndX = snappedTipX,
            originalEndY = snappedTipY,
            basePoints = arrowPts
        )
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
        val maxR = max(rx, ry).coerceAtLeast(1f)

        // Check Triangle candidate: 3 farthest vertices
        val triVerts = findTriangleVertices(points)
        val avgTriErr = if (triVerts != null) {
            val (v0, v1, v2) = triVerts
            var sum = 0f
            for (p in points) {
                val d0 = distToSeg(p.x, p.y, v0.x, v0.y, v1.x, v1.y)
                val d1 = distToSeg(p.x, p.y, v1.x, v1.y, v2.x, v2.y)
                val d2 = distToSeg(p.x, p.y, v2.x, v2.y, v0.x, v0.y)
                sum += min(d0, min(d1, d2)) / maxR
            }
            sum / points.size
        } else {
            Float.POSITIVE_INFINITY
        }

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
            ) / maxR
            rectErrSum += distToRect
        }

        val avgEllipseErr = ellipseErrSum / points.size
        val avgRectErr = rectErrSum / points.size

        if (triVerts != null && avgTriErr < avgRectErr * 0.85f && avgTriErr < avgEllipseErr * 0.85f && avgTriErr < 0.14f) {
            val triPts = generateTrianglePoints(triVerts.first, triVerts.second, triVerts.third, baseWidth)
            return RecognizedShape(
                kind = RecognizedShapeKind.TRIANGLE,
                points = triPts,
                startX = cx,
                startY = cy,
                baseWidth = baseWidth
            )
        }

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

    private fun findTriangleVertices(points: List<StrokePoint>): Triple<StrokePoint, StrokePoint, StrokePoint>? {
        if (points.size < 6) return null
        val v0 = points.first()
        var v1 = v0
        var maxD1 = 0f
        for (p in points) {
            val d = hypot(p.x - v0.x, p.y - v0.y)
            if (d > maxD1) {
                maxD1 = d
                v1 = p
            }
        }
        if (maxD1 < 16f) return null
        // Re-pick v0 as farthest from v1 so v0-v1 is a true long edge
        var bestV0 = v0
        var maxD0 = 0f
        for (p in points) {
            val d = hypot(p.x - v1.x, p.y - v1.y)
            if (d > maxD0) {
                maxD0 = d
                bestV0 = p
            }
        }
        // Pick v2 as point maximizing perpendicular distance to v0-v1
        var v2 = bestV0
        var maxD2 = 0f
        for (p in points) {
            val d = distToSeg(p.x, p.y, bestV0.x, bestV0.y, v1.x, v1.y)
            if (d > maxD2) {
                maxD2 = d
                v2 = p
            }
        }
        if (maxD2 < maxD0 * 0.28f) return null
        return Triple(bestV0, v1, v2)
    }

    private fun distToSeg(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
    }

    fun generateArrowPoints(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        width: Float
    ): List<StrokePoint> {
        val shaft = generateLinePoints(x0, y0, x1, y1, width)
        val angle = atan2(y1 - y0, x1 - x0)
        val len = hypot(x1 - x0, y1 - y0)
        val headLen = (len * 0.18f).coerceIn(11f, 24f)
        val wingAngle = com.usefulnote.app.model.degToRad(150.0).toFloat()

        val w1x = x1 + headLen * cos(angle + wingAngle)
        val w1y = y1 + headLen * sin(angle + wingAngle)
        val w2x = x1 + headLen * cos(angle - wingAngle)
        val w2y = y1 + headLen * sin(angle - wingAngle)

        val out = mutableListOf<StrokePoint>()
        out.addAll(shaft)
        out.addAll(generateLinePoints(x1, y1, w1x, w1y, width).drop(1))
        out.addAll(generateLinePoints(w1x, w1y, x1, y1, width).drop(1))
        out.addAll(generateLinePoints(x1, y1, w2x, w2y, width).drop(1))
        return out
    }

    private fun generateTrianglePoints(
        v0: StrokePoint,
        v1: StrokePoint,
        v2: StrokePoint,
        width: Float
    ): List<StrokePoint> {
        val out = mutableListOf<StrokePoint>()
        out.addAll(generateLinePoints(v0.x, v0.y, v1.x, v1.y, width))
        out.addAll(generateLinePoints(v1.x, v1.y, v2.x, v2.y, width).drop(1))
        out.addAll(generateLinePoints(v2.x, v2.y, v0.x, v0.y, width).drop(1))
        return out
    }

    private fun snapLineAngle(x0: Float, y0: Float, x1: Float, y1: Float): Pair<Float, Float> {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)
        if (dist < 1f) return x1 to y1
        val deg = com.usefulnote.app.model.radToDeg(atan2(dy.toDouble(), dx.toDouble()))
        val nearest45 = (deg / 45.0).roundToInt() * 45.0
        if (abs(deg - nearest45) <= 6.0) {
            val rad = com.usefulnote.app.model.degToRad(nearest45)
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

    /**
     * Magnetically snaps the start and/or end point of a recognized straight line (or arrow)
     * to nearby endpoints of existing lines/shapes on the page so axes, triangles, and polygons
     * connect cleanly without gaps.
     */
    fun snapLineToExistingEndpoints(
        shape: RecognizedShape,
        existingStrokes: List<com.usefulnote.app.model.Stroke>,
        baseWidth: Float,
        snapRadiusPt: Float = 16f
    ): RecognizedShape {
        if (shape.kind != RecognizedShapeKind.LINE || shape.points.size < 2) return shape
        val start = shape.points.first()
        val end = shape.points.last()

        val candidateEndpoints = mutableListOf<Pair<Float, Float>>()
        for (s in existingStrokes) {
            if (s.points.size < 2) continue
            if (s.isShapeSnapped || s.points.size <= 30) {
                candidateEndpoints.add(s.points.first().x to s.points.first().y)
                candidateEndpoints.add(s.points.last().x to s.points.last().y)
            }
        }
        if (candidateEndpoints.isEmpty()) return shape

        fun findNearest(x: Float, y: Float): Pair<Float, Float>? {
            var best: Pair<Float, Float>? = null
            var bestDist = snapRadiusPt
            for (pt in candidateEndpoints) {
                val d = hypot(pt.first - x, pt.second - y)
                if (d < bestDist) {
                    bestDist = d
                    best = pt
                }
            }
            return best
        }

        val snappedStart = findNearest(start.x, start.y)
        val snappedEnd = findNearest(end.x, end.y)
        if (snappedStart == null && snappedEnd == null) return shape

        val sx = snappedStart?.first ?: start.x
        val sy = snappedStart?.second ?: start.y
        val ex = snappedEnd?.first ?: end.x
        val ey = snappedEnd?.second ?: end.y
        if (hypot(ex - sx, ey - sy) < 4f) return shape

        return shape.copy(
            startX = sx,
            startY = sy,
            points = generateLinePoints(sx, sy, ex, ey, baseWidth)
        )
    }

    /**
     * Detects a rapid back-and-forth scribble ("スクラッチ消し") gesture over existing handwriting.
     * Evaluates in screen-visual coordinates (points * visualScale) so recognition feels consistent
     * whether zoomed out (e.g. 50%) or zoomed in (e.g. 400%-600%).
     */
    fun isScratchOutGesture(points: List<StrokePoint>, visualScale: Float = 1f): Boolean {
        if (points.size < 14) return false
        val s = visualScale.coerceAtLeast(0.25f)

        // Subsample points with minimum spacing of 4.5 screen pt/dp to ignore finger/stylus micro-jitter
        val verts = mutableListOf<Pair<Float, Float>>()
        verts.add(points.first().x * s to points.first().y * s)
        for (i in 1 until points.size) {
            val prev = verts.last()
            val cx = points[i].x * s
            val cy = points[i].y * s
            if (hypot(cx - prev.first, cy - prev.second) >= 4.5f) {
                verts.add(cx to cy)
            }
        }
        if (verts.size < 6) return false

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var totalLen = 0f

        for (i in verts.indices) {
            val p = verts[i]
            if (p.first < minX) minX = p.first
            if (p.second < minY) minY = p.second
            if (p.first > maxX) maxX = p.first
            if (p.second > maxY) maxY = p.second
            if (i > 0) {
                totalLen += hypot(p.first - verts[i - 1].first, p.second - verts[i - 1].second)
            }
        }

        val diag = hypot(maxX - minX, maxY - minY)
        if (diag < 14f || diag > 240f || totalLen < 48f) return false
        val density = totalLen / diag
        if (density < 2.4f) return false

        // Count sharp direction reversals (angle > ~123 degrees, cos < -0.55)
        var reversals = 0
        var prevUx = 0f
        var prevUy = 0f
        var hasPrevDir = false
        for (i in 1 until verts.size) {
            val dx = verts[i].first - verts[i - 1].first
            val dy = verts[i].second - verts[i - 1].second
            val segLen = hypot(dx, dy)
            if (segLen < 3.5f) continue
            val ux = dx / segLen
            val uy = dy / segLen
            if (hasPrevDir) {
                val dot = prevUx * ux + prevUy * uy
                if (dot < -0.55f) {
                    reversals++
                    prevUx = ux
                    prevUy = uy
                }
            } else {
                prevUx = ux
                prevUy = uy
                hasPrevDir = true
            }
        }
        return reversals >= 4 || (reversals >= 3 && density >= 3.0f)
    }

    fun isClosedShape(kind: RecognizedShapeKind): Boolean = when (kind) {
        RecognizedShapeKind.CIRCLE,
        RecognizedShapeKind.ELLIPSE,
        RecognizedShapeKind.TRIANGLE,
        RecognizedShapeKind.RECTANGLE -> true
        else -> false
    }

    /**
     * Extracts draggable vertex/corner control points right after a shape is snapped so the user
     * can immediately fine-tune size, aspect, or angle by dragging any vertex.
     */
    fun extractControlVertices(
        kind: RecognizedShapeKind,
        points: List<StrokePoint>
    ): List<Pair<Float, Float>> {
        if (points.size < 2) return emptyList()
        return when (kind) {
            RecognizedShapeKind.LINE, RecognizedShapeKind.ARROW -> {
                listOf(
                    points.first().x to points.first().y,
                    points.last().x to points.last().y
                )
            }
            RecognizedShapeKind.POLYLINE -> {
                rdpSimplify(points, 1.5f).map { it.x to it.y }
            }
            RecognizedShapeKind.RECTANGLE, RecognizedShapeKind.CIRCLE, RecognizedShapeKind.ELLIPSE -> {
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
                listOf(
                    minX to minY,
                    maxX to minY,
                    maxX to maxY,
                    minX to maxY
                )
            }
            RecognizedShapeKind.TRIANGLE -> {
                // Sample 3 corners: start, point farthest from start, point farthest from segment(v0, v1)
                val v0 = points.first()
                var v1 = points[points.size / 3]
                var maxD1 = -1f
                for (p in points) {
                    val d = hypot(p.x - v0.x, p.y - v0.y)
                    if (d > maxD1) {
                        maxD1 = d
                        v1 = p
                    }
                }
                var v2 = points[(points.size * 2) / 3]
                var maxD2 = -1f
                val dx = v1.x - v0.x
                val dy = v1.y - v0.y
                val segLen = hypot(dx, dy).coerceAtLeast(1f)
                for (p in points) {
                    val perp = abs((p.x - v0.x) * dy - (p.y - v0.y) * dx) / segLen
                    if (perp > maxD2) {
                        maxD2 = perp
                        v2 = p
                    }
                }
                listOf(v0.x to v0.y, v1.x to v1.y, v2.x to v2.y)
            }
            else -> emptyList()
        }
    }

    /**
     * Rebuilds a snapped shape's stroke points when the user drags one of its control vertices.
     */
    fun rebuildShapeFromVertexDrag(
        kind: RecognizedShapeKind,
        vertices: List<Pair<Float, Float>>,
        draggedIdx: Int,
        newX: Float,
        newY: Float,
        baseWidth: Float
    ): Pair<List<Pair<Float, Float>>, List<StrokePoint>> {
        if (draggedIdx !in vertices.indices) return vertices to emptyList()
        return when (kind) {
            RecognizedShapeKind.LINE -> {
                val updated = vertices.toMutableList()
                updated[draggedIdx] = newX to newY
                val pts = generateLinePoints(updated[0].first, updated[0].second, updated[1].first, updated[1].second, baseWidth)
                updated to pts
            }
            RecognizedShapeKind.POLYLINE -> {
                if (vertices.size < 2) return vertices to emptyList()
                val updated = vertices.toMutableList()
                updated[draggedIdx] = newX to newY
                updated to generatePolylinePoints(updated, baseWidth)
            }
            RecognizedShapeKind.ARROW -> {
                val updated = vertices.toMutableList()
                updated[draggedIdx] = newX to newY
                val sx = updated[0].first
                val sy = updated[0].second
                val ex = updated[1].first
                val ey = updated[1].second
                val shaft = generateLinePoints(sx, sy, ex, ey, baseWidth)
                val angle = atan2(ey - sy, ex - sx)
                val headLen = max(12f, baseWidth * 4.5f).coerceAtMost(hypot(ex - sx, ey - sy) * 0.45f)
                val wingAngle = (28.0 * PI / 180.0).toFloat()
                val lx = ex - headLen * cos(angle - wingAngle)
                val ly = ey - headLen * sin(angle - wingAngle)
                val rx = ex - headLen * cos(angle + wingAngle)
                val ry = ey - headLen * sin(angle + wingAngle)
                val out = ArrayList<StrokePoint>(shaft.size + 12)
                out.addAll(shaft)
                out.addAll(generateLinePoints(ex, ey, lx, ly, baseWidth).drop(1))
                out.addAll(generateLinePoints(lx, ly, ex, ey, baseWidth).drop(1))
                out.addAll(generateLinePoints(ex, ey, rx, ry, baseWidth).drop(1))
                updated to out
            }
            RecognizedShapeKind.TRIANGLE -> {
                if (vertices.size < 3) return vertices to emptyList()
                val updated = vertices.toMutableList()
                updated[draggedIdx] = newX to newY
                val out = ArrayList<StrokePoint>()
                out.addAll(generateLinePoints(updated[0].first, updated[0].second, updated[1].first, updated[1].second, baseWidth))
                out.addAll(generateLinePoints(updated[1].first, updated[1].second, updated[2].first, updated[2].second, baseWidth).drop(1))
                out.addAll(generateLinePoints(updated[2].first, updated[2].second, updated[0].first, updated[0].second, baseWidth).drop(1))
                updated to out
            }
            RecognizedShapeKind.RECTANGLE, RecognizedShapeKind.CIRCLE, RecognizedShapeKind.ELLIPSE -> {
                if (vertices.size < 4) return vertices to emptyList()
                val oppIdx = (draggedIdx + 2) % 4
                val opp = vertices[oppIdx]
                val l = min(newX, opp.first)
                val r = max(newX, opp.first).coerceAtLeast(l + 10f)
                val t = min(newY, opp.second)
                val b = max(newY, opp.second).coerceAtLeast(t + 10f)
                val updated = listOf(l to t, r to t, r to b, l to b)
                val pts = if (kind == RecognizedShapeKind.RECTANGLE) {
                    generateRectPoints(l, t, r, b, baseWidth)
                } else {
                    generateEllipsePoints((l + r) * 0.5f, (t + b) * 0.5f, (r - l) * 0.5f, (b - t) * 0.5f, baseWidth)
                }
                updated to pts
            }
            else -> vertices to emptyList()
        }
    }

    // ---- Dedicated Shape Tool Helpers (Line/Curve/Arrow, Rectangle, Ellipse) ----

    fun buildDragRectPoints(x0: Float, y0: Float, x1: Float, y1: Float, baseWidth: Float): List<StrokePoint> {
        val l = min(x0, x1)
        val r = max(x0, x1).coerceAtLeast(l + 2f)
        val t = min(y0, y1)
        val b = max(y0, y1).coerceAtLeast(t + 2f)
        return generateRectPoints(l, t, r, b, baseWidth)
    }

    fun buildDragEllipsePoints(x0: Float, y0: Float, x1: Float, y1: Float, baseWidth: Float): List<StrokePoint> {
        val cx = (x0 + x1) * 0.5f
        val cy = (y0 + y1) * 0.5f
        val rx = (kotlin.math.abs(x1 - x0) * 0.5f).coerceAtLeast(2f)
        val ry = (kotlin.math.abs(y1 - y0) * 0.5f).coerceAtLeast(2f)
        return generateEllipsePoints(cx, cy, rx, ry, baseWidth)
    }

    private fun arrowWingPoints(tipX: Float, tipY: Float, fromX: Float, fromY: Float, wingLen: Float, width: Float): List<StrokePoint> {
        val dx = fromX - tipX
        val dy = fromY - tipY
        val len = hypot(dx, dy).coerceAtLeast(1e-4f)
        val bx = dx / len
        val by = dy / len
        val ang = 28.0 * kotlin.math.PI / 180.0
        val c = kotlin.math.cos(ang).toFloat()
        val s = kotlin.math.sin(ang).toFloat()
        val lx = tipX + (bx * c - by * s) * wingLen
        val ly = tipY + (bx * s + by * c) * wingLen
        val rx = tipX + (bx * c + by * s) * wingLen
        val ry = tipY + (-bx * s + by * c) * wingLen
        return listOf(
            StrokePoint(x = tipX, y = tipY, pressure = 0.65f, width = width),
            StrokePoint(x = lx, y = ly, pressure = 0.65f, width = width),
            StrokePoint(x = tipX, y = tipY, pressure = 0.65f, width = width),
            StrokePoint(x = rx, y = ry, pressure = 0.65f, width = width),
            StrokePoint(x = tipX, y = tipY, pressure = 0.65f, width = width)
        )
    }

    /**
     * Instantly snaps a stroke drawn with ActiveTool.SHAPE on pen-up (no long-press required).
     * Returns Pair(finalPoints, isClosedShape).
     */
    fun finalizeShapeToolPoints(
        rawPoints: List<StrokePoint>,
        mode: com.usefulnote.app.model.ShapeToolMode,
        arrowMode: com.usefulnote.app.model.ShapeArrowMode,
        baseWidth: Float,
        curvePreset: com.usefulnote.app.model.MathCurvePreset = com.usefulnote.app.model.MathCurvePreset.PARABOLA
    ): Pair<List<StrokePoint>, Boolean> {
        if (rawPoints.size < 2) return rawPoints to false
        val start = rawPoints.first()
        val end = rawPoints.last()
        return when (mode) {
            com.usefulnote.app.model.ShapeToolMode.RECTANGLE ->
                buildDragRectPoints(start.x, start.y, end.x, end.y, baseWidth) to true

            com.usefulnote.app.model.ShapeToolMode.ELLIPSE ->
                buildDragEllipsePoints(start.x, start.y, end.x, end.y, baseWidth) to true

            com.usefulnote.app.model.ShapeToolMode.CURVE ->
                buildMathCurvePoints(rawPoints, curvePreset, baseWidth) to false

            com.usefulnote.app.model.ShapeToolMode.LINE_CURVE_ARROW -> {
                if (arrowMode == com.usefulnote.app.model.ShapeArrowMode.NONE) {
                    val rec = recognize(rawPoints, baseWidth)
                    if (rec != null) {
                        return rec.points to isClosedShape(rec.kind)
                    }
                }
                val chord = hypot(end.x - start.x, end.y - start.y).coerceAtLeast(1f)
                var maxDev = 0f
                var furthest = rawPoints[rawPoints.size / 2]
                val dx = end.x - start.x
                val dy = end.y - start.y
                val lenSq = (dx * dx + dy * dy).coerceAtLeast(1e-4f)
                for (pt in rawPoints) {
                    val t = (((pt.x - start.x) * dx + (pt.y - start.y) * dy) / lenSq).coerceIn(0f, 1f)
                    val d = hypot(pt.x - (start.x + t * dx), pt.y - (start.y + t * dy))
                    if (d > maxDev) {
                        maxDev = d
                        furthest = pt
                    }
                }
                val body = if (maxDev / chord < 0.14f) {
                    generateLinePoints(start.x, start.y, end.x, end.y, baseWidth)
                } else {
                    val ctrlX = 2f * furthest.x - 0.5f * (start.x + end.x)
                    val ctrlY = 2f * furthest.y - 0.5f * (start.y + end.y)
                    val steps = 32
                    (0..steps).map { i ->
                        val t = i.toFloat() / steps
                        val omt = 1f - t
                        StrokePoint(
                            x = omt * omt * start.x + 2f * omt * t * ctrlX + t * t * end.x,
                            y = omt * omt * start.y + 2f * omt * t * ctrlY + t * t * end.y,
                            pressure = 0.65f,
                            width = baseWidth
                        )
                    }
                }
                val wingLen = (baseWidth * 4.2f).coerceIn(11f, 26f)
                val finalPts = mutableListOf<StrokePoint>()
                if (arrowMode == com.usefulnote.app.model.ShapeArrowMode.BOTH && body.size >= 4) {
                    val sTip = body.first()
                    val sFrom = body[3.coerceAtMost(body.lastIndex)]
                    finalPts.addAll(arrowWingPoints(sTip.x, sTip.y, sFrom.x, sFrom.y, wingLen, baseWidth))
                }
                finalPts.addAll(body)
                if ((arrowMode == com.usefulnote.app.model.ShapeArrowMode.END || arrowMode == com.usefulnote.app.model.ShapeArrowMode.BOTH) && body.size >= 4) {
                    val eTip = body.last()
                    val eFrom = body[(body.lastIndex - 3).coerceAtLeast(0)]
                    finalPts.addAll(arrowWingPoints(eTip.x, eTip.y, eFrom.x, eFrom.y, wingLen, baseWidth))
                }
                finalPts to false
            }
        }
    }

    private fun fitPolyLeastSquares(xs: DoubleArray, ys: DoubleArray, degree: Int): DoubleArray? {
        val m = degree + 1
        if (xs.size < m) return null
        val a = Array(m) { DoubleArray(m) }
        val b = DoubleArray(m)
        val pows = DoubleArray(2 * degree + 1)
        for (i in xs.indices) {
            val x = xs[i]
            val y = ys[i]
            pows[0] = 1.0
            for (k in 1..(2 * degree)) pows[k] = pows[k - 1] * x
            for (r in 0 until m) {
                b[r] += pows[r] * y
                for (c in 0 until m) {
                    a[r][c] += pows[r + c]
                }
            }
        }
        for (r in 0 until m) a[r][r] += 1e-5
        return solveLinearSystem(a, b)
    }

    /**
     * Curve-specialized mode generator: fits the user-selected mathematical curve cleanly
     * into the drawn bounding box while respecting exact hand-drawn shape (least-squares for
     * x²/x³/x⁴, 4-quadrant detection for 1/x, and orientation for trig/exp/log/sqrt/gaussian).
     */
    fun buildMathCurvePoints(
        rawPoints: List<StrokePoint>,
        preset: com.usefulnote.app.model.MathCurvePreset,
        baseWidth: Float
    ): List<StrokePoint> {
        if (rawPoints.size < 2) return rawPoints
        val first = rawPoints.first()
        val last = rawPoints.last()
        val mid = rawPoints[rawPoints.size / 2]
        val q1 = rawPoints[rawPoints.size / 4]
        val q3 = rawPoints[(rawPoints.size * 3) / 4]

        var minX = first.x
        var maxX = first.x
        var minY = first.y
        var maxY = first.y
        for (p in rawPoints) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val w = max(16f, maxX - minX)
        val h = max(16f, maxY - minY)
        val leftToRight = last.x >= first.x
        val leftY = if (leftToRight) first.y else last.y
        val rightY = if (leftToRight) last.y else first.y
        val rising = leftY >= rightY
        val avgEndY = (first.y + last.y) * 0.5f

        if (preset == com.usefulnote.app.model.MathCurvePreset.SMOOTH_FREE) {
            val chord = max(1f, hypot(last.x - first.x, last.y - first.y))
            val ctrl = rdpSimplify(rawPoints, max(4f, chord * 0.025f))
            if (ctrl.size < 3) return rawPoints
            val out = mutableListOf<StrokePoint>()
            val segSteps = 12
            for (i in 0 until ctrl.size - 1) {
                val p0 = ctrl[max(0, i - 1)]
                val p1 = ctrl[i]
                val p2 = ctrl[i + 1]
                val p3 = ctrl[min(ctrl.lastIndex, i + 2)]
                for (s in 0 until segSteps) {
                    val t = s.toFloat() / segSteps
                    val t2 = t * t
                    val t3 = t2 * t
                    val x = 0.5f * ((2f * p1.x) + (-p0.x + p2.x) * t + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3)
                    val y = 0.5f * ((2f * p1.y) + (-p0.y + p2.y) * t + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3)
                    out.add(StrokePoint(x = x, y = y, pressure = 0.65f, width = baseWidth))
                }
            }
            out.add(StrokePoint(x = ctrl.last().x, y = ctrl.last().y, pressure = 0.65f, width = baseWidth))
            return out
        }

        // True least-squares polynomial fitting for PARABOLA (deg 2), CUBIC (deg 3), QUARTIC (deg 4)
        // Preserves exact local maxima/minima heights, asymmetry, and sign of leading coefficient!
        if (preset == com.usefulnote.app.model.MathCurvePreset.PARABOLA ||
            preset == com.usefulnote.app.model.MathCurvePreset.CUBIC ||
            preset == com.usefulnote.app.model.MathCurvePreset.QUARTIC
        ) {
            val deg = when (preset) {
                com.usefulnote.app.model.MathCurvePreset.PARABOLA -> 2
                com.usefulnote.app.model.MathCurvePreset.CUBIC -> 3
                else -> 4
            }
            val xs = DoubleArray(rawPoints.size) { 2.0 * ((rawPoints[it].x - minX).toDouble() / w) - 1.0 }
            val ys = DoubleArray(rawPoints.size) { (rawPoints[it].y - minY).toDouble() / h }
            val coeffs = fitPolyLeastSquares(xs, ys, deg)
            if (coeffs != null) {
                val steps = 72
                val result = ArrayList<StrokePoint>(steps + 1)
                for (i in 0..steps) {
                    val u = i.toDouble() / steps
                    val t = 2.0 * u - 1.0
                    val yn = evalPoly(coeffs, t).coerceIn(-0.12, 1.12)
                    result.add(StrokePoint(x = minX + (u * w).toFloat(), y = minY + (yn * h).toFloat(), pressure = 0.65f, width = baseWidth))
                }
                return if (leftToRight) result else result.reversed()
            }
        }

        // Free-period, free-phase sinusoid least-squares fitting for SIN_COS (0.25 to 5 periods!)
        if (preset == com.usefulnote.app.model.MathCurvePreset.SIN_COS && rawPoints.size >= 6) {
            val us = DoubleArray(rawPoints.size) { (rawPoints[it].x - minX).toDouble() / w }
            val ys = DoubleArray(rawPoints.size) { (rawPoints[it].y - minY).toDouble() / h }
            val minW = 0.5 * PI
            val maxW = 10.0 * PI
            val coarseSteps = 95
            var best: SinusoidFit? = null
            for (k in 0..coarseSteps) {
                val omega = minW + (maxW - minW) * k.toDouble() / coarseSteps
                val cand = solveSinusoidForOmega(us, ys, omega) ?: continue
                if (best == null || cand.rmse < best.rmse) best = cand
            }
            if (best != null) {
                val centerW = best.omega
                val stepW = (maxW - minW) / coarseSteps
                for (k in -10..10) {
                    val omega = (centerW + stepW * k / 10.0).coerceIn(minW, maxW)
                    val cand = solveSinusoidForOmega(us, ys, omega) ?: continue
                    if (cand.rmse < best!!.rmse) best = cand
                }
                val fit = best!!
                val periods = fit.omega / (2.0 * PI)
                val steps = max(72, kotlin.math.ceil(periods * 48.0).toInt())
                val result = ArrayList<StrokePoint>(steps + 1)
                for (i in 0..steps) {
                    val u = i.toDouble() / steps
                    val yn = (fit.a * sin(fit.omega * u) + fit.b * cos(fit.omega * u) + fit.c).coerceIn(-0.12, 1.12)
                    result.add(StrokePoint(x = minX + (u * w).toFloat(), y = minY + (yn * h).toFloat(), pressure = 0.65f, width = baseWidth))
                }
                return if (leftToRight) result else result.reversed()
            }
        }

        // Detect bow direction relative to chord (leftY -> rightY) for 4-quadrant reciprocal 1/x
        var bowSum = 0.0
        var bowCount = 0
        for (p in rawPoints) {
            val ux = (p.x - minX).toDouble() / w
            if (ux > 0.15 && ux < 0.85) {
                val chordY = leftY + (rightY - leftY) * ux
                bowSum += (p.y - chordY)
                bowCount++
            }
        }
        val bowDown = if (bowCount > 0) (bowSum / bowCount > 0.0) else (mid.y > avgEndY)

        val steps = 72
        val sinUpFirst = (if (leftToRight) q1.y else q3.y) < leftY
        val gaussPeakUp = mid.y < avgEndY

        val result = ArrayList<StrokePoint>(steps + 1)
        for (i in 0..steps) {
            val u = i.toDouble() / steps
            val yNorm: Double = when (preset) {
                com.usefulnote.app.model.MathCurvePreset.PARABOLA -> {
                    val s = 2.0 * u - 1.0
                    if (mid.y > avgEndY) 1.0 - s * s else s * s
                }
                com.usefulnote.app.model.MathCurvePreset.CUBIC -> {
                    val s = 2.0 * u - 1.0
                    val v = (s * s * s + 1.0) * 0.5
                    if (rising) 1.0 - v else v
                }
                com.usefulnote.app.model.MathCurvePreset.QUARTIC -> {
                    val s = (2.0 * u - 1.0) * 1.52
                    val raw = s * s * s * s - 2.0 * s * s
                    val maxVal = 1.52 * 1.52 * 1.52 * 1.52 - 2.0 * 1.52 * 1.52
                    val norm = (raw + 1.0) / (maxVal + 1.0)
                    if (avgEndY < ((q1.y + q3.y) * 0.5f)) 1.0 - norm else norm
                }
                com.usefulnote.app.model.MathCurvePreset.SIN_COS -> {
                    val v = sin(2.0 * PI * u)
                    if (sinUpFirst) 0.5 - 0.5 * v else 0.5 + 0.5 * v
                }
                com.usefulnote.app.model.MathCurvePreset.TAN -> {
                    val maxA = 0.43 * PI
                    val a = (u - 0.5) * 2.0 * maxA
                    val v = kotlin.math.tan(a) / kotlin.math.tan(maxA)
                    if (rising) 0.5 - 0.5 * v else 0.5 + 0.5 * v
                }
                com.usefulnote.app.model.MathCurvePreset.EXPONENTIAL -> {
                    val k = 3.2
                    val denom = kotlin.math.exp(k) - 1.0
                    val v = if (rising) {
                        (kotlin.math.exp(k * u) - 1.0) / denom
                    } else {
                        (kotlin.math.exp(k * (1.0 - u)) - 1.0) / denom
                    }
                    1.0 - v
                }
                com.usefulnote.app.model.MathCurvePreset.LOGARITHMIC -> {
                    val v = kotlin.math.ln(1.0 + 24.0 * u) / kotlin.math.ln(25.0)
                    if (rising) 1.0 - v else v
                }
                com.usefulnote.app.model.MathCurvePreset.RECIPROCAL -> {
                    // Supports all 4 quadrants: x > 0 (Q1, Q4) AND x < 0 (Q2, Q3)!
                    val eps = 0.14
                    val fMax = 1.0 / eps
                    val fMin = 1.0 / (eps + 1.0)
                    fun hyp(t: Double) = (1.0 / (eps + t) - fMin) / (fMax - fMin)
                    if (rising) {
                        if (bowDown) 1.0 - hyp(1.0 - u) else hyp(u)
                    } else {
                        if (bowDown) 1.0 - hyp(u) else hyp(1.0 - u)
                    }
                }
                com.usefulnote.app.model.MathCurvePreset.SQRT -> {
                    val v = sqrt(u)
                    if (rising) 1.0 - v else v
                }
                com.usefulnote.app.model.MathCurvePreset.GAUSSIAN -> {
                    val s = (u - 0.5) * 5.2
                    val g = kotlin.math.exp(-0.5 * s * s)
                    if (gaussPeakUp) 1.0 - g else g
                }
                com.usefulnote.app.model.MathCurvePreset.SMOOTH_FREE -> 0.5
            }
            val x = minX + (u * w).toFloat()
            val y = minY + (yNorm.coerceIn(0.0, 1.0) * h).toFloat()
            result.add(StrokePoint(x = x, y = y, pressure = 0.65f, width = baseWidth))
        }
        return if (leftToRight) result else result.reversed()
    }
}
