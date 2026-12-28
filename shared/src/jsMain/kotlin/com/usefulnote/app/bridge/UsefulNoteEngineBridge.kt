@file:OptIn(ExperimentalJsExport::class)

package com.usefulnote.app.bridge

import com.usefulnote.app.engine.LassoEngine
import com.usefulnote.app.engine.RecognizedShape
import com.usefulnote.app.engine.RecognizedShapeKind
import com.usefulnote.app.engine.ShapeRecognizer
import com.usefulnote.app.engine.StrokeStabilizer
import com.usefulnote.app.model.AppPreferences
import com.usefulnote.app.model.DefaultStickers
import com.usefulnote.app.model.EraserMode
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.model.PageData
import com.usefulnote.app.model.PaperBackgroundColor
import com.usefulnote.app.model.PaperOrientation
import com.usefulnote.app.model.PaperSize
import com.usefulnote.app.model.PaperTemplate
import com.usefulnote.app.model.PenType
import com.usefulnote.app.model.RectBounds
import com.usefulnote.app.model.StabilizationConfig
import com.usefulnote.app.model.Stroke
import com.usefulnote.app.model.StrokePoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.math.abs
import kotlin.math.hypot

private val bridgeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
private data class Point2D(val x: Float, val y: Float)

@Serializable
private data class RecognizedShapeDto(
    val kind: String,
    val labelJa: String,
    val isClosed: Boolean,
    val points: List<StrokePoint>,
    val vertices: List<Point2D>,
    val startX: Float,
    val startY: Float,
    val controlX: Float = 0f,
    val controlY: Float = 0f,
    val baseWidth: Float = 2f,
    val originalEndX: Float = 0f,
    val originalEndY: Float = 0f,
    val basePoints: List<StrokePoint> = emptyList()
)

@Serializable
private data class LassoSelectionDto(
    val strokeIds: List<String> = emptyList(),
    val imageIds: List<String> = emptyList(),
    val textBoxIds: List<String> = emptyList(),
    val bounds: RectBounds? = null,
    val regionBounds: RectBounds? = null
)

private val stabilizerSessions = mutableMapOf<Int, StrokeStabilizer>()
private var nextSessionId = 1

/**
 * Starts a real-time Kotlin StrokeStabilizer session (identical algorithm to Android app).
 */
@JsExport
fun startStabilizerSession(
    configJson: String,
    penTypeName: String,
    baseWidth: Float,
    isStylus: Boolean
): Int {
    val cfg = runCatching { bridgeJson.decodeFromString<StabilizationConfig>(configJson) }
        .getOrDefault(StabilizationConfig())
    val penType = runCatching { PenType.valueOf(penTypeName) }.getOrDefault(PenType.FOUNTAIN)
    val id = nextSessionId++
    stabilizerSessions[id] = StrokeStabilizer(
        config = cfg,
        penType = penType,
        baseWidth = baseWidth,
        isStylusInput = isStylus
    )
    return id
}

/**
 * Feeds one raw pointer sample and returns interleaved FloatArray [x, y, width, pressure, ...].
 */
@JsExport
fun addStabilizerPointFlat(
    sessionId: Int,
    x: Float,
    y: Float,
    pressure: Float,
    timestampMs: Double
): FloatArray {
    val stab = stabilizerSessions[sessionId] ?: return FloatArray(0)
    val pts = stab.addRawPoint(x, y, pressure, timestampMs.toLong())
    val out = FloatArray(pts.size * 4)
    var i = 0
    for (p in pts) {
        out[i++] = p.x
        out[i++] = p.y
        out[i++] = p.width
        out[i++] = p.pressure
    }
    return out
}

/**
 * Finalizes the stabilizer session (applies tail-flick correction & final smoothing) and returns JSON List<StrokePoint>.
 */
@JsExport
fun finishStabilizerSessionJson(sessionId: Int): String {
    val stab = stabilizerSessions.remove(sessionId) ?: return "[]"
    val finalPts: List<StrokePoint> = stab.finishStroke()
    return bridgeJson.encodeToString(finalPts)
}

@JsExport
fun cancelStabilizerSession(sessionId: Int) {
    stabilizerSessions.remove(sessionId)
}

private fun toDto(shape: RecognizedShape): RecognizedShapeDto {
    val verts = ShapeRecognizer.extractControlVertices(shape.kind, shape.points).map { Point2D(it.first, it.second) }
    return RecognizedShapeDto(
        kind = shape.kind.name,
        labelJa = shape.kind.labelJa,
        isClosed = ShapeRecognizer.isClosedShape(shape.kind),
        points = shape.points,
        vertices = verts,
        startX = shape.startX,
        startY = shape.startY,
        controlX = shape.controlX,
        controlY = shape.controlY,
        baseWidth = shape.baseWidth,
        originalEndX = shape.originalEndX,
        originalEndY = shape.originalEndY,
        basePoints = shape.basePoints
    )
}

