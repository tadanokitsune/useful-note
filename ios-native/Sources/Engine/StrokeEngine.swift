import Foundation
import CoreGraphics

// MARK: - Stroke Stabilizer (matches Android/KMP StrokeStabilizer)

final class StrokeStabilizer {
    private let config: StabilizationConfig
    private let penType: PenType
    private let baseWidth: Double
    private let isPrecisionPointer: Bool

    private var rawPoints: [StrokePoint] = []
    private var smoothed: [StrokePoint] = []
    private var lastX: Double = 0
    private var lastY: Double = 0
    private var lastWidth: Double = 2.0

    init(config: StabilizationConfig, penType: PenType, baseWidth: Double, isPrecisionPointer: Bool) {
        self.config = config
        self.penType = penType
        self.baseWidth = baseWidth
        self.isPrecisionPointer = isPrecisionPointer
        self.lastWidth = baseWidth
    }

    func addPoint(x: Double, y: Double, pressure: Double, timestampMs: Int64) -> [StrokePoint] {
        let p = max(0.05, min(1.0, pressure))
        if rawPoints.isEmpty {
            let startW = computeWidth(velocity: 0, pressure: p, isStart: true)
            let pt = StrokePoint(x: x, y: y, pressure: p, timestampMs: timestampMs, width: startW)
            rawPoints.append(pt)
            smoothed.append(pt)
            lastX = x; lastY = y; lastWidth = startW
            return smoothed
        }

        let prev = rawPoints.last!
        let dist = hypot(x - prev.x, y - prev.y)
        let minStep = isPrecisionPointer ? 0.35 : (0.5 + config.jitterFilterStrength * 1.2)
        if dist < minStep { return smoothed }

        let dt = max(1.0, Double(timestampMs - prev.timestampMs))
        let velocity = dist / dt // pt per ms

        let alpha = max(0.18, min(1.0, 1.0 - config.smoothingStrength * 0.65))
        let sx = lastX + (x - lastX) * alpha
        let sy = lastY + (y - lastY) * alpha
        let targetW = computeWidth(velocity: velocity, pressure: p, isStart: false)
        let sw = lastWidth + (targetW - lastWidth) * 0.38

        let pt = StrokePoint(x: sx, y: sy, pressure: p, timestampMs: timestampMs, width: sw)
        rawPoints.append(StrokePoint(x: x, y: y, pressure: p, timestampMs: timestampMs, width: sw))
        smoothed.append(pt)
        lastX = sx; lastY = sy; lastWidth = sw
        return smoothed
    }

    func finish() -> [StrokePoint] {
        guard smoothed.count >= 2 else { return smoothed }
        // Catch up final point so fast strokes are never shortened
        if let rawLast = rawPoints.last, let smLast = smoothed.last {
            if hypot(rawLast.x - smLast.x, rawLast.y - smLast.y) > 0.6 {
                smoothed.append(StrokePoint(x: rawLast.x, y: rawLast.y, pressure: rawLast.pressure, timestampMs: rawLast.timestampMs, width: lastWidth))
            }
        }
        // Subtle natural calligraphy start/end taper for Fountain & Brush
        if penType == .FOUNTAIN || penType == .BRUSH {
            let startBoost = penType == .BRUSH ? 1.14 : 1.08
            let headCount = min(5, smoothed.count)
            for i in 0..<headCount {
                let t = Double(i) / Double(max(1, headCount - 1))
                let st = t * t * (3.0 - 2.0 * t)
                let boost = startBoost - (startBoost - 1.0) * st
                smoothed[i].width = smoothed[i].width * boost
            }
            // Detect flick ("harai") vs stop ("tome") at end using smooth distance-based taper
            if smoothed.count >= 4 {
                let n = smoothed.count
                let lookback = min(3, n - 1)
                let tailDist = hypot(smoothed[n - 1].x - smoothed[n - 1 - lookback].x, smoothed[n - 1].y - smoothed[n - 1 - lookback].y)
                let tailDt = max(1.0, Double(smoothed[n - 1].timestampMs - smoothed[n - 1 - lookback].timestampMs))
                let endVel = tailDist / tailDt
                if endVel > 0.48 {
                    // Measure arc length backwards over the last ~20..32pt and apply smoothstep taper
                    let taperLen = min(34.0, max(12.0, endVel * 22.0))
                    var accDist = 0.0
                    var startIdx = n - 1
                    while startIdx > 1 && accDist < taperLen {
                        accDist += hypot(smoothed[startIdx].x - smoothed[startIdx - 1].x, smoothed[startIdx].y - smoothed[startIdx - 1].y)
                        startIdx -= 1
                    }
                    let totalArc = max(1.0, accDist)
                    var dFromEnd = 0.0
                    for idx in stride(from: n - 1, through: startIdx, by: -1) {
                        if idx < n - 1 {
                            dFromEnd += hypot(smoothed[idx + 1].x - smoothed[idx].x, smoothed[idx + 1].y - smoothed[idx].y)
                        }
                        let u = min(1.0, max(0.0, dFromEnd / totalArc)) // 0 at tip, 1 at taper start
                        let smooth = u * u * (3.0 - 2.0 * u)
                        let factor = 0.14 + 0.86 * smooth
                        smoothed[idx].width = max(0.32, smoothed[idx].width * factor)
                    }
                }
            }
        }
        return smoothed
    }

    private func computeWidth(velocity: Double, pressure: Double, isStart: Bool) -> Double {
        if penType == .HIGHLIGHTER {
            return baseWidth
        }
        let pSens = max(0.0, min(1.0, config.pressureSensitivity))
        // Natural Apple Pencil pressure curve: 0% = uniform width, 100% = wide dynamic range
        let pressFactor: Double
        if isPrecisionPointer && pSens > 0.001 {
            let norm = (pressure - 0.42) * 2.0 // roughly -0.74 .. +1.16
            pressFactor = max(0.26, min(1.85, 1.0 + norm * (0.78 * pSens)))
        } else {
            pressFactor = 1.0
        }
        if penType == .BALLPOINT {
            return max(0.35, baseWidth * pressFactor)
        }
        if penType == .PENCIL {
            return max(0.35, baseWidth * pressFactor)
        }
        let velFactor = max(0.55, min(1.18, 1.08 - velocity * 0.22 * config.velocityWidthDynamics))
        let startFactor = isStart ? (penType == .BRUSH ? 1.10 : 1.05) : 1.0
        return max(0.35, baseWidth * velFactor * pressFactor * startFactor)
    }
}

// MARK: - Shape & Math Curve Recognizer (Lines, Circles, Rects, Triangles, sin/cos/x²/x³)

struct RecognizedShape {
    enum Kind { case line, polyline, circle, ellipse, triangle, rectangle, mathCurve }
    let kind: Kind
    let labelJa: String
    let isClosed: Bool
    var points: [StrokePoint]
    var vertices: [CGPoint]
}

