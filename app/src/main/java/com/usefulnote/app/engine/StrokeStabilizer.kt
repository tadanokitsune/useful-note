package com.usefulnote.app.engine

import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Multi-stage stroke stabilization engine designed specifically so bare-finger writing on small
 * smartphone screens looks crisp and neat, while scaling smoothly down to zero-latency stylus input.
 *
 * Pipeline:
 * 1. Online One-Euro filter + adaptive distance decimation (eliminates live tremor).
 * 2. Lift-off flick & hook overshoot correction (はね・抜き異常補正) on stroke finish.
 * 3. Corner-preserving weighted smoothing passes (removes wobble without rounding sharp kanji corners).
 * 4. Centripetal Catmull-Rom spline resampling (produces silky smooth curves).
 * 5. Pen-specific width dynamics (Fountain nib angle, Brush pressure/velocity taper, Ballpoint).
 */
class StrokeStabilizer(
    private val config: StabilizationConfig,
    private val penType: PenType,
    private val baseWidth: Float,
    private val isStylusInput: Boolean = false
) {
    private val rawPoints = mutableListOf<StrokePoint>()
    private val livePoints = mutableListOf<StrokePoint>()

    // One-Euro filter state
    private var prevFilteredX = 0f
    private var prevFilteredY = 0f
    private var prevDx = 0f
    private var prevDy = 0f
    private var prevTimeMs = 0L

    private val effectiveSmoothing: Float
        get() = if (isStylusInput) config.smoothingStrength * 0.55f else config.smoothingStrength

    private val effectiveJitter: Float
        get() = if (isStylusInput) config.jitterFilterStrength * 0.5f else config.jitterFilterStrength

    fun reset() {
        rawPoints.clear()
        livePoints.clear()
        prevTimeMs = 0L
        prevDx = 0f
        prevDy = 0f
    }

    /**
     * Feeds a new raw touch sample during ACTION_DOWN / ACTION_MOVE and returns the live smoothed list.
     */
    fun addRawPoint(
        x: Float,
        y: Float,
        pressure: Float,
        timestampMs: Long,
        tilt: Float = 0f
    ): List<StrokePoint> {
        val raw = StrokePoint(x, y, pressure.coerceIn(0.05f, 1.0f), timestampMs, tilt, baseWidth)
        rawPoints.add(raw)

        if (livePoints.isEmpty()) {
            prevFilteredX = x
            prevFilteredY = y
            prevTimeMs = timestampMs
            val first = raw.copy(width = computeInitialWidth(raw))
            livePoints.add(first)
            return livePoints.toList()
        }

        // Minimum movement threshold in page pt to reject stationary finger micro-jitter
        val last = livePoints.last()
        val distFromLast = hypot(x - last.x, y - last.y)
        val minStep = 0.35f + effectiveJitter * 1.15f
        if (distFromLast < minStep && rawPoints.size > 2) {
            return livePoints.toList()
        }

        // Apply One-Euro filter when jitter filter > 0
        val (fx, fy) = if (effectiveJitter > 0.01f) {
            oneEuroFilter(x, y, timestampMs)
        } else {
            x to y
        }

        // Optional string-pulling blend for high/MAX stabilization
        val blend = (effectiveSmoothing * 0.42f).coerceIn(0f, 0.45f)
        val sx = last.x * blend + fx * (1f - blend)
        val sy = last.y * blend + fy * (1f - blend)

        val dt = max(1L, timestampMs - last.timestamp).toFloat()
        val velocity = hypot(sx - last.x, sy - last.y) / dt // pt per ms
        val angle = atan2(sy - last.y, sx - last.x)
        val width = computePointWidth(
            pressure = raw.pressure,
            velocity = velocity,
            angle = angle,
            prevWidth = last.width,
            progress = 0.5f
        )

        livePoints.add(
            StrokePoint(
                x = sx,
                y = sy,
                pressure = raw.pressure,
                timestamp = timestampMs,
                tilt = tilt,
                width = width
            )
        )
        return livePoints.toList()
    }

    /**
     * Finalizes the stroke on ACTION_UP, applying lift-off flick/hook correction,
     * corner-preserving smoothing, Catmull-Rom resampling, and calligraphic width shaping.
     */
    fun finishStroke(): List<StrokePoint> {
        val haraiStrength = detectHaraiStrength(rawPoints)
        if (livePoints.size <= 2) {
            return applyFinalWidths(livePoints.toList(), haraiStrength = 0f)
        }

        var pts = livePoints.toList()

        // 1. Lift-off flick & hook overshoot correction (はね・抜き異常補正)
        if (config.tailFlickCorrection && config.tailFlickStrength > 0.05f && !isStylusInput) {
            pts = correctTailFlickAndHook(pts, config.tailFlickStrength, baseWidth)
        }

        // 2. Corner-preserving multi-pass smoothing
        if (effectiveSmoothing > 0.05f && pts.size >= 4) {
            pts = smoothPreservingCorners(
                points = pts,
                strength = effectiveSmoothing,
                cornerPreservation = config.cornerPreservation
            )
        }

        // 3. Centripetal Catmull-Rom spline resampling for silky smooth curves & entry bulb contour
        val needsRibbonSubdivision = penType == PenType.FOUNTAIN || penType == PenType.BRUSH
        if ((effectiveSmoothing > 0.15f || needsRibbonSubdivision) && pts.size >= 4) {
            val segLen = if (needsRibbonSubdivision) {
                min(1.5f, baseWidth * 0.45f).coerceAtLeast(0.6f)
            } else if (effectiveSmoothing > 0.7f) {
                1.6f
            } else {
                2.4f
            }
            pts = resampleCatmullRom(pts, maxSegmentLength = segLen)
        }

        // 4. Compute final clean widths with natural entry ("トンっ") and Tome vs Harai endings
        return applyFinalWidths(pts, haraiStrength)
    }

    /**
     * Distinguishes a deliberate sweeping exit ("はらい") from a grounded stop ("止め")
     * using the true raw touch velocities at lift-off.
     * Returns 0f for a crisp rounded stop ("止め") and up to 1f for a fast sweep ("はらい").
     */
    private fun detectHaraiStrength(raw: List<StrokePoint>): Float {
        if (raw.size < 5) return 0f
        val totalLen = polylineLength(raw)
        if (totalLen < baseWidth * 3.5f) return 0f

        // Compute segment speeds (pt/ms)
        val segCount = raw.size - 1
        val speeds = FloatArray(segCount) { i ->
            val dt = max(1L, raw[i + 1].timestamp - raw[i].timestamp).toFloat()
            hypot(raw[i + 1].x - raw[i].x, raw[i + 1].y - raw[i].y) / dt
        }

        // If user paused right before lifting finger/pen, it's definitely a "止め"
        val finalDt = raw.last().timestamp - raw[raw.lastIndex - 1].timestamp
        if (finalDt > 45L && speeds.last() < 0.14f) return 0f

        val midStart = (segCount * 0.20f).toInt().coerceIn(0, segCount - 1)
        val midEnd = (segCount * 0.75f).toInt().coerceIn(midStart + 1, segCount)
        var midSum = 0f
        for (i in midStart until midEnd) midSum += speeds[i]
        val midVel = (midSum / max(1, midEnd - midStart)).coerceAtLeast(0.05f)

        val tailCount = min(5, max(2, (segCount * 0.22f).toInt()))
        var tailSum = 0f
        for (i in (segCount - tailCount) until segCount) tailSum += speeds[i]
        val tailVel = tailSum / tailCount

        // Slow lift-off or clear deceleration -> "止め" (grounded rounded stop)
        if (tailVel < 0.22f || tailVel < midVel * 0.70f) return 0f

        val speedScore = ((tailVel - 0.22f) / 0.36f).coerceIn(0f, 1f)
        val ratioScore = ((tailVel / midVel - 0.70f) / 0.45f).coerceIn(0f, 1f)
        return (speedScore * (0.45f + 0.55f * ratioScore)).coerceIn(0f, 1f)
    }

    private fun oneEuroFilter(x: Float, y: Float, timestampMs: Long): Pair<Float, Float> {
        val dtSec = max(0.002f, (timestampMs - prevTimeMs) / 1000f)
        prevTimeMs = timestampMs

        val dx = (x - prevFilteredX) / dtSec
        val dy = (y - prevFilteredY) / dtSec

        val dCutoff = 1.0f
        val alphaD = smoothingFactor(dtSec, dCutoff)
        val edx = exponentialSmooth(alphaD, dx, prevDx)
        val edy = exponentialSmooth(alphaD, dy, prevDy)
        prevDx = edx
        prevDy = edy

        val speed = hypot(edx, edy)
        // Lower minCutoff & beta = stronger jitter suppression even when finger wobbles rapidly
        val minCutoff = (3.4f - effectiveJitter * 3.05f).coerceIn(0.32f, 4.0f)
        val beta = (0.028f - effectiveJitter * 0.025f).coerceIn(0.0025f, 0.035f)
        val cutoff = minCutoff + beta * speed
        val alpha = smoothingFactor(dtSec, cutoff)

        val fx = exponentialSmooth(alpha, x, prevFilteredX)
        val fy = exponentialSmooth(alpha, y, prevFilteredY)
        prevFilteredX = fx
        prevFilteredY = fy
        return fx to fy
    }

    private fun smoothingFactor(dtSec: Float, cutoffHz: Float): Float {
        val r = 2f * PI.toFloat() * cutoffHz * dtSec
        return r / (r + 1f)
    }

    private fun exponentialSmooth(alpha: Float, current: Float, previous: Float): Float {
        return alpha * current + (1f - alpha) * previous
    }

    private fun computeInitialWidth(point: StrokePoint): Float {
        return when (penType) {
            PenType.BALLPOINT, PenType.HIGHLIGHTER -> baseWidth
            // Natural touch-down ("トンっ") instead of pinched sharp tip
            PenType.FOUNTAIN -> baseWidth * 1.04f
            PenType.BRUSH -> baseWidth * 1.12f
            PenType.PENCIL -> baseWidth * 0.95f
        }
    }

    private fun computePointWidth(
        pressure: Float,
        velocity: Float,
        angle: Float,
        prevWidth: Float,
        progress: Float
    ): Float {
        if (!penType.usesPressureAndVelocity) return baseWidth

        val dyn = config.velocityWidthDynamics.coerceIn(0f, 1f)
        // Normalize velocity: typical phone finger writing is 0.05..0.9 pt/ms
        val velFactor = (1f - (velocity / 0.85f).coerceIn(0f, 1f)) // slow=1, fast=0
        val pressFactor = if (isStylusInput) pressure.coerceIn(0.15f, 1f) else (0.35f + 0.65f * velFactor)

        val targetWidth = when (penType) {
            PenType.FOUNTAIN -> {
                // Classic 35° calligraphy nib modulation + velocity feel
                val nibAngle = (35.0 * PI / 180.0).toFloat()
                val nibFactor = 0.66f + 0.48f * abs(sin(angle - nibAngle))
                val speedMod = 0.84f + 0.32f * pressFactor
                baseWidth * (1f - dyn + dyn * nibFactor * speedMod)
            }
            PenType.BRUSH -> {
                // Expressive calligraphy brush: slow/heavy = thick, fast/light = thin
                val brushScale = 0.42f + 1.06f * pressFactor.pow(1.1f)
                baseWidth * (1f - dyn + dyn * brushScale)
            }
            PenType.PENCIL -> {
                val pencilScale = 0.78f + 0.34f * pressFactor
                baseWidth * pencilScale
            }
            else -> baseWidth
        }

        // Smooth width transitions to avoid abrupt bulges
        val clamped = targetWidth.coerceIn(baseWidth * 0.30f, baseWidth * 1.65f)
        return prevWidth * 0.65f + clamped * 0.35f
    }

    private fun applyFinalWidths(points: List<StrokePoint>, haraiStrength: Float = 0f): List<StrokePoint> {
        if (points.size <= 1) return points
        if (!penType.usesPressureAndVelocity) {
            return points.map { it.copy(width = baseWidth) }
        }

        val totalLen = polylineLength(points).coerceAtLeast(1f)
        var accLen = 0f
        val result = ArrayList<StrokePoint>(points.size)
        var prevW = computeInitialWidth(points.first())

        for (i in points.indices) {
            val p = points[i]
            if (i > 0) {
                accLen += hypot(p.x - points[i - 1].x, p.y - points[i - 1].y)
            }
            val progress = (accLen / totalLen).coerceIn(0f, 1f)
            val prev = points[max(0, i - 1)]
            val next = points[min(points.lastIndex, i + 1)]
            val angle = atan2(next.y - prev.y, next.x - prev.x)
            val dt = max(1L, p.timestamp - prev.timestamp).toFloat()
            val vel = if (i == 0) 0.15f else hypot(p.x - prev.x, p.y - prev.y) / dt

            var w = computePointWidth(p.pressure, vel, angle, prevW, progress)

            // 1. Entry ("トンっ" rounded bulb -> gradual smooth taper into body):
            //    Measured in physical arc length (pt) so proportions stay consistent on short & long strokes.
            if (penType == PenType.BRUSH || penType == PenType.FOUNTAIN) {
                val peakBoost = if (penType == PenType.BRUSH) 0.34f else 0.22f
                val startBoost = if (penType == PenType.BRUSH) 0.14f else 0.08f
                val peakDist = min(totalLen * 0.14f, baseWidth * 0.65f).coerceAtLeast(0.5f)
                val endDist = min(totalLen * 0.55f, baseWidth * 3.4f).coerceAtLeast(peakDist + 1.0f)

                if (accLen < endDist) {
                    val mult = if (accLen <= peakDist) {
                        // Smooth rounded swell from start cap outward to bulb peak
                        val u = (accLen / peakDist).coerceIn(0f, 1f)
                        val swellEase = sin(u * PI.toFloat() * 0.5f)
                        1f + startBoost + (peakBoost - startBoost) * swellEase
                    } else {
                        // Gradual C1-continuous cosine ease from bulb peak down to 1.0x body width
                        val u = ((accLen - peakDist) / (endDist - peakDist)).coerceIn(0f, 1f)
                        val easeOut = 0.5f * (1f + cos(u * PI.toFloat()))
                        1f + peakBoost * easeOut
                    }
                    w *= mult
                }
            }

            // 2. Exit: "はらい" (sweep -> graceful taper) vs "止め" (stop -> grounded rounded "トンっ")
            if (haraiStrength > 0.12f) {
                val exitSpan = when (penType) {
                    PenType.BRUSH -> 0.14f + 0.10f * haraiStrength
                    PenType.FOUNTAIN -> 0.10f + 0.06f * haraiStrength
                    else -> 0.06f
                }
                if (progress > 1f - exitSpan) {
                    val t = ((1f - progress) / exitSpan).coerceIn(0f, 1f) // 1 at span start -> 0 at tip
                    val targetMinEnd = when (penType) {
                        PenType.BRUSH -> 1f - (1f - 0.18f) * haraiStrength
                        PenType.FOUNTAIN -> 1f - (1f - 0.36f) * haraiStrength
                        else -> 0.75f
                    }
                    w *= (targetMinEnd + (1f - targetMinEnd) * t.pow(0.85f))
                }
            } else {
                // Grounded "止め": keep full rounded width with a subtle brush rest swell
                val tomeSpan = if (penType == PenType.BRUSH) 0.07f else 0.04f
                if (progress > 1f - tomeSpan) {
                    val t = ((progress - (1f - tomeSpan)) / tomeSpan).coerceIn(0f, 1f) // 0 -> 1 at tip
                    val swell = when (penType) {
                        PenType.BRUSH -> 0.07f * sin(t * PI.toFloat() * 0.7f)
                        PenType.FOUNTAIN -> 0.03f * sin(t * PI.toFloat() * 0.7f)
                        else -> 0f
                    }
                    w *= (1f + swell)
                }
            }

            prevW = w
            result.add(p.copy(width = w))
        }
        return result
    }

    companion object {
        /**
         * Detects and repairs two common bare-finger smartphone writing artifacts while preserving
         * deliberate directional sweeps ("はらい") at their full drawn length:
         * 1. Accidental off-direction lift-off whip/jitter on ACTION_UP.
         * 2. Overly long / erratic sharp hooks ("はね" overshoot, turn > 88°) at the end of a stroke.
         */
        fun correctTailFlickAndHook(
            points: List<StrokePoint>,
            strength: Float,
            baseWidth: Float
        ): List<StrokePoint> {
            if (points.size < 5) return points
            val totalLen = polylineLength(points)
            if (totalLen < baseWidth * 2.5f) return points

            val mutable = points.toMutableList()

            // Step A: Trim ONLY off-direction lift-off jitter or micro-backtrack (never trim smooth directional はらい!)
            val segLengths = FloatArray(mutable.size - 1) { i ->
                hypot(mutable[i + 1].x - mutable[i].x, mutable[i + 1].y - mutable[i].y)
            }
            val sortedLens = segLengths.sorted()
            val medianSeg = sortedLens[sortedLens.size / 2].coerceAtLeast(0.5f)

            var trimmed = 0
            val maxTrim = if (strength > 0.75f) 3 else 2
            while (trimmed < maxTrim && mutable.size >= 5) {
                val n = mutable.size
                val pPrev = mutable[n - 3]
                val pMid = mutable[n - 2]
                val pEnd = mutable[n - 1]
                val v1x = pMid.x - pPrev.x
                val v1y = pMid.y - pPrev.y
                val v2x = pEnd.x - pMid.x
                val v2y = pEnd.y - pMid.y
                val len2 = hypot(v2x, v2y)
                val turnAngle = angleBetween(v1x, v1y, v2x, v2y)

                val dtEnd = max(1L, pEnd.timestamp - pMid.timestamp)
                // Require off-direction deflection (turnAngle > 38°) so smooth fast sweeps ("はらい") keep full length
                val isOffDirectionSpike = len2 > medianSeg * (3.2f - strength * 1.1f) &&
                    dtEnd <= 35L &&
                    turnAngle > 38f
                val isTeleportJump = len2 > medianSeg * 6.5f && dtEnd <= 20L
                val isMicroBacktrack = turnAngle > (115f - strength * 25f) && len2 < baseWidth * 3.5f

                if (isOffDirectionSpike || isTeleportJump || isMicroBacktrack) {
                    mutable.removeAt(n - 1)
                    trimmed++
                } else {
                    break
                }
            }

            // Step B: Detect & normalize overly long sharp hook ("はね", turn > 88°) without shortening curved はらい
            if (mutable.size >= 6) {
                val searchStart = max(2, (mutable.size * 0.62f).toInt())
                var hookCornerIdx = -1
                var maxTurn = 0f

                for (i in searchStart until mutable.size - 1) {
                    val v1x = mutable[i].x - mutable[i - 2].x
                    val v1y = mutable[i].y - mutable[i - 2].y
                    val v2x = mutable[min(mutable.lastIndex, i + 2)].x - mutable[i].x
                    val v2y = mutable[min(mutable.lastIndex, i + 2)].y - mutable[i].y
                    val turn = angleBetween(v1x, v1y, v2x, v2y)
                    if (turn > 88f && turn > maxTurn) {
                        maxTurn = turn
                        hookCornerIdx = i
                    }
                }

                if (hookCornerIdx != -1) {
                    val bodyLen = polylineLength(mutable.subList(0, hookCornerIdx + 1)).coerceAtLeast(1f)
                    val hookPoints = mutable.subList(hookCornerIdx, mutable.size)
                    val hookLen = polylineLength(hookPoints)

                    // Natural kanji/kana hook length is typically 15%..32% of body length
                    val maxAllowedHook = min(
                        bodyLen * (0.42f - strength * 0.16f),
                        max(baseWidth * 5.5f, bodyLen * 0.26f)
                    ).coerceAtLeast(baseWidth * 1.8f)

                    if (hookLen > maxAllowedHook && hookLen > 0.1f) {
                        val pivot = mutable[hookCornerIdx]
                        val scale = maxAllowedHook / hookLen
                        // Smoothly compress & straighten the hook tail along its natural direction
                        for (j in hookCornerIdx + 1 until mutable.size) {
                            val p = mutable[j]
                            val compressedX = pivot.x + (p.x - pivot.x) * scale
                            val compressedY = pivot.y + (p.y - pivot.y) * scale
                            mutable[j] = p.copy(x = compressedX, y = compressedY)
                        }
                    }
                }
            }

            return mutable
        }

        /**
         * Multi-pass weighted smoothing that pins sharp intentional corners (like kanji 「折れ」)
         * so handwriting stays sharp and structured while eliminating finger wobble.
         */
        fun smoothPreservingCorners(
            points: List<StrokePoint>,
            strength: Float,
            cornerPreservation: Float
        ): List<StrokePoint> {
            if (points.size < 4) return points

            // Identify corner vertices that should be preserved
            val isCorner = BooleanArray(points.size)
            isCorner[0] = true
            isCorner[points.lastIndex] = true

            val cornerAngleThreshold = 48f + (1f - cornerPreservation) * 38f // 48°..86°
            val look = min(4, max(2, points.size / 10))
            for (i in look until points.size - look) {
                val v1x = points[i].x - points[i - look].x
                val v1y = points[i].y - points[i - look].y
                val v2x = points[i + look].x - points[i].x
                val v2y = points[i + look].y - points[i].y
                // Only pin as a real corner if both arms have meaningful length (not micro-jitter)
                if (hypot(v1x, v1y) >= 8f && hypot(v2x, v2y) >= 8f) {
                    val turn = angleBetween(v1x, v1y, v2x, v2y)
                    if (turn >= cornerAngleThreshold) {
                        isCorner[i] = true
                    }
                }
            }

            val passes = (2 + (strength * 7f).toInt()).coerceIn(2, 9)
            val weight = (0.32f + strength * 0.28f).coerceIn(0.25f, 0.62f)

            var current = points.toMutableList()
            for (pass in 0 until passes) {
                val next = current.toMutableList()
                for (i in 1 until current.size - 1) {
                    if (isCorner[i]) continue
                    val prev = current[i - 1]
                    val curr = current[i]
                    val nxt = current[i + 1]
                    val avgX = (prev.x + nxt.x) * 0.5f
                    val avgY = (prev.y + nxt.y) * 0.5f
                    next[i] = curr.copy(
                        x = curr.x * (1f - weight) + avgX * weight,
                        y = curr.y * (1f - weight) + avgY * weight
                    )
                }
                current = next
            }
            return current
        }

        /**
         * Centripetal Catmull-Rom spline resampling (alpha = 0.5) for cusp-free smooth curves.
         */
        fun resampleCatmullRom(
            points: List<StrokePoint>,
            maxSegmentLength: Float = 2.0f
        ): List<StrokePoint> {
            if (points.size < 4) return points
            val out = ArrayList<StrokePoint>(points.size * 2)
            out.add(points.first())

            for (i in 0 until points.size - 1) {
                val p0 = points[max(0, i - 1)]
                val p1 = points[i]
                val p2 = points[i + 1]
                val p3 = points[min(points.lastIndex, i + 2)]

                val segDist = hypot(p2.x - p1.x, p2.y - p1.y)
                if (segDist < 0.05f) continue

                val steps = max(1, (segDist / maxSegmentLength).toInt()).coerceAtMost(12)
                for (s in 1..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    val (ix, iy) = catmullRomPoint(p0, p1, p2, p3, t)
                    val interpPressure = p1.pressure + (p2.pressure - p1.pressure) * t
                    val interpTime = p1.timestamp + ((p2.timestamp - p1.timestamp) * t).toLong()
                    out.add(
                        StrokePoint(
                            x = ix,
                            y = iy,
                            pressure = interpPressure,
                            timestamp = interpTime,
                            tilt = p1.tilt,
                            width = p1.width + (p2.width - p1.width) * t
                        )
                    )
                }
            }
            return out
        }

        private fun catmullRomPoint(
            p0: StrokePoint,
            p1: StrokePoint,
            p2: StrokePoint,
            p3: StrokePoint,
            t: Float
        ): Pair<Float, Float> {
            val t2 = t * t
            val t3 = t2 * t
            val x = 0.5f * (
                (2f * p1.x) +
                    (-p0.x + p2.x) * t +
                    (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                    (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
                )
            val y = 0.5f * (
                (2f * p1.y) +
                    (-p0.y + p2.y) * t +
                    (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                    (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
                )
            return x to y
        }

        fun polylineLength(points: List<StrokePoint>): Float {
            var sum = 0f
            for (i in 1 until points.size) {
                sum += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            }
            return sum
        }

        fun angleBetween(v1x: Float, v1y: Float, v2x: Float, v2y: Float): Float {
            val m1 = hypot(v1x, v1y)
            val m2 = hypot(v2x, v2y)
            if (m1 < 1e-4f || m2 < 1e-4f) return 0f
            val dot = ((v1x * v2x + v1y * v2y) / (m1 * m2)).coerceIn(-1f, 1f)
            return Math.toDegrees(kotlin.math.acos(dot.toDouble())).toFloat()
        }
    }
}