/**
 * Hold-to-snap shape & math curve recognition (line, arrow, triangle, rectangle, circle, ellipse, parabola, x^3, sin, cos)
 * with magnetic line endpoint snapping to existing strokes.
 */
@JsExport
fun recognizeShapeJson(
    pointsJson: String,
    baseWidth: Float,
    existingStrokesJson: String
): String? {
    val pts = runCatching { bridgeJson.decodeFromString<List<StrokePoint>>(pointsJson) }.getOrNull() ?: return null
    val existing = runCatching { bridgeJson.decodeFromString<List<Stroke>>(existingStrokesJson) }.getOrDefault(emptyList())
    val raw = ShapeRecognizer.recognize(pts, baseWidth) ?: return null
    val snapped = ShapeRecognizer.snapLineToExistingEndpoints(raw, existing, baseWidth)
    return bridgeJson.encodeToString(toDto(snapped))
}

@JsExport
fun adjustSnappedShapeJson(
    shapeDtoJson: String,
    newEndX: Float,
    newEndY: Float,
    existingStrokesJson: String,
    baseWidth: Float
): String? {
    val dto = runCatching { bridgeJson.decodeFromString<RecognizedShapeDto>(shapeDtoJson) }.getOrNull() ?: return null
    val kind = runCatching { RecognizedShapeKind.valueOf(dto.kind) }.getOrNull() ?: return null
    val existing = runCatching { bridgeJson.decodeFromString<List<Stroke>>(existingStrokesJson) }.getOrDefault(emptyList())
    val shape = RecognizedShape(
        kind = kind,
        points = dto.points,
        startX = dto.startX,
        startY = dto.startY,
        controlX = dto.controlX,
        controlY = dto.controlY,
        baseWidth = dto.baseWidth,
        originalEndX = dto.originalEndX,
        originalEndY = dto.originalEndY,
        basePoints = dto.basePoints.ifEmpty { dto.points }
    )
    val adjusted = ShapeRecognizer.snapLineToExistingEndpoints(
        ShapeRecognizer.adjustSnappedShape(shape, newEndX, newEndY),
        existing,
        baseWidth
    )
    return bridgeJson.encodeToString(toDto(adjusted))
}

@JsExport
fun rebuildShapeFromVertexDragJson(
    kindName: String,
    verticesJson: String,
    draggedIdx: Int,
    newX: Float,
    newY: Float,
    baseWidth: Float
): String? {
    val kind = runCatching { RecognizedShapeKind.valueOf(kindName) }.getOrNull() ?: return null
    val verts = runCatching { bridgeJson.decodeFromString<List<Point2D>>(verticesJson) }.getOrNull() ?: return null
    val (newVerts, newPts) = ShapeRecognizer.rebuildShapeFromVertexDrag(
        kind = kind,
        vertices = verts.map { it.x to it.y },
        draggedIdx = draggedIdx,
        newX = newX,
        newY = newY,
        baseWidth = baseWidth
    )
    return bridgeJson.encodeToString(
        RecognizedShapeDto(
            kind = kind.name,
            labelJa = kind.labelJa,
            isClosed = ShapeRecognizer.isClosedShape(kind),
            points = newPts,
            vertices = newVerts.map { Point2D(it.first, it.second) },
            startX = newPts.firstOrNull()?.x ?: 0f,
            startY = newPts.firstOrNull()?.y ?: 0f,
            baseWidth = baseWidth
        )
    )
}

@JsExport
fun generateLinePointsJson(x0: Float, y0: Float, x1: Float, y1: Float, baseWidth: Float): String {
    return bridgeJson.encodeToString(ShapeRecognizer.generateLinePoints(x0, y0, x1, y1, baseWidth))
}

/**
 * Scratch-out gesture detection (identical heuristic to Android app).
 */
@JsExport
fun isScratchOutGestureJson(pointsJson: String): Boolean {
    val pts = runCatching { bridgeJson.decodeFromString<List<StrokePoint>>(pointsJson) }.getOrNull() ?: return false
    if (pts.size < 16) return false
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    var totalLen = 0f
    for (i in pts.indices) {
        val p = pts[i]
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
        if (i > 0) totalLen += hypot(p.x - pts[i - 1].x, p.y - pts[i - 1].y)
    }
    val w = maxX - minX
    val h = maxY - minY
    val diag = hypot(w, h)
    if (diag < 18f || totalLen < diag * 3.1f) return false

    var reversals = 0
    var lastDirX = 0f
    var lastDirY = 0f
    var anchorX = pts.first().x
    var anchorY = pts.first().y
    for (i in 1 until pts.size) {
        val dx = pts[i].x - anchorX
        val dy = pts[i].y - anchorY
        val seg = hypot(dx, dy)
        if (seg >= 7f) {
            val nx = dx / seg
            val ny = dy / seg
            if (lastDirX != 0f || lastDirY != 0f) {
                val dot = nx * lastDirX + ny * lastDirY
                if (dot < -0.45f) reversals++
            }
            lastDirX = nx
            lastDirY = ny
            anchorX = pts[i].x
            anchorY = pts[i].y
        }
    }
    return reversals >= 3 && abs(w) + abs(h) >= 24f
}