enum ShapeRecognizer {
    static func recognize(points: [StrokePoint], existingStrokes: [Stroke] = []) -> RecognizedShape? {
        guard points.count >= 3 else { return nil }
        let first = points.first!
        let last = points.last!
        let baseW = points.map(\.width).reduce(0, +) / Double(points.count)

        var totalLen = 0.0
        for i in 1..<points.count {
            totalLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        guard totalLen > 14 else { return nil }

        let directDist = hypot(last.x - first.x, last.y - first.y)

        // 1. Straight line (require small perpendicular deviation so gentle sin/x³ curves are NOT stolen!)
        var maxLineDev = 0.0
        if directDist > 12 {
            for p in points {
                let d = pointToSegDist(px: p.x, py: p.y, ax: first.x, ay: first.y, bx: last.x, by: last.y)
                if d > maxLineDev { maxLineDev = d }
            }
        }
        if directDist > 12 && totalLen / directDist < 1.12 && maxLineDev / directDist < 0.065 {
            var p0 = CGPoint(x: first.x, y: first.y)
            var p1 = CGPoint(x: last.x, y: last.y)
            p0 = snapEndpoint(p0, existingStrokes: existingStrokes)
            p1 = snapEndpoint(p1, existingStrokes: existingStrokes)
            let linePts = sampleLine(from: p0, to: p1, width: baseW, steps: 24)
            return RecognizedShape(kind: .line, labelJa: "直線", isClosed: false, points: linePts, vertices: [p0, p1])
        }

        // Compute bounding box
        var minX = first.x, maxX = first.x, minY = first.y, maxY = first.y
        for p in points {
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minY = min(minY, p.y); maxY = max(maxY, p.y)
        }
        let bw = max(1, maxX - minX)
        let bh = max(1, maxY - minY)
        let diag = hypot(bw, bh)
        let isClosed = directDist < max(26, diag * 0.24)

        // 2. Closed shapes: Circle / Ellipse / Triangle / Rectangle
        if isClosed && diag > 24 {
            let cx = (minX + maxX) * 0.5
            let cy = (minY + maxY) * 0.5
            let rx = bw * 0.5
            let ry = bh * 0.5

            // Check ellipse/circle radial fit
            var radialErrSum = 0.0
            for p in points {
                let nx = (p.x - cx) / max(1, rx)
                let ny = (p.y - cy) / max(1, ry)
                radialErrSum += abs(hypot(nx, ny) - 1.0)
            }
            let meanRadialErr = radialErrSum / Double(points.count)
            if meanRadialErr < 0.16 {
                let aspect = min(rx, ry) / max(rx, ry)
                let isCircle = aspect > 0.82
                let finalRx = isCircle ? (rx + ry) * 0.5 : rx
                let finalRy = isCircle ? (rx + ry) * 0.5 : ry
                let pts = sampleEllipse(cx: cx, cy: cy, rx: finalRx, ry: finalRy, width: baseW)
                let verts = [
                    CGPoint(x: cx - finalRx, y: cy),
                    CGPoint(x: cx + finalRx, y: cy),
                    CGPoint(x: cx, y: cy - finalRy),
                    CGPoint(x: cx, y: cy + finalRy)
                ]
                return RecognizedShape(kind: isCircle ? .circle : .ellipse, labelJa: isCircle ? "円" : "楕円", isClosed: true, points: pts, vertices: verts)
            }

            // Simplify polygon corners
            let corners = detectPolygonCorners(points: points, eps: max(8, diag * 0.08))
            if corners.count == 3 {
                let pts = samplePolygon(corners: corners, width: baseW)
                return RecognizedShape(kind: .triangle, labelJa: "三角形", isClosed: true, points: pts, vertices: corners)
            } else {
                let rectCorners = [
                    CGPoint(x: minX, y: minY),
                    CGPoint(x: maxX, y: minY),
                    CGPoint(x: maxX, y: maxY),
                    CGPoint(x: minX, y: maxY)
                ]
                let pts = samplePolygon(corners: rectCorners, width: baseW)
                return RecognizedShape(kind: .rectangle, labelJa: "四角形", isClosed: true, points: pts, vertices: rectCorners)
            }
        }

        // 3. Mathematical Curves (sin / cos / parabola x² / cubic x³ & S-curve with extrema)
        if !isClosed && bw > 24 && bh > 8 && abs(last.x - first.x) > bw * 0.50 {
            let sorted = points.sorted { $0.x < $1.x }
            let x0 = sorted.first!.x
            let x1 = sorted.last!.x
            let spanX = max(1, x1 - x0)
            let midY = (minY + maxY) * 0.5
            let ampY = max(4, bh * 0.5)
            let drawnRightToLeft = first.x > last.x

            func fitError(_ fn: (Double) -> Double) -> Double {
                var sum = 0.0
                for p in sorted {
                    let t = (p.x - x0) / spanX // 0..1
                    let pred = midY - fn(t) * ampY
                    sum += abs(p.y - pred)
                }
                return sum / Double(sorted.count) / ampY
            }

            let candidates: [(String, (Double) -> Double)] = [
                ("sin曲線", { t in sin(t * 2.0 * .pi) }),
                ("−sin曲線", { t in -sin(t * 2.0 * .pi) }),
                ("cos曲線", { t in cos(t * 2.0 * .pi) }),
                ("−cos曲線", { t in -cos(t * 2.0 * .pi) }),
                ("sin半周期", { t in 2.0 * sin(t * .pi) - 1.0 }),
                ("−sin半周期", { t in 1.0 - 2.0 * sin(t * .pi) }),
                ("放物線 (x²)", { t in let u = t * 2.0 - 1.0; return 2.0 * u * u - 1.0 }),
                ("放物線 (−x²)", { t in let u = t * 2.0 - 1.0; return 1.0 - 2.0 * u * u }),
                ("3次曲線 (x³)", { t in let u = t * 2.0 - 1.0; return u * u * u }),
                ("3次曲線 (−x³)", { t in let u = t * 2.0 - 1.0; return -(u * u * u) }),
                ("3次曲線 (N字)", { t in let u = (t * 2.0 - 1.0) * 1.15; return max(-1.0, min(1.0, (u * u * u - 0.85 * u) / 0.55)) }),
                ("3次曲線 (逆N字)", { t in let u = (t * 2.0 - 1.0) * 1.15; return max(-1.0, min(1.0, -(u * u * u - 0.85 * u) / 0.55)) }),
            ]

            if let best = candidates.min(by: { fitError($0.1) < fitError($1.1) }), fitError(best.1) < 0.36 {
                var curvePts: [StrokePoint] = []
                let steps = 56
                for i in 0...steps {
                    let rawT = Double(i) / Double(steps)
                    let t = drawnRightToLeft ? (1.0 - rawT) : rawT
                    let x = x0 + t * spanX
                    let y = midY - best.1(t) * ampY
                    curvePts.append(StrokePoint(x: x, y: y, pressure: 0.55, timestampMs: 0, width: baseW))
                }
                return RecognizedShape(
                    kind: .mathCurve,
                    labelJa: best.0,
                    isClosed: false,
                    points: curvePts,
                    vertices: [CGPoint(x: curvePts.first!.x, y: curvePts.first!.y), CGPoint(x: curvePts.last!.x, y: curvePts.last!.y)]
                )
            }
        }

        // 4. Open sharp-cornered polyline (折れ線: L, V, Z, zigzag, multi-segment lines)
        if !isClosed && totalLen > 36 {
            let eps = max(8.0, totalLen * 0.045)
            let simplified = rdpSimplifyOpen(points: points, eps: eps)
            if simplified.count >= 3 && simplified.count <= 7 {
                var valid = true
                var sharpCount = 0
                for i in 0..<(simplified.count - 1) {
                    if hypot(simplified[i + 1].x - simplified[i].x, simplified[i + 1].y - simplified[i].y) < 16 {
                        valid = false; break
                    }
                }
                if valid {
                    for i in 1..<(simplified.count - 1) {
                        let ax = simplified[i].x - simplified[i - 1].x
                        let ay = simplified[i].y - simplified[i - 1].y
                        let bx = simplified[i + 1].x - simplified[i].x
                        let by = simplified[i + 1].y - simplified[i].y
                        let la = max(1, hypot(ax, ay))
                        let lb = max(1, hypot(bx, by))
                        let dot = max(-1.0, min(1.0, Double((ax * bx + ay * by) / (la * lb))))
                        let turnDeg = acos(dot) * 180.0 / .pi
                        if turnDeg < 24.0 || turnDeg > 165.0 { valid = false; break }
                        if turnDeg >= 32.0 { sharpCount += 1 }
                    }
                }
                if valid && sharpCount > 0 {
                    var errSum = 0.0
                    for p in points {
                        var best = Double.greatestFiniteMagnitude
                        for i in 0..<(simplified.count - 1) {
                            let d = pointToSegDist(px: p.x, py: p.y, ax: Double(simplified[i].x), ay: Double(simplified[i].y), bx: Double(simplified[i + 1].x), by: Double(simplified[i + 1].y))
                            if d < best { best = d }
                        }
                        errSum += best
                    }
                    if errSum / Double(points.count) <= max(5.0, totalLen * 0.022) {
                        var verts = simplified
                        verts[0] = snapEndpoint(verts[0], existingStrokes: existingStrokes)
                        verts[verts.count - 1] = snapEndpoint(verts[verts.count - 1], existingStrokes: existingStrokes)
                        let pts = samplePolyline(corners: verts, width: baseW)
                        return RecognizedShape(kind: .polyline, labelJa: "折れ線", isClosed: false, points: pts, vertices: verts)
                    }
                }
            }
        }

        return nil
    }

    static func rebuildFromVertices(shape: RecognizedShape, vertices: [CGPoint], baseWidth: Double) -> [StrokePoint] {
        switch shape.kind {
        case .line:
            guard vertices.count >= 2 else { return shape.points }
            return sampleLine(from: vertices[0], to: vertices[1], width: baseWidth, steps: 24)
        case .polyline:
            guard vertices.count >= 2 else { return shape.points }
            return samplePolyline(corners: vertices, width: baseWidth)
        case .triangle, .rectangle:
            return samplePolygon(corners: vertices, width: baseWidth)
        case .circle, .ellipse:
            guard vertices.count >= 4 else { return shape.points }
            let cx = (vertices[0].x + vertices[1].x) * 0.5
            let cy = (vertices[2].y + vertices[3].y) * 0.5
            let rx = max(6, abs(vertices[1].x - vertices[0].x) * 0.5)
            let ry = max(6, abs(vertices[3].y - vertices[2].y) * 0.5)
            return sampleEllipse(cx: cx, cy: cy, rx: rx, ry: ry, width: baseWidth)
        case .mathCurve:
            return shape.points
        }
    }

    private static func snapEndpoint(_ pt: CGPoint, existingStrokes: [Stroke], threshold: CGFloat = 14) -> CGPoint {
        var best = pt
        var bestDist = threshold
        for st in existingStrokes where st.isStraightLine || st.isShape {
            if let a = st.points.first {
                let d = hypot(CGFloat(a.x) - pt.x, CGFloat(a.y) - pt.y)
                if d < bestDist { bestDist = d; best = CGPoint(x: a.x, y: a.y) }
            }
            if let b = st.points.last {
                let d = hypot(CGFloat(b.x) - pt.x, CGFloat(b.y) - pt.y)
                if d < bestDist { bestDist = d; best = CGPoint(x: b.x, y: b.y) }
            }
        }
        return best
    }

    private static func sampleLine(from a: CGPoint, to b: CGPoint, width: Double, steps: Int) -> [StrokePoint] {
        (0...steps).map { i in
            let t = Double(i) / Double(steps)
            return StrokePoint(x: Double(a.x) + (Double(b.x) - Double(a.x)) * t, y: Double(a.y) + (Double(b.y) - Double(a.y)) * t, pressure: 0.5, timestampMs: 0, width: width)
        }
    }

    private static func sampleEllipse(cx: Double, cy: Double, rx: Double, ry: Double, width: Double) -> [StrokePoint] {
        let steps = 64
        return (0...steps).map { i in
            let ang = Double(i) / Double(steps) * 2.0 * .pi
            return StrokePoint(x: cx + cos(ang) * rx, y: cy + sin(ang) * ry, pressure: 0.5, timestampMs: 0, width: width)
        }
    }

    private static func samplePolygon(corners: [CGPoint], width: Double) -> [StrokePoint] {
        guard corners.count >= 2 else { return [] }
        var pts: [StrokePoint] = []
        for i in 0..<corners.count {
            let a = corners[i]
            let b = corners[(i + 1) % corners.count]
            let seg = sampleLine(from: a, to: b, width: width, steps: 12)
            pts.append(contentsOf: i == 0 ? seg : Array(seg.dropFirst()))
        }
        return pts
    }

    private static func samplePolyline(corners: [CGPoint], width: Double) -> [StrokePoint] {
        guard corners.count >= 2 else { return [] }
        var pts: [StrokePoint] = []
        for i in 0..<(corners.count - 1) {
            let seg = sampleLine(from: corners[i], to: corners[i + 1], width: width, steps: 12)
            pts.append(contentsOf: i == 0 ? seg : Array(seg.dropFirst()))
        }
        return pts
    }

    private static func pointToSegDist(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double) -> Double {
        let dx = bx - ax, dy = by - ay
        let lenSq = dx * dx + dy * dy
        if lenSq < 1e-6 { return hypot(px - ax, py - ay) }
        let t = max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / lenSq))
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    private static func rdpSimplifyOpen(points: [StrokePoint], eps: Double) -> [CGPoint] {
        func dp(_ pts: [StrokePoint]) -> [StrokePoint] {
            guard pts.count > 2 else { return pts }
            let a = pts.first!, b = pts.last!
            var maxDist = 0.0, idx = 0
            for i in 1..<(pts.count - 1) {
                let d = pointToSegDist(px: pts[i].x, py: pts[i].y, ax: a.x, ay: a.y, bx: b.x, by: b.y)
                if d > maxDist { maxDist = d; idx = i }
            }
            if maxDist > eps {
                let left = dp(Array(pts[0...idx]))
                let right = dp(Array(pts[idx..<pts.count]))
                return Array(left.dropLast()) + right
            }
            return [a, b]
        }
        return dp(points).map { CGPoint(x: $0.x, y: $0.y) }
    }

