package com.usefulnote.app.engine

import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PageSnapshot
import com.usefulnote.app.model.PastedImage
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.StabilizationLevel
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.StrokePoint
import com.usefulnote.app.model.UndoHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class NoteEngineTest {

    @Test
    fun maxStabilizationReducesFingerJitter() {
        val stabilizer = StrokeStabilizer(
            config = StabilizationConfig.fromLevel(StabilizationLevel.MAX),
            penType = PenType.FOUNTAIN,
            baseWidth = 2.6f,
            isStylusInput = false
        )
        // Simulate shaky bare-finger horizontal stroke with ±4pt vertical wobble
        for (i in 0..30) {
            val wobble = if (i % 2 == 0) 4.0f else -4.0f
            stabilizer.addRawPoint(
                x = 20f + i * 5f,
                y = 100f + wobble,
                pressure = 0.5f,
                timestampMs = i * 16L
            )
        }
        val finished = stabilizer.finishStroke()
        assertTrue(finished.size >= 10)
        // After MAX stabilization, interior vertical deviation from y=100 should be much smaller than ±4pt
        val interior = finished.subList(finished.size / 5, finished.size * 4 / 5)
        val maxInteriorDev = interior.maxOf { abs(it.y - 100f) }
        assertTrue("Expected interior jitter < 1.5pt, got $maxInteriorDev", maxInteriorDev < 1.5f)
    }

    @Test
    fun tailFlickCorrectionTrimsOvershootingHook() {
        // Vertical stroke going down 60pt, then an exaggerated 55pt bare-finger hook shooting up-left
        val raw = mutableListOf<StrokePoint>()
        for (i in 0..12) {
            raw.add(StrokePoint(x = 100f, y = 20f + i * 5f, timestamp = i * 16L, width = 2.5f))
        }
        // Overshooting hook tail
        for (j in 1..6) {
            raw.add(StrokePoint(x = 100f - j * 8f, y = 80f - j * 5f, timestamp = 208L + j * 12L, width = 2.5f))
        }
        val origLen = StrokeStabilizer.polylineLength(raw)
        val corrected = StrokeStabilizer.correctTailFlickAndHook(raw, strength = 0.95f, baseWidth = 2.5f)
        val correctedLen = StrokeStabilizer.polylineLength(corrected)
        assertTrue("Hook should be shortened: orig=$origLen, corrected=$correctedLen", correctedLen < origLen - 15f)
    }

    @Test
    fun shapeRecognizerSnapsStraightLine() {
        val pts = List(20) { i ->
            StrokePoint(x = 10f + i * 10f, y = 50f + (if (i % 2 == 0) 1.5f else -1.5f), width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.LINE, shape!!.kind)
        // Angle snap near 0° should keep start and end y equal
        assertEquals(shape.points.first().y, shape.points.last().y, 0.5f)
    }

    @Test
    fun shapeRecognizerSnapsParabolaX2() {
        // Arched open stroke (parabola y = -45*(1 - u^2))
        val pts = List(25) { i ->
            val u = -1f + 2f * (i / 24f)
            val x = 20f + 160f * (i / 24f)
            val y = 120f - 45f * (1f - u * u)
            StrokePoint(x = x, y = y, width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.QUADRATIC, shape!!.kind)
        assertTrue(shape.points.size >= 20)
    }

    @Test
    fun shapeRecognizerSnapsCubicX3() {
        // Classic y = -x^3 S-shaped inflection curve (canvas y grows downward)
        val pts = List(33) { i ->
            val u = -1.0 + 2.0 * i / 32.0
            val x = (40.0 + 180.0 * i / 32.0).toFloat()
            val y = (150.0 - 55.0 * (u * u * u)).toFloat()
            StrokePoint(x = x, y = y, width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.CUBIC, shape!!.kind)
        assertTrue(shape.points.size >= 40)
    }

    @Test
    fun shapeRecognizerSnapsSinWave() {
        // Full 1.5-period sine wave starting at y = 0 crossing
        val pts = List(45) { i ->
            val t = i / 44.0
            val x = (20.0 + 240.0 * t).toFloat()
            val y = (150.0 - 40.0 * sin(3.0 * Math.PI * t)).toFloat()
            StrokePoint(x = x, y = y, width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.SIN_WAVE, shape!!.kind)
    }

    @Test
    fun shapeRecognizerSnapsCosWave() {
        // Full 1.5-period cosine wave starting at peak
        val pts = List(45) { i ->
            val t = i / 44.0
            val x = (20.0 + 240.0 * t).toFloat()
            val y = (150.0 - 40.0 * cos(3.0 * Math.PI * t)).toFloat()
            StrokePoint(x = x, y = y, width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.COS_WAVE, shape!!.kind)
    }

    @Test
    fun lassoScalingResizesStrokesAndImages() {
        val stroke = Stroke(
            id = "s1",
            penType = PenType.BALLPOINT,
            colorArgb = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = listOf(StrokePoint(40f, 40f, width = 2f), StrokePoint(60f, 60f, width = 2f))
        )
        val scaledStroke = stroke.scaled(cx = 50f, cy = 50f, scale = 2.0f)
        assertEquals(30f, scaledStroke.points[0].x, 0.01f)
        assertEquals(70f, scaledStroke.points[1].x, 0.01f)
        assertEquals(4f, scaledStroke.baseWidth, 0.01f)

        val img = PastedImage(id = "i1", fileName = "a.png", x = 40f, y = 40f, width = 20f, height = 20f)
        val scaledImg = img.scaled(cx = 50f, cy = 50f, scale = 1.5f)
        assertEquals(35f, scaledImg.x, 0.01f)
        assertEquals(30f, scaledImg.width, 0.01f)
    }

    @Test
    fun shapeRecognizerSnapsCircle() {
        val pts = List(40) { i ->
            val angle = (2.0 * Math.PI * i / 39.0).toFloat()
            StrokePoint(x = 150f + 40f * cos(angle), y = 150f + 40f * sin(angle), width = 2.5f)
        }
        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.CIRCLE, shape!!.kind)
    }

    @Test
    fun lassoSelectsStrokesAndPastedImagesInsidePolygon() {
        val strokeInside = Stroke(
            id = "s1",
            penType = PenType.BALLPOINT,
            colorArgb = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = listOf(StrokePoint(50f, 50f), StrokePoint(60f, 60f))
        )
        val strokeOutside = Stroke(
            id = "s2",
            penType = PenType.BALLPOINT,
            colorArgb = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = listOf(StrokePoint(300f, 300f), StrokePoint(320f, 320f))
        )
        val imageInside = PastedImage(id = "img1", fileName = "a.png", x = 40f, y = 40f, width = 30f, height = 30f)
        val page = PageData(strokes = listOf(strokeInside, strokeOutside), images = listOf(imageInside))

        val polygon = listOf(20f to 20f, 120f to 20f, 120f to 120f, 20f to 120f)
        val sel = LassoEngine.selectInPolygon(page, polygon)

        assertTrue("s1" in sel.strokeIds)
        assertFalse("s2" in sel.strokeIds)
        assertTrue("img1" in sel.imageIds)
        assertNotNull(sel.bounds)

        val rectSel = LassoEngine.selectInRect(
            page,
            com.usefulnote.app.model.RectBounds(20f, 20f, 120f, 120f)
        )
        assertTrue("s1" in rectSel.strokeIds)
        assertFalse("s2" in rectSel.strokeIds)
        assertTrue("img1" in rectSel.imageIds)

        // PDF/background-only region with no handwritten strokes should still be selectable for screenshot
        val emptyPage = PageData()
        val pdfRegionSel = LassoEngine.selectInRect(
            emptyPage,
            com.usefulnote.app.model.RectBounds(30f, 40f, 220f, 180f)
        )
        assertFalse(pdfRegionSel.isEmpty)
        assertFalse(pdfRegionSel.hasElements)
        assertNotNull(pdfRegionSel.screenshotBounds)
    }

    @Test
    fun undoRedoRestoresSnapshots() {
        val history = UndoHistory()
        val s1 = Stroke(id = "s1", penType = PenType.BALLPOINT, colorArgb = 0, baseWidth = 2f, points = listOf(StrokePoint(1f, 1f)))
        val empty = PageSnapshot(0, emptyList(), emptyList())
        val withOne = PageSnapshot(0, listOf(s1), emptyList())

        history.recordBeforeChange(empty)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        val undone = history.undo(withOne)
        assertEquals(0, undone?.strokes?.size)
        assertTrue(history.canRedo)

        val redone = history.redo(empty)
        assertEquals(1, redone?.strokes?.size)
        assertEquals("s1", redone?.strokes?.first()?.id)
    }

    @Test
    fun shapeRecognizerSnapsArrow() {
        // Horizontal shaft from x=20..180, then sharp arrowhead hook back to (155, 85)
        val pts = mutableListOf<StrokePoint>()
        for (i in 0..16) {
            pts.add(StrokePoint(x = 20f + i * 10f, y = 100f, width = 2.5f))
        }
        pts.add(StrokePoint(x = 170f, y = 94f, width = 2.5f))
        pts.add(StrokePoint(x = 160f, y = 88f, width = 2.5f))
        pts.add(StrokePoint(x = 152f, y = 84f, width = 2.5f))

        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.ARROW, shape!!.kind)
    }

    @Test
    fun shapeRecognizerSnapsTriangle() {
        // Closed equilateral-ish triangle
        val verts = listOf(100f to 20f, 180f to 160f, 20f to 160f, 100f to 20f)
        val pts = mutableListOf<StrokePoint>()
        for (e in 0..2) {
            val (x0, y0) = verts[e]
            val (x1, y1) = verts[e + 1]
            for (s in 0 until 10) {
                val t = s / 10f
                pts.add(StrokePoint(x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, width = 2.5f))
            }
        }
        pts.add(StrokePoint(100f, 20f, width = 2.5f))

        val shape = ShapeRecognizer.recognize(pts, 2.5f)
        assertNotNull(shape)
        assertEquals(RecognizedShapeKind.TRIANGLE, shape!!.kind)
    }

    @Test
    fun strokeRotationRotatesPoints90Degrees() {
        val stroke = Stroke(
            id = "r1",
            penType = PenType.BALLPOINT,
            colorArgb = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = listOf(StrokePoint(110f, 100f))
        )
        val rotated = stroke.rotated(cx = 100f, cy = 100f, angleDeg = 90f)
        assertEquals(100f, rotated.points[0].x, 0.05f)
        assertEquals(110f, rotated.points[0].y, 0.05f)
    }

    @Test
    fun partialEraserExactAndRoundedModes() {
        // Straight horizontal stroke from x=50 to x=150 at y=100
        val pts = List(21) { i -> StrokePoint(x = 50f + i * 5f, y = 100f, width = 4f) }
        val stroke = Stroke(id = "e1", penType = PenType.FOUNTAIN, colorArgb = 0, baseWidth = 4f, points = pts)

        // Exact inside-only erase with circle (100, 100, r=10) should split cleanly near x=90 and x=110
        val exactSegs = LassoEngine.eraseStrokePartially(stroke, 100f, 100f, 10f, exactInsideOnly = true)
        assertEquals(2, exactSegs.size)
        assertEquals(90f, exactSegs[0].points.last().x, 0.5f)
        assertEquals(110f, exactSegs[1].points.first().x, 0.5f)

        // Rounded mode erases slightly outside the circle and tapers the cut ends
        val roundedSegs = LassoEngine.eraseStrokePartially(stroke, 100f, 100f, 10f, exactInsideOnly = false)
        assertEquals(2, roundedSegs.size)
        assertTrue(roundedSegs[0].points.last().x < 89f)
        assertTrue(roundedSegs[0].points.last().width < 4f)
    }
}