@JsExport
fun findLassoSelectionPolygonJson(
    pageJson: String,
    polygonJson: String,
    requireFullEnclosure: Boolean = false
): String {
    val page = bridgeJson.decodeFromString<PageData>(pageJson)
    val poly = bridgeJson.decodeFromString<List<Point2D>>(polygonJson).map { it.x to it.y }
    val sel = LassoEngine.selectInPolygon(page, poly, requireFullEnclosure)
    return bridgeJson.encodeToString(
        LassoSelectionDto(
            strokeIds = sel.strokeIds.toList(),
            imageIds = sel.imageIds.toList(),
            textBoxIds = sel.textBoxIds.toList(),
            bounds = sel.bounds,
            regionBounds = sel.regionBounds
        )
    )
}

@JsExport
fun findLassoSelectionRectJson(
    pageJson: String,
    rectJson: String,
    requireFullEnclosure: Boolean = false
): String {
    val page = bridgeJson.decodeFromString<PageData>(pageJson)
    val rect = bridgeJson.decodeFromString<RectBounds>(rectJson)
    val sel = LassoEngine.selectInRect(page, rect, requireFullEnclosure)
    return bridgeJson.encodeToString(
        LassoSelectionDto(
            strokeIds = sel.strokeIds.toList(),
            imageIds = sel.imageIds.toList(),
            textBoxIds = sel.textBoxIds.toList(),
            bounds = sel.bounds,
            regionBounds = sel.regionBounds
        )
    )
}

@JsExport
fun eraseStrokesAtJson(
    strokesJson: String,
    x: Float,
    y: Float,
    radiusPt: Float,
    eraserModeName: String
): String {
    val strokes = bridgeJson.decodeFromString<List<Stroke>>(strokesJson)
    val mode = runCatching { EraserMode.valueOf(eraserModeName) }.getOrDefault(EraserMode.STROKE)
    val result: List<Stroke> = when (mode) {
        EraserMode.STROKE -> strokes.filterNot { LassoEngine.doesEraserHitStroke(it, x, y, radiusPt) }
        EraserMode.HIGHLIGHTER_ONLY -> strokes.filterNot {
            it.penType == PenType.HIGHLIGHTER && LassoEngine.doesEraserHitStroke(it, x, y, radiusPt)
        }
        EraserMode.PARTIAL_EXACT -> strokes.flatMap { st ->
            if (LassoEngine.doesEraserHitStroke(st, x, y, radiusPt)) {
                LassoEngine.eraseStrokePartially(st, x, y, radiusPt, exactInsideOnly = true)
            } else {
                listOf(st)
            }
        }
        EraserMode.PARTIAL_ROUNDED -> strokes.flatMap { st ->
            if (LassoEngine.doesEraserHitStroke(st, x, y, radiusPt)) {
                LassoEngine.eraseStrokePartially(st, x, y, radiusPt, exactInsideOnly = false)
            } else {
                listOf(st)
            }
        }
    }
    return bridgeJson.encodeToString(result)
}

@JsExport
fun defaultPreferencesJson(): String = bridgeJson.encodeToString(AppPreferences())

@JsExport
fun defaultStickersJson(): String = bridgeJson.encodeToString(DefaultStickers.presets())

@JsExport
fun getTranslationsJson(langName: String): String {
    val lang = runCatching { com.usefulnote.app.model.AppLanguage.valueOf(langName) }
        .getOrDefault(com.usefulnote.app.model.AppLanguage.SYSTEM)
    return bridgeJson.encodeToString(com.usefulnote.app.model.AppStrings.mapFor(lang))
}

@JsExport
fun createNewNotebookJson(
    title: String,
    paperSizeName: String,
    orientationName: String,
    templateName: String,
    bgColorName: String,
    folderName: String
): String {
    val size = runCatching { PaperSize.valueOf(paperSizeName) }.getOrDefault(PaperSize.A4)
    val orientation = runCatching { PaperOrientation.valueOf(orientationName) }.getOrDefault(PaperOrientation.PORTRAIT)
    val template = runCatching { PaperTemplate.valueOf(templateName) }.getOrDefault(PaperTemplate.GRID_5MM)
    val bg = runCatching { PaperBackgroundColor.valueOf(bgColorName) }.getOrDefault(PaperBackgroundColor.WHITE)
    val (w, h) = if (orientation == PaperOrientation.LANDSCAPE) size.heightPt to size.widthPt else size.widthPt to size.heightPt
    val nb = Notebook(
        title = title.ifBlank { "無題のノート" },
        defaultPaperSize = size,
        defaultOrientation = orientation,
        defaultTemplate = template,
        defaultBackgroundColor = bg,
        folderName = folderName,
        pages = listOf(
            PageData(
                widthPt = w,
                heightPt = h,
                template = template,
                backgroundColor = bg
            )
        )
    )
    return bridgeJson.encodeToString(nb)
}