    private static func detectPolygonCorners(points: [StrokePoint], eps: Double) -> [CGPoint] {
        // Douglas-Peucker simplification
        func dp(_ pts: [StrokePoint], _ eps: Double) -> [StrokePoint] {
            guard pts.count > 2 else { return pts }
            let a = pts.first!, b = pts.last!
            var maxDist = 0.0, idx = 0
            let dx = b.x - a.x, dy = b.y - a.y
            let len = max(1e-6, hypot(dx, dy))
            for i in 1..<(pts.count - 1) {
                let d = abs(dy * pts[i].x - dx * pts[i].y + b.x * a.y - b.y * a.x) / len
                if d > maxDist { maxDist = d; idx = i }
            }
            if maxDist > eps {
                let left = dp(Array(pts[0...idx]), eps)
                let right = dp(Array(pts[idx..<pts.count]), eps)
                return Array(left.dropLast()) + right
            }
            return [a, b]
        }
        let simp = dp(points, eps)
        var out = simp.map { CGPoint(x: $0.x, y: $0.y) }
        if out.count > 1, hypot(out.first!.x - out.last!.x, out.first!.y - out.last!.y) < eps * 1.5 {
            out.removeLast()
        }
        return out
    }

    // MARK: - Dedicated Shape Tool Helpers (Line/Curve/Arrow, Rectangle, Ellipse)

    static func buildRectPoints(from a: CGPoint, to b: CGPoint, pressure: Double = 0.65) -> [StrokePoint] {
        let minX = min(a.x, b.x), maxX = max(a.x, b.x)
        let minY = min(a.y, b.y), maxY = max(a.y, b.y)
        let corners = [
            CGPoint(x: minX, y: minY),
            CGPoint(x: maxX, y: minY),
            CGPoint(x: maxX, y: maxY),
            CGPoint(x: minX, y: maxY),
            CGPoint(x: minX, y: minY)
        ]
        var pts: [StrokePoint] = []
        for i in 0..<4 {
            let p0 = corners[i], p1 = corners[i + 1]
            let steps = 10
            for s in 0...steps {
                if i > 0 && s == 0 { continue }
                let t = Double(s) / Double(steps)
                pts.append(StrokePoint(
                    x: Double(p0.x) + (Double(p1.x) - Double(p0.x)) * t,
                    y: Double(p0.y) + (Double(p1.y) - Double(p0.y)) * t,
                    pressure: pressure
                ))
            }
        }
        return pts
    }

    static func buildEllipsePoints(from a: CGPoint, to b: CGPoint, pressure: Double = 0.65) -> [StrokePoint] {
        let cx = Double(a.x + b.x) * 0.5
        let cy = Double(a.y + b.y) * 0.5
        let rx = max(2.0, abs(Double(b.x - a.x)) * 0.5)
        let ry = max(2.0, abs(Double(b.y - a.y)) * 0.5)
        let steps = 64
        var pts: [StrokePoint] = []
        pts.reserveCapacity(steps + 1)
        for i in 0...steps {
            let ang = Double(i) / Double(steps) * Double.pi * 2.0
            pts.append(StrokePoint(x: cx + cos(ang) * rx, y: cy + sin(ang) * ry, pressure: pressure))
        }
        return pts
    }

    private static func arrowWingPoints(tip: CGPoint, from: CGPoint, wingLen: Double) -> [StrokePoint] {
        // Vector pointing from tip BACK along the shaft
        let dx = Double(from.x - tip.x)
        let dy = Double(from.y - tip.y)
        let len = max(1e-5, hypot(dx, dy))
        let bx = dx / len, by = dy / len
        let angle = 28.0 * Double.pi / 180.0
        let c = cos(angle), s = sin(angle)
        let lx = Double(tip.x) + (bx * c - by * s) * wingLen
        let ly = Double(tip.y) + (bx * s + by * c) * wingLen
        let rx = Double(tip.x) + (bx * c + by * s) * wingLen
        let ry = Double(tip.y) + (-bx * s + by * c) * wingLen
        return [
            StrokePoint(x: Double(tip.x), y: Double(tip.y), pressure: 0.65),
            StrokePoint(x: lx, y: ly, pressure: 0.65),
            StrokePoint(x: Double(tip.x), y: Double(tip.y), pressure: 0.65),
            StrokePoint(x: rx, y: ry, pressure: 0.65),
            StrokePoint(x: Double(tip.x), y: Double(tip.y), pressure: 0.65)
        ]
    }

    /// Instantly converts a stroke drawn with the Shape Tool on pen-up (no long-press needed!)
    static func finalizeShapeToolStroke(
        _ stroke: Stroke,
        mode: ShapeToolMode,
        arrowMode: ShapeArrowMode,
        curvePreset: MathCurvePreset = .PARABOLA,
        existingStrokes: [Stroke],
        autoFill: Bool
    ) -> Stroke {
        var out = stroke
        out.isShape = true
        guard stroke.points.count >= 2 else { return out }
        let start = CGPoint(x: stroke.points.first!.x, y: stroke.points.first!.y)
        let end = CGPoint(x: stroke.points.last!.x, y: stroke.points.last!.y)

        switch mode {
        case .RECTANGLE:
            out.points = buildRectPoints(from: start, to: end)
            if autoFill { out.fillColorArgb = stroke.colorArgb }
            return out

        case .ELLIPSE:
            out.points = buildEllipsePoints(from: start, to: end)
            if autoFill { out.fillColorArgb = stroke.colorArgb }
            return out

        case .CURVE:
            out.points = buildMathCurvePoints(rawPoints: stroke.points, preset: curvePreset, baseWidth: stroke.baseWidth)
            return out

        case .LINE_CURVE_ARROW:
            var body: [StrokePoint] = []
            if let snapped = recognize(points: stroke.points, existingStrokes: existingStrokes) {
                if arrowMode == .NONE {
                    out.points = snapped.points
                    out.isStraightLine = (snapped.kind == .line)
                    if snapped.isClosed && autoFill {
                        out.fillColorArgb = stroke.colorArgb
                    }
                    return out
                } else if snapped.kind == .mathCurve || snapped.kind == .line {
                    body = snapped.points
                }
            }
            if body.isEmpty {
                // Straight line vs smooth curve (single arc OR multi-inflection Catmull-Rom spline)
                let chord = max(1.0, hypot(Double(end.x - start.x), Double(end.y - start.y)))
                var maxDev = 0.0
                var furthest = stroke.points[stroke.points.count / 2]
                var minSigned = 0.0
                var maxSigned = 0.0
                let ux = (Double(end.x) - Double(start.x)) / chord
                let uy = (Double(end.y) - Double(start.y)) / chord
                for pt in stroke.points {
                    let d = pointToSegDist(px: pt.x, py: pt.y, ax: Double(start.x), ay: Double(start.y), bx: Double(end.x), by: Double(end.y))
                    if d > maxDev { maxDev = d; furthest = pt }
                    let cross = (pt.x - Double(start.x)) * uy - (pt.y - Double(start.y)) * ux
                    if cross < minSigned { minSigned = cross }
                    if cross > maxSigned { maxSigned = cross }
                }
                if maxDev / chord < 0.08 {
                    // Crisp straight line
                    let steps = 20
                    for i in 0...steps {
                        let t = Double(i) / Double(steps)
                        body.append(StrokePoint(
                            x: Double(start.x) + (Double(end.x) - Double(start.x)) * t,
                            y: Double(start.y) + (Double(end.y) - Double(start.y)) * t,
                            pressure: 0.65,
                            width: stroke.baseWidth
                        ))
                    }
                    out.isStraightLine = (arrowMode == .NONE)
                } else if minSigned < -chord * 0.05 && maxSigned > chord * 0.05 {
                    // S-curve / wave (has points on BOTH sides of the chord): smooth Catmull-Rom spline!
                    let ctrl = rdpSimplifyOpen(points: stroke.points, eps: max(4.0, chord * 0.03))
                    if ctrl.count >= 3 {
                        let segSteps = 12
                        for i in 0..<(ctrl.count - 1) {
                            let p0x = Double(ctrl[max(0, i - 1)].x), p0y = Double(ctrl[max(0, i - 1)].y)
                            let p1x = Double(ctrl[i].x), p1y = Double(ctrl[i].y)
                            let p2x = Double(ctrl[i + 1].x), p2y = Double(ctrl[i + 1].y)
                            let p3x = Double(ctrl[min(ctrl.count - 1, i + 2)].x), p3y = Double(ctrl[min(ctrl.count - 1, i + 2)].y)
                            for s in 0..<segSteps {
                                let t = Double(s) / Double(segSteps)
                                let t2 = t * t
                                let t3 = t2 * t
                                let x = 0.5 * ((2 * p1x) + (-p0x + p2x) * t + (2 * p0x - 5 * p1x + 4 * p2x - p3x) * t2 + (-p0x + 3 * p1x - 3 * p2x + p3x) * t3)
                                let y = 0.5 * ((2 * p1y) + (-p0y + p2y) * t + (2 * p0y - 5 * p1y + 4 * p2y - p3y) * t2 + (-p0y + 3 * p1y - 3 * p2y + p3y) * t3)
                                body.append(StrokePoint(x: x, y: y, pressure: 0.65, width: stroke.baseWidth))
                            }
                        }
                        if let lastC = ctrl.last {
                            body.append(StrokePoint(x: Double(lastC.x), y: Double(lastC.y), pressure: 0.65, width: stroke.baseWidth))
                        }
                    }
                }
                if body.isEmpty {
                    // Smooth single-arc quadratic Bézier curve through furthest midpoint
                    let ctrlX = 2.0 * furthest.x - 0.5 * (Double(start.x) + Double(end.x))
                    let ctrlY = 2.0 * furthest.y - 0.5 * (Double(start.y) + Double(end.y))
                    let steps = 32
                    for i in 0...steps {
                        let t = Double(i) / Double(steps)
                        let omt = 1.0 - t
                        let x = omt * omt * Double(start.x) + 2.0 * omt * t * ctrlX + t * t * Double(end.x)
                        let y = omt * omt * Double(start.y) + 2.0 * omt * t * ctrlY + t * t * Double(end.y)
                        body.append(StrokePoint(x: x, y: y, pressure: 0.65, width: stroke.baseWidth))
                    }
                }
            }
            let wingLen = max(11.0, min(26.0, stroke.baseWidth * 4.2))
            var finalPts: [StrokePoint] = []
            if arrowMode == .BOTH && body.count >= 4 {
                let sTip = CGPoint(x: body[0].x, y: body[0].y)
                let sFrom = CGPoint(x: body[min(3, body.count - 1)].x, y: body[min(3, body.count - 1)].y)
                finalPts.append(contentsOf: arrowWingPoints(tip: sTip, from: sFrom, wingLen: wingLen))
            }
            finalPts.append(contentsOf: body)
            if (arrowMode == .END || arrowMode == .BOTH) && body.count >= 4 {
                let eTip = CGPoint(x: body[body.count - 1].x, y: body[body.count - 1].y)
                let eFrom = CGPoint(x: body[max(0, body.count - 4)].x, y: body[max(0, body.count - 4)].y)
                finalPts.append(contentsOf: arrowWingPoints(tip: eTip, from: eFrom, wingLen: wingLen))
            }
            out.points = finalPts
            return out
        }
    }

    private static func fitPolyLeastSquares(xs: [Double], ys: [Double], degree: Int) -> [Double]? {
        let m = degree + 1
        guard xs.count >= m else { return nil }
        var a = Array(repeating: Array(repeating: 0.0, count: m), count: m)
        var b = Array(repeating: 0.0, count: m)
        var pows = Array(repeating: 1.0, count: 2 * degree + 1)
        for i in 0..<xs.count {
            let x = xs[i], y = ys[i]
            pows[0] = 1.0
            for k in 1...(2 * degree) { pows[k] = pows[k - 1] * x }
            for r in 0..<m {
                b[r] += pows[r] * y
                for c in 0..<m {
                    a[r][c] += pows[r + c]
                }
            }
        }
        // Mild ridge regularization for numerical stability
        for r in 0..<m { a[r][r] += 1e-5 }
        // Gaussian elimination with partial pivoting
        for col in 0..<m {
            var pivot = col
            for row in (col + 1)..<m {
                if abs(a[row][col]) > abs(a[pivot][col]) { pivot = row }
            }
            if abs(a[pivot][col]) < 1e-11 { return nil }
            if pivot != col {
                a.swapAt(col, pivot)
                b.swapAt(col, pivot)
            }
            let diag = a[col][col]
            for row in (col + 1)..<m {
                let factor = a[row][col] / diag
                for c in col..<m { a[row][c] -= factor * a[col][c] }
                b[row] -= factor * b[col]
            }
        }
        var sol = Array(repeating: 0.0, count: m)
        for r in stride(from: m - 1, through: 0, by: -1) {
            var sum = b[r]
            for c in (r + 1)..<m { sum -= a[r][c] * sol[c] }
            sol[r] = sum / a[r][r]
        }
        return sol
    }

    private static func evalPolyCoeffs(_ coeffs: [Double], t: Double) -> Double {
        var acc = 0.0, p = 1.0
        for c in coeffs { acc += c * p; p *= t }
        return acc
    }

    private static func solveSinusoidForOmega(us: [Double], ys: [Double], omega: Double) -> (a: Double, b: Double, c: Double, rmse: Double)? {
        var m = Array(repeating: Array(repeating: 0.0, count: 3), count: 3)
        var rhs = Array(repeating: 0.0, count: 3)
        for i in 0..<us.count {
            let s = sin(omega * us[i])
            let c = cos(omega * us[i])
            let y = ys[i]
            m[0][0] += s * s; m[0][1] += s * c; m[0][2] += s
            m[1][1] += c * c; m[1][2] += c
            m[2][2] += 1.0
            rhs[0] += s * y; rhs[1] += c * y; rhs[2] += y
        }
        m[1][0] = m[0][1]; m[2][0] = m[0][2]; m[2][1] = m[1][2]
        m[0][0] += 1e-6; m[1][1] += 1e-6; m[2][2] += 1e-6
        // 3x3 Gaussian elimination
        for col in 0..<3 {
            var pivot = col
            for row in (col + 1)..<3 {
                if abs(m[row][col]) > abs(m[pivot][col]) { pivot = row }
            }
            if abs(m[pivot][col]) < 1e-11 { return nil }
            if pivot != col { m.swapAt(col, pivot); rhs.swapAt(col, pivot) }
            let diag = m[col][col]
            for row in (col + 1)..<3 {
                let f = m[row][col] / diag
                for c in col..<3 { m[row][c] -= f * m[col][c] }
                rhs[row] -= f * rhs[col]
            }
        }
        var sol = [0.0, 0.0, 0.0]
        for r in stride(from: 2, through: 0, by: -1) {
            var sum = rhs[r]
            for c in (r + 1)..<3 { sum -= m[r][c] * sol[c] }
            sol[r] = sum / m[r][r]
        }
        var errSq = 0.0
        for i in 0..<us.count {
            let pred = sol[0] * sin(omega * us[i]) + sol[1] * cos(omega * us[i]) + sol[2]
            let d = pred - ys[i]
            errSq += d * d
        }
        return (sol[0], sol[1], sol[2], sqrt(errSq / Double(us.count)))
    }

    private static func fitSinusoidFreePeriod(us: [Double], ys: [Double]) -> (a: Double, b: Double, c: Double, omega: Double)? {
        guard us.count >= 6 else { return nil }
        let minW = 0.5 * Double.pi   // 1/4 period
        let maxW = 10.0 * Double.pi  // 5 full periods
        let coarseSteps = 95
        var best: (a: Double, b: Double, c: Double, omega: Double, rmse: Double)? = nil
        for k in 0...coarseSteps {
            let w = minW + (maxW - minW) * Double(k) / Double(coarseSteps)
            if let fit = solveSinusoidForOmega(us: us, ys: ys, omega: w) {
                if best == nil || fit.rmse < best!.rmse {
                    best = (fit.a, fit.b, fit.c, w, fit.rmse)
                }
            }
        }
        guard let coarseBest = best else { return nil }
        let stepW = (maxW - minW) / Double(coarseSteps)
        var refined = coarseBest
        for k in -10...10 {
            let w = max(minW, min(maxW, coarseBest.omega + stepW * Double(k) / 10.0))
            if let fit = solveSinusoidForOmega(us: us, ys: ys, omega: w), fit.rmse < refined.rmse {
                refined = (fit.a, fit.b, fit.c, w, fit.rmse)
            }
        }
        return (refined.a, refined.b, refined.c, refined.omega)
    }

    /// Curve-specialized mode generator: fits the user-selected math curve cleanly into the
    /// drawn bounding box while respecting exact hand-drawn shape (least-squares for x²/x³/x⁴,
    /// free-period/phase sinusoid for sin/cos, 4-quadrant detection for 1/x, etc.).
    static func buildMathCurvePoints(
        rawPoints: [StrokePoint],
        preset: MathCurvePreset,
        baseWidth: Double
    ) -> [StrokePoint] {
        guard rawPoints.count >= 2 else { return rawPoints }
        let first = rawPoints.first!
        let last = rawPoints.last!
        let mid = rawPoints[rawPoints.count / 2]
        let q1 = rawPoints[rawPoints.count / 4]
        let q3 = rawPoints[(rawPoints.count * 3) / 4]

        var minX = first.x, maxX = first.x, minY = first.y, maxY = first.y
        for p in rawPoints {
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minY = min(minY, p.y); maxY = max(maxY, p.y)
        }
        let w = max(16.0, maxX - minX)
        let h = max(16.0, maxY - minY)
        let leftToRight = last.x >= first.x
        let leftY = leftToRight ? first.y : last.y
        let rightY = leftToRight ? last.y : first.y
        let rising = leftY >= rightY // screen Y decreases upward
        let avgEndY = (first.y + last.y) * 0.5

        if preset == .SMOOTH_FREE {
            let chord = max(1.0, hypot(last.x - first.x, last.y - first.y))
            let ctrl = rdpSimplifyOpen(points: rawPoints, eps: max(4.0, chord * 0.025))
            guard ctrl.count >= 3 else { return rawPoints }
            var out: [StrokePoint] = []
            let segSteps = 12
            for i in 0..<(ctrl.count - 1) {
                let p0x = Double(ctrl[max(0, i - 1)].x), p0y = Double(ctrl[max(0, i - 1)].y)
                let p1x = Double(ctrl[i].x), p1y = Double(ctrl[i].y)
                let p2x = Double(ctrl[i + 1].x), p2y = Double(ctrl[i + 1].y)
                let p3x = Double(ctrl[min(ctrl.count - 1, i + 2)].x), p3y = Double(ctrl[min(ctrl.count - 1, i + 2)].y)
                for s in 0..<segSteps {
                    let t = Double(s) / Double(segSteps)
                    let t2 = t * t, t3 = t2 * t
                    let x = 0.5 * ((2 * p1x) + (-p0x + p2x) * t + (2 * p0x - 5 * p1x + 4 * p2x - p3x) * t2 + (-p0x + 3 * p1x - 3 * p2x + p3x) * t3)
                    let y = 0.5 * ((2 * p1y) + (-p0y + p2y) * t + (2 * p0y - 5 * p1y + 4 * p2y - p3y) * t2 + (-p0y + 3 * p1y - 3 * p2y + p3y) * t3)
                    out.append(StrokePoint(x: x, y: y, pressure: 0.65, width: baseWidth))
                }
            }
            if let lp = ctrl.last {
                out.append(StrokePoint(x: Double(lp.x), y: Double(lp.y), pressure: 0.65, width: baseWidth))
            }
            return out
        }

        // Least-squares polynomial fitting for PARABOLA (deg 2), CUBIC (deg 3), QUARTIC (deg 4)
        if preset == .PARABOLA || preset == .CUBIC || preset == .QUARTIC {
            let deg = preset == .PARABOLA ? 2 : (preset == .CUBIC ? 3 : 4)
            let xs = rawPoints.map { 2.0 * (($0.x - minX) / w) - 1.0 }
            let ys = rawPoints.map { ($0.y - minY) / h }
            if let coeffs = fitPolyLeastSquares(xs: xs, ys: ys, degree: deg) {
                let steps = 72
                var result: [StrokePoint] = []
                result.reserveCapacity(steps + 1)
                for i in 0...steps {
                    let u = Double(i) / Double(steps)
                    let t = 2.0 * u - 1.0
                    let yn = max(-0.12, min(1.12, evalPolyCoeffs(coeffs, t: t)))
                    result.append(StrokePoint(x: minX + u * w, y: minY + yn * h, pressure: 0.65, width: baseWidth))
                }
                return leftToRight ? result : result.reversed()
            }
        }

        // Free-period, free-phase sinusoid least-squares fitting for SIN_COS (0.25 to 5 periods!)
        if preset == .SIN_COS {
            let us = rawPoints.map { ($0.x - minX) / w }
            let ys = rawPoints.map { ($0.y - minY) / h }
            if let fit = fitSinusoidFreePeriod(us: us, ys: ys) {
                let periods = fit.omega / (2.0 * Double.pi)
                let steps = max(72, Int(ceil(periods * 48.0)))
                var result: [StrokePoint] = []
                result.reserveCapacity(steps + 1)
                for i in 0...steps {
                    let u = Double(i) / Double(steps)
                    let yn = max(-0.12, min(1.12, fit.a * sin(fit.omega * u) + fit.b * cos(fit.omega * u) + fit.c))
                    result.append(StrokePoint(x: minX + u * w, y: minY + yn * h, pressure: 0.65, width: baseWidth))
                }
                return leftToRight ? result : result.reversed()
            }
        }

        // Detect bow direction relative to chord (leftY -> rightY) for 4-quadrant reciprocal 1/x
        var bowSum = 0.0
        var bowCount = 0
        for p in rawPoints {
            let ux = (p.x - minX) / w
            if ux > 0.15 && ux < 0.85 {
                let chordY = leftY + (rightY - leftY) * ux
                bowSum += (p.y - chordY)
                bowCount += 1
            }
        }
        let bowDown = bowCount > 0 ? (bowSum / Double(bowCount) > 0) : (mid.y > avgEndY)

        let steps = 72
        let sinUpFirst = (leftToRight ? q1.y : q3.y) < leftY
        let gaussPeakUp = mid.y < avgEndY

        var result: [StrokePoint] = []
        result.reserveCapacity(steps + 1)
        for i in 0...steps {
            let u = Double(i) / Double(steps) // 0..1 left to right
            let yNorm: Double
            switch preset {
            case .PARABOLA:
                let s = 2.0 * u - 1.0
                yNorm = (mid.y > avgEndY) ? (1.0 - s * s) : (s * s)
            case .CUBIC:
                let s = 2.0 * u - 1.0
                let v = (s * s * s + 1.0) * 0.5
                yNorm = rising ? (1.0 - v) : v
            case .QUARTIC:
                let s = (2.0 * u - 1.0) * 1.52
                let raw = s * s * s * s - 2.0 * s * s
                let maxVal = pow(1.52, 4.0) - 2.0 * pow(1.52, 2.0)
                let norm = (raw + 1.0) / (maxVal + 1.0)
                yNorm = (avgEndY < ((q1.y + q3.y) * 0.5)) ? (1.0 - norm) : norm
            case .SIN_COS:
                let v = sin(2.0 * Double.pi * u)
                yNorm = sinUpFirst ? (0.5 - 0.5 * v) : (0.5 + 0.5 * v)
            case .TAN:
                let maxA = 0.43 * Double.pi
                let a = (u - 0.5) * 2.0 * maxA
                let v = tan(a) / tan(maxA)
                yNorm = rising ? (0.5 - 0.5 * v) : (0.5 + 0.5 * v)
            case .EXPONENTIAL:
                let k = 3.2
                let denom = exp(k) - 1.0
                let v = rising ? (exp(k * u) - 1.0) / denom : (exp(k * (1.0 - u)) - 1.0) / denom
                yNorm = 1.0 - v
            case .LOGARITHMIC:
                let v = log(1.0 + 24.0 * u) / log(25.0)
                yNorm = rising ? (1.0 - v) : v
            case .RECIPROCAL:
                // Supports all 4 quadrants: x > 0 (Q1, Q4) AND x < 0 (Q2, Q3)!
                let eps = 0.14
                let fMax = 1.0 / eps
                let fMin = 1.0 / (eps + 1.0)
                func hyp(_ t: Double) -> Double { (1.0 / (eps + t) - fMin) / (fMax - fMin) }
                if rising {
                    // Q2 (x<0, y=-1/x, bowDown) vs Q4 (x>0, y=-1/x, !bowDown)
                    yNorm = bowDown ? (1.0 - hyp(1.0 - u)) : hyp(u)
                } else {
                    // Q1 (x>0, y=+1/x, bowDown) vs Q3 (x<0, y=+1/x, !bowDown)
                    yNorm = bowDown ? (1.0 - hyp(u)) : hyp(1.0 - u)
                }
            case .SQRT:
                let v = sqrt(u)
                yNorm = rising ? (1.0 - v) : v
            case .GAUSSIAN:
                let s = (u - 0.5) * 5.2
                let g = exp(-0.5 * s * s)
                yNorm = gaussPeakUp ? (1.0 - g) : g
            case .SMOOTH_FREE:
                yNorm = 0.5
            }
            let x = minX + u * w
            let y = minY + max(0.0, min(1.0, yNorm)) * h
            result.append(StrokePoint(x: x, y: y, pressure: 0.65, width: baseWidth))
        }
        return leftToRight ? result : result.reversed()
    }
}

// MARK: - Eraser & Scratch-to-Erase Engine

enum EraserEngine {
    static func erase(strokes: [Stroke], at pt: CGPoint, radius: Double, mode: EraserMode) -> [Stroke] {
        let effectiveR: Double = {
            switch mode {
            case .STROKE: return radius
            case .STANDARD: return radius * 1.18
            case .PRECISION: return radius
            }
        }()
        var result: [Stroke] = []
        for st in strokes {
            let b = st.bounds
            if Double(pt.x) < b.left - effectiveR || Double(pt.x) > b.right + effectiveR ||
                Double(pt.y) < b.top - effectiveR || Double(pt.y) > b.bottom + effectiveR {
                result.append(st)
                continue
            }
            if mode == .STROKE {
                let hit = st.points.contains { hypot($0.x - Double(pt.x), $0.y - Double(pt.y)) <= effectiveR + $0.width * 0.5 }
                if !hit { result.append(st) }
            } else {
                // Split stroke into surviving segments outside eraser circle
                var current: [StrokePoint] = []
                for p in st.points {
                    let inside = hypot(p.x - Double(pt.x), p.y - Double(pt.y)) <= effectiveR
                    if inside {
                        if current.count >= 2 {
                            var copy = st
                            copy.id = UUID().uuidString
                            copy.points = current
                            result.append(copy)
                        }
                        current = []
                    } else {
                        current.append(p)
                    }
                }
                if current.count >= 2 {
                    var copy = st
                    if current.count != st.points.count { copy.id = UUID().uuidString }
                    copy.points = current
                    result.append(copy)
                }
            }
        }
        return result
    }

    /// Detects a deliberate rapid back-and-forth scribble gesture ("スクラッチ消し")
    /// Evaluates in screen-visual coordinates (points * visualScale) so recognition feels consistent
    /// whether zoomed out (e.g. 50%) or zoomed in (e.g. 400%-600%).
    static func isScratchGesture(points: [StrokePoint], visualScale: Double = 1.0) -> Bool {
        guard points.count >= 14 else { return false }
        let s = max(0.25, visualScale)
        var verts: [(x: Double, y: Double)] = [(points[0].x * s, points[0].y * s)]
        for i in 1..<points.count {
            let prev = verts[verts.count - 1]
            let cx = points[i].x * s
            let cy = points[i].y * s
            if hypot(cx - prev.x, cy - prev.y) >= 4.5 {
                verts.append((cx, cy))
            }
        }
        guard verts.count >= 6 else { return false }

        var minX = verts[0].x, maxX = verts[0].x, minY = verts[0].y, maxY = verts[0].y
        var totalLen = 0.0
        for i in 1..<verts.count {
            let p = verts[i]
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minY = min(minY, p.y); maxY = max(maxY, p.y)
            totalLen += hypot(p.x - verts[i - 1].x, p.y - verts[i - 1].y)
        }
        let diag = hypot(maxX - minX, maxY - minY)
        guard diag >= 14.0, diag <= 240.0, totalLen >= 48.0 else { return false }
        let density = totalLen / diag
        guard density >= 2.4 else { return false }

        var reversals = 0
        var prevUx = 0.0, prevUy = 0.0
        var hasPrev = false
        for i in 1..<verts.count {
            let dx = verts[i].x - verts[i - 1].x
            let dy = verts[i].y - verts[i - 1].y
            let segLen = hypot(dx, dy)
            if segLen < 3.5 { continue }
            let ux = dx / segLen
            let uy = dy / segLen
            if hasPrev {
                let dot = prevUx * ux + prevUy * uy
                if dot < -0.55 {
                    reversals += 1
                    prevUx = ux
                    prevUy = uy
                }
            } else {
                prevUx = ux
                prevUy = uy
                hasPrev = true
            }
        }
        return reversals >= 4 || (reversals >= 3 && density >= 3.0)
    }
}

// MARK: - Lasso Selection Engine

struct LassoSelection: Equatable {
    var strokeIds: Set<String> = []
    var imageIds: Set<String> = []
    var textBoxIds: Set<String> = []
    var bounds: RectBounds? = nil
    var regionBounds: RectBounds? = nil

    var hasElements: Bool { !strokeIds.isEmpty || !imageIds.isEmpty || !textBoxIds.isEmpty }
    var isEmpty: Bool { !hasElements && regionBounds == nil }
    var screenshotBounds: RectBounds? {
        if let rb = regionBounds, let b = bounds {
            return RectBounds(left: min(rb.left, b.left), top: min(rb.top, b.top), right: max(rb.right, b.right), bottom: max(rb.bottom, b.bottom))
        }
        return regionBounds ?? bounds
    }
}

enum LassoEngine {
    static func select(
        page: PageData,
        polygon: [CGPoint],
        isRect: Bool,
        requireFullEnclosure: Bool = false
    ) -> LassoSelection {
        guard polygon.count >= 2 else { return LassoSelection() }
        let xs = polygon.map { Double($0.x) }
        let ys = polygon.map { Double($0.y) }
        let rect = RectBounds(
            left: max(0, min(page.widthPt, xs.min() ?? 0)),
            top: max(0, min(page.heightPt, ys.min() ?? 0)),
            right: max(0, min(page.widthPt, xs.max() ?? 0)),
            bottom: max(0, min(page.heightPt, ys.max() ?? 0))
        )
        let hasValidRegion = rect.width >= 8 && rect.height >= 8

        func contains(_ pt: CGPoint) -> Bool {
            if isRect {
                return Double(pt.x) >= rect.left && Double(pt.x) <= rect.right && Double(pt.y) >= rect.top && Double(pt.y) <= rect.bottom
            }
            var inside = false
            var j = polygon.count - 1
            for i in 0..<polygon.count {
                let pi = polygon[i], pj = polygon[j]
                if ((pi.y > pt.y) != (pj.y > pt.y)) &&
                    (pt.x < (pj.x - pi.x) * (pt.y - pi.y) / max(1e-6, pj.y - pi.y) + pi.x) {
                    inside.toggle()
                }
                j = i
            }
            return inside
        }

        var sel = LassoSelection()
        var groupIds: Set<String> = []

        for st in page.strokes where !st.points.isEmpty {
            let hit: Bool
            if requireFullEnclosure {
                hit = st.points.allSatisfy { contains(CGPoint(x: $0.x, y: $0.y)) }
            } else {
                hit = st.points.contains { contains(CGPoint(x: $0.x, y: $0.y)) } || contains(st.bounds.center)
            }
            if hit {
                sel.strokeIds.insert(st.id)
                if let g = st.groupId { groupIds.insert(g) }
            }
        }
        for im in page.images {
            let b = im.bounds
            let corners = [
                CGPoint(x: b.left, y: b.top), CGPoint(x: b.right, y: b.top),
                CGPoint(x: b.left, y: b.bottom), CGPoint(x: b.right, y: b.bottom)
            ]
            let hit: Bool
            if requireFullEnclosure {
                hit = corners.allSatisfy { contains($0) }
            } else if isRect {
                hit = b.left <= rect.right && b.right >= rect.left && b.top <= rect.bottom && b.bottom >= rect.top
            } else {
                hit = contains(b.center) || corners.contains { contains($0) }
            }
            if hit {
                sel.imageIds.insert(im.id)
                if let g = im.groupId { groupIds.insert(g) }
            }
        }
        for tb in page.textBoxes {
            let b = tb.bounds
            let corners = [
                CGPoint(x: b.left, y: b.top), CGPoint(x: b.right, y: b.top),
                CGPoint(x: b.left, y: b.bottom), CGPoint(x: b.right, y: b.bottom)
            ]
            let hit: Bool
            if requireFullEnclosure {
                hit = corners.allSatisfy { contains($0) }
            } else if isRect {
                hit = b.left <= rect.right && b.right >= rect.left && b.top <= rect.bottom && b.bottom >= rect.top
            } else {
                hit = contains(b.center) || corners.contains { contains($0) }
            }
            if hit {
                sel.textBoxIds.insert(tb.id)
                if let g = tb.groupId { groupIds.insert(g) }
            }
        }

        // Expand grouped items
        if !groupIds.isEmpty {
            for st in page.strokes where st.groupId != nil && groupIds.contains(st.groupId!) { sel.strokeIds.insert(st.id) }
            for im in page.images where im.groupId != nil && groupIds.contains(im.groupId!) { sel.imageIds.insert(im.id) }
            for tb in page.textBoxes where tb.groupId != nil && groupIds.contains(tb.groupId!) { sel.textBoxIds.insert(tb.id) }
        }

        sel.regionBounds = hasValidRegion ? rect : nil
        sel.bounds = computeBounds(page: page, selection: sel) ?? (hasValidRegion ? rect : nil)
        return sel
    }

    static func computeBounds(page: PageData, selection: LassoSelection) -> RectBounds? {
        var rects: [RectBounds] = []
        for st in page.strokes where selection.strokeIds.contains(st.id) { rects.append(st.bounds) }
        for im in page.images where selection.imageIds.contains(im.id) { rects.append(im.bounds) }
        for tb in page.textBoxes where selection.textBoxIds.contains(tb.id) { rects.append(tb.bounds) }
        guard let first = rects.first else { return nil }
        return rects.dropFirst().reduce(first) { acc, r in
            RectBounds(left: min(acc.left, r.left), top: min(acc.top, r.top), right: max(acc.right, r.right), bottom: max(acc.bottom, r.bottom))
        }
    }

    /// Snaps the start/end vertices of a straight line to nearby endpoints of existing strokes.
    static func snapStraightLineEndpoints(
        start: CGPoint,
        end: CGPoint,
        existingStrokes: [Stroke],
        thresholdPt: CGFloat = 14
    ) -> (CGPoint, CGPoint) {
        var candidates: [CGPoint] = []
        for st in existingStrokes {
            if let f = st.points.first { candidates.append(CGPoint(x: f.x, y: f.y)) }
            if let l = st.points.last { candidates.append(CGPoint(x: l.x, y: l.y)) }
        }
        func nearest(to pt: CGPoint) -> CGPoint {
            var best = pt
            var bestD = thresholdPt
            for c in candidates {
                let d = hypot(c.x - pt.x, c.y - pt.y)
                if d < bestD {
                    bestD = d
                    best = c
                }
            }
            return best
        }
        return (nearest(to: start), nearest(to: end))
    }
}
