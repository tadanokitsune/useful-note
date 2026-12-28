import SwiftUI
import UIKit
import PDFKit

/// Native UIKit canvas delivering 240Hz Apple Pencil coalesced input, hardware palm rejection,
/// Apple Pencil double-tap (UIPencilInteraction), silky 120Hz pinch-zoom/pan, hold-to-snap shapes
/// with draggable blue vertex handles, scratch-to-erase, lasso, mask tapes, and zoom target box.
struct NativeCanvasView: UIViewRepresentable {
    @ObservedObject var store: AppStore
    var pageOverride: PageData? = nil
    var readOnlyOverride: Bool = false

    func makeUIView(context: Context) -> UfulCanvasUIView {
        let v = UfulCanvasUIView()
        v.store = store
        v.pageOverride = pageOverride
        v.readOnlyOverride = readOnlyOverride
        v.backgroundColor = UIColor.systemGroupedBackground
        return v
    }

    func updateUIView(_ uiView: UfulCanvasUIView, context: Context) {
        uiView.store = store
        uiView.pageOverride = pageOverride
        uiView.readOnlyOverride = readOnlyOverride
        uiView.syncFromStore()
    }
}

final class UfulCanvasUIView: UIView, UIPencilInteractionDelegate, UIGestureRecognizerDelegate {
    weak var store: AppStore?
    var pageOverride: PageData?
    var readOnlyOverride: Bool = false

    // Viewport transform (pagePt -> view pt)
    private var viewScale: CGFloat = 1.0
    private var fitScale: CGFloat = 1.0
    private var panOffset: CGPoint = .zero
    private var hasInitializedViewport = false
    private var lastPageId: String = ""

    // Active drawing state
    private var activeTouch: UITouch?
    private var stabilizer: StrokeStabilizer?
    private var activeStroke: Stroke?
    private var isErasing = false
    private var eraserCursorPt: CGPoint?
    private var didEraseAnything = false

    // Hold-to-snap shape state
    private var holdTimer: Timer?
    private var lastRawPt: CGPoint = .zero
    private var snappedShape: RecognizedShape?
    private var snappedStrokeId: String?
    private var draggingVertexIdx: Int = -1

    // Lasso state
    private var lassoPath: [CGPoint] = []
    private var isMovingSelection = false
    private var isScalingSelection = false
    private var selDragLastPt: CGPoint = .zero
    private var selScaleAnchor: CGPoint = .zero

    // Zoom target box drag state
    private var isDraggingZoomTarget = false
    private var zoomDragLastPt: CGPoint = .zero

    // Laser pointer trail
    private var laserPoints: [CGPoint] = []

    // Apple Pencil palm rejection tracking
    private var lastPencilUpTime: TimeInterval = 0

    override init(frame: CGRect) {
        super.init(frame: frame)
        isMultipleTouchEnabled = true
        contentMode = .redraw

        // 2-finger pinch-zoom
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(handlePinch(_:)))
        pinch.delegate = self
        addGestureRecognizer(pinch)

        // 2-finger pan (and 1-finger pan in HAND / SCROLL_ONLY / ReadOnly modes handled via touches)
        let pan = UIPanGestureRecognizer(target: self, action: #selector(handleTwoFingerPan(_:)))
        pan.minimumNumberOfTouches = 2
        pan.maximumNumberOfTouches = 2
        pan.delegate = self
        addGestureRecognizer(pan)

        // Apple Pencil 2 / Pro double-tap interaction
        let pencilInteraction = UIPencilInteraction()
        pencilInteraction.delegate = self
        addInteraction(pencilInteraction)
    }

    required init?(coder: NSCoder) { fatalError() }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
        true
    }

    func pencilInteractionDidTap(_ interaction: UIPencilInteraction) {
        Task { @MainActor [weak self] in
            self?.store?.handleApplePencilDoubleTap()
        }
    }

    private var activePage: PageData? {
        pageOverride ?? store?.currentPage
    }

    func syncFromStore() {
        guard let page = activePage else { return }
        if lastPageId != page.id {
            lastPageId = page.id
            hasInitializedViewport = false
            snappedShape = nil
            snappedStrokeId = nil
        }
        if !hasInitializedViewport && bounds.width > 20 && bounds.height > 20 {
            fitPageToView(page)
            hasInitializedViewport = true
        }
        setNeedsDisplay()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        if !hasInitializedViewport, let page = activePage, bounds.width > 20 && bounds.height > 20 {
            fitPageToView(page)
            hasInitializedViewport = true
        }
        setNeedsDisplay()
    }

    private func fitPageToView(_ page: PageData) {
        let pad: CGFloat = 20
        let sx = (bounds.width - pad * 2) / max(1, CGFloat(page.widthPt))
        let sy = (bounds.height - pad * 2) / max(1, CGFloat(page.heightPt))
        fitScale = min(sx, sy)
        viewScale = fitScale
        let pw = CGFloat(page.widthPt) * viewScale
        let ph = CGFloat(page.heightPt) * viewScale
        panOffset = CGPoint(x: (bounds.width - pw) * 0.5, y: max(pad, (bounds.height - ph) * 0.5))
    }

    private func viewToPage(_ pt: CGPoint) -> CGPoint {
        CGPoint(x: (pt.x - panOffset.x) / viewScale, y: (pt.y - panOffset.y) / viewScale)
    }

    // MARK: - Pinch & Pan Gestures

    @objc private func handlePinch(_ g: UIPinchGestureRecognizer) {
        guard let store = store, !store.preferences.zoomLockEnabled else { return }
        if g.state == .began {
            cancelActiveStroke()
        }
        if g.state == .changed {
            let loc = g.location(in: self)
            let newScale = max(fitScale * 0.45, min(fitScale * 10.0, viewScale * g.scale))
            let ratio = newScale / viewScale
            panOffset.x = loc.x - (loc.x - panOffset.x) * ratio
            panOffset.y = loc.y - (loc.y - panOffset.y) * ratio
            viewScale = newScale
            g.scale = 1.0
            setNeedsDisplay()
        }
    }

    @objc private func handleTwoFingerPan(_ g: UIPanGestureRecognizer) {
        guard let store = store else { return }
        if g.state == .began {
            cancelActiveStroke()
        }
        if g.state == .changed {
            let tr = g.translation(in: self)
            if !store.preferences.zoomLockEnabled {
                panOffset.x += tr.x
            }
            panOffset.y += tr.y
            g.setTranslation(.zero, in: self)
            setNeedsDisplay()
        }
    }

    private func cancelActiveStroke() {
        holdTimer?.invalidate()
        holdTimer = nil
        activeTouch = nil
        stabilizer = nil
        activeStroke = nil
        isErasing = false
        eraserCursorPt = nil
        lassoPath.removeAll()
        laserPoints.removeAll()
    }

    // MARK: - Native UITouch Handling (240Hz Apple Pencil + Palm Rejection)

    private var singlePanLastLoc: CGPoint?

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let page = activePage, let touch = touches.first else { return }

        // Multi-touch -> yield to pinch/pan gestures
        if (event?.allTouches?.count ?? 1) >= 2 {
            cancelActiveStroke()
            singlePanLastLoc = nil
            return
        }

        let isPencil = touch.type == .pencil
        let isEffectiveReadOnly = readOnlyOverride || store.isReadOnly

        // Hardware Apple Pencil Palm Rejection
        if !isPencil {
            if Date().timeIntervalSince1970 - lastPencilUpTime < 0.32 { return }
            if store.preferences.inputMode == .STYLUS_ONLY && !isEffectiveReadOnly {
                singlePanLastLoc = touch.location(in: self)
                return
            }
        }

        let viewLoc = touch.location(in: self)
        let pt = viewToPage(viewLoc)

        // Read-only mode: tap mask tapes or hyperlinks, else pan
        if isEffectiveReadOnly {
            if let tape = page.maskTapes.reversed().first(where: { $0.bounds.cgRect.insetBy(dx: -4, dy: -4).contains(pt) }) {
                store.mutateCurrentPage(pushUndo: false) { p in
                    if let i = p.maskTapes.firstIndex(where: { $0.id == tape.id }) { p.maskTapes[i].isRevealed.toggle() }
                }
                setNeedsDisplay()
                return
            }
            if let tb = page.textBoxes.reversed().first(where: { $0.linkUrl != nil && $0.bounds.cgRect.contains(pt) }),
               let urlStr = tb.linkUrl, let url = URL(string: urlStr) {
                UIApplication.shared.open(url)
                return
            }
            singlePanLastLoc = viewLoc
            return
        }

        // Dragging Zoom Writing Box target rect on canvas
        if store.isZoomBoxOpen && store.zoomTargetRect.cgRect.insetBy(dx: -8, dy: -8).contains(pt) {
            isDraggingZoomTarget = true
            zoomDragLastPt = pt
            activeTouch = touch
            return
        }

        // Check post-snap blue vertex handles first!
        if let shape = snappedShape, snappedStrokeId != nil {
            let hitR = max(14.0, 16.0 / viewScale)
            if let idx = shape.vertices.firstIndex(where: { hypot($0.x - pt.x, $0.y - pt.y) <= hitR }) {
                draggingVertexIdx = idx
                activeTouch = touch
                return
            } else {
                snappedShape = nil
                snappedStrokeId = nil
                setNeedsDisplay()
            }
        }

        // Finger role separation when using finger (not Apple Pencil)
        var toolForTouch = store.activeTool
        if !isPencil && store.preferences.inputMode == .AUTO {
            switch store.preferences.fingerRole {
            case .SCROLL_ONLY, .SCROLL_AND_LONG_PRESS_TEXT:
                // Allow tapping mask tapes or existing text boxes with finger, otherwise scroll!
                if let tape = page.maskTapes.reversed().first(where: { $0.bounds.cgRect.insetBy(dx: -4, dy: -4).contains(pt) }) {
                    store.mutateCurrentPage(pushUndo: false) { p in
                        if let i = p.maskTapes.firstIndex(where: { $0.id == tape.id }) { p.maskTapes[i].isRevealed.toggle() }
                    }
                    setNeedsDisplay()
                    return
                }
                if let tb = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.contains(pt) }) {
                    store.editingTextBox = tb
                    return
                }
                singlePanLastLoc = viewLoc
                return
            case .LASSO_SELECT:
                toolForTouch = .LASSO
            case .DRAW:
                break
            }
        }

        if toolForTouch == .HAND {
            singlePanLastLoc = viewLoc
            return
        }

        activeTouch = touch

        switch toolForTouch {
        case .PEN, .HIGHLIGHTER:
            let isHl = toolForTouch == .HIGHLIGHTER
            let penType = isHl ? PenType.HIGHLIGHTER : store.penSettings.penType
            let width = isHl ? store.highlighterSettings.widthPt : store.penSettings.widthPt
            let colorArgb = isHl ? store.highlighterSettings.colorArgb : store.penSettings.colorArgb
            let alpha = isHl ? store.highlighterSettings.alpha : store.penSettings.alpha
            let lineStyle = isHl ? StrokeLineStyle.SOLID : store.penSettings.lineStyle
            let stabCfg = store.preferences.stabilization(for: penType)
            let stab = StrokeStabilizer(config: stabCfg, penType: penType, baseWidth: width, isPrecisionPointer: isPencil)
            let pressure = isPencil && touch.maximumPossibleForce > 0 ? Double(touch.force / touch.maximumPossibleForce) : 0.5
            let ts = Int64(Date().timeIntervalSince1970 * 1000)
            let pts = stab.addPoint(x: Double(pt.x), y: Double(pt.y), pressure: pressure, timestampMs: ts)
            stabilizer = stab
            activeStroke = Stroke(penType: penType, colorArgb: colorArgb, baseWidth: width, alpha: alpha, points: pts, lineStyle: lineStyle)
            lastRawPt = pt
            scheduleHoldToSnap()
            setNeedsDisplay()

        case .ERASER:
            isErasing = true
            didEraseAnything = false
            eraserCursorPt = pt
            applyErase(at: pt)
            setNeedsDisplay()

        case .LASSO:
            // If tapping inside existing selection bounds -> drag or scale!
            if !store.selection.isEmpty, let b = store.selection.bounds {
                let r = b.cgRect.insetBy(dx: -8, dy: -8)
                let brCorner = CGPoint(x: r.maxX, y: r.maxY)
                if hypot(pt.x - brCorner.x, pt.y - brCorner.y) <= max(16, 18 / viewScale) {
                    isScalingSelection = true
                    selScaleAnchor = CGPoint(x: r.minX, y: r.minY)
                    selDragLastPt = pt
                    return
                }
                if r.contains(pt) {
                    isMovingSelection = true
                    selDragLastPt = pt
                    return
                }
            }
            store.selection = LassoSelection()
            lassoPath = [pt]
            setNeedsDisplay()

        case .TEXT:
            if let existing = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.contains(pt) }) {
                store.editingTextBox = existing
            } else {
                let newTb = TextBoxItem(text: "", x: Double(pt.x), y: Double(pt.y), colorArgb: store.penSettings.colorArgb)
                store.editingTextBox = newTb
            }
            activeTouch = nil

        case .TAPE:
            if let tape = page.maskTapes.reversed().first(where: { $0.bounds.cgRect.insetBy(dx: -4, dy: -4).contains(pt) }) {
                store.mutateCurrentPage(pushUndo: false) { p in
                    if let i = p.maskTapes.firstIndex(where: { $0.id == tape.id }) { p.maskTapes[i].isRevealed.toggle() }
                }
                activeTouch = nil
                setNeedsDisplay()
            } else {
                lassoPath = [pt]
            }

        case .LASER:
            laserPoints = [pt]
            setNeedsDisplay()

        case .HAND:
            break
        }
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let touch = touches.first else { return }

        if let lastLoc = singlePanLastLoc {
            let loc = touch.location(in: self)
            if !store.preferences.zoomLockEnabled {
                panOffset.x += loc.x - lastLoc.x
            }
            panOffset.y += loc.y - lastLoc.y
            singlePanLastLoc = loc
            setNeedsDisplay()
            return
        }

        guard touch == activeTouch else { return }
        let pt = viewToPage(touch.location(in: self))

        if isDraggingZoomTarget {
            let dx = Double(pt.x - zoomDragLastPt.x)
            let dy = Double(pt.y - zoomDragLastPt.y)
            zoomDragLastPt = pt
            if let page = activePage {
                var r = store.zoomTargetRect
                let w = r.width, h = r.height
                r.left = max(0, min(page.widthPt - w, r.left + dx))
                r.top = max(0, min(page.heightPt - h, r.top + dy))
                r.right = r.left + w
                r.bottom = r.top + h
                store.zoomTargetRect = r
            }
            setNeedsDisplay()
            return
        }

        // Dragging post-snap blue vertex handle
        if draggingVertexIdx >= 0, var shape = snappedShape, let strokeId = snappedStrokeId {
            shape.vertices[draggingVertexIdx] = pt
            let newPts = ShapeRecognizer.rebuildFromVertices(shape: shape, vertices: shape.vertices, baseWidth: store.penSettings.widthPt)
            shape.points = newPts
            snappedShape = shape
            store.mutateCurrentPage(pushUndo: false) { p in
                if let i = p.strokes.firstIndex(where: { $0.id == strokeId }) {
                    p.strokes[i].points = newPts
                }
            }
            setNeedsDisplay()
            return
        }

        // Coalesced 240Hz Apple Pencil drawing
        if let stab = stabilizer, var st = activeStroke {
            let coalesced = event?.coalescedTouches(for: touch) ?? [touch]
            let isPencil = touch.type == .pencil
            for ct in coalesced {
                let cpt = viewToPage(ct.location(in: self))
                let pressure = isPencil && ct.maximumPossibleForce > 0 ? Double(ct.force / ct.maximumPossibleForce) : 0.5
                let ts = Int64(Date().timeIntervalSince1970 * 1000)
                st.points = stab.addPoint(x: Double(cpt.x), y: Double(cpt.y), pressure: pressure, timestampMs: ts)
                if hypot(cpt.x - lastRawPt.x, cpt.y - lastRawPt.y) > 4 {
                    lastRawPt = cpt
                    scheduleHoldToSnap()
                }
            }
            activeStroke = st
            setNeedsDisplay()
            return
        }

        if isErasing {
            eraserCursorPt = pt
            applyErase(at: pt)
            setNeedsDisplay()
            return
        }

        if isMovingSelection {
            let dx = Double(pt.x - selDragLastPt.x)
            let dy = Double(pt.y - selDragLastPt.y)
            selDragLastPt = pt
            translateSelection(dx: dx, dy: dy)
            setNeedsDisplay()
            return
        }

        if isScalingSelection {
            let prevDist = max(12.0, Double(hypot(selDragLastPt.x - selScaleAnchor.x, selDragLastPt.y - selScaleAnchor.y)))
            let curDist = max(12.0, Double(hypot(pt.x - selScaleAnchor.x, pt.y - selScaleAnchor.y)))
            let scaleFactor = curDist / prevDist
            selDragLastPt = pt
            scaleSelection(factor: scaleFactor, anchor: selScaleAnchor)
            setNeedsDisplay()
            return
        }

        if !lassoPath.isEmpty {
            lassoPath.append(pt)
            setNeedsDisplay()
            return
        }

        if !laserPoints.isEmpty {
            laserPoints.append(pt)
            if laserPoints.count > 28 { laserPoints.removeFirst() }
            setNeedsDisplay()
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let touch = touches.first else { return }
        if touch.type == .pencil { lastPencilUpTime = Date().timeIntervalSince1970 }
        singlePanLastLoc = nil

        guard touch == activeTouch else { return }
        holdTimer?.invalidate()
        holdTimer = nil

        if isDraggingZoomTarget {
            isDraggingZoomTarget = false
            activeTouch = nil
            return
        }

        if draggingVertexIdx >= 0 {
            draggingVertexIdx = -1
            activeTouch = nil
            store.persistCurrentNotebook()
            return
        }

        if let stab = stabilizer, var st = activeStroke {
            let finalPts = stab.finish()
            st.points = finalPts.isEmpty ? st.points : finalPts
            stabilizer = nil
            activeStroke = nil
            activeTouch = nil

            // Scratch-to-erase detection!
            if st.penType != .HIGHLIGHTER && !st.isShape && !st.isStraightLine && EraserEngine.isScratchGesture(points: st.points) {
                let b = st.bounds
                store.mutateCurrentPage(pushUndo: true) { p in
                    p.strokes.removeAll { other in
                        let ob = other.bounds
                        return !(ob.right < b.left || ob.left > b.right || ob.bottom < b.top || ob.top > b.bottom)
                    }
                }
                store.showBanner("スクラッチ消しで消去しました")
                setNeedsDisplay()
                return
            }

            store.mutateCurrentPage(pushUndo: true) { p in
                p.strokes.append(st)
            }
            if st.isShape || st.isStraightLine {
                snappedStrokeId = st.id
            }
            setNeedsDisplay()
            return
        }

        if isErasing {
            isErasing = false
            eraserCursorPt = nil
            activeTouch = nil
            // Auto-return to previous pen after one-shot erase (matches Android UX!)
            if didEraseAnything {
                store.activeTool = store.prevToolBeforeEraser
            }
            setNeedsDisplay()
            return
        }

        if isMovingSelection || isScalingSelection {
            isMovingSelection = false
            isScalingSelection = false
            activeTouch = nil
            store.persistCurrentNotebook()
            return
        }

        if !lassoPath.isEmpty {
            let poly = lassoPath
            lassoPath.removeAll()
            activeTouch = nil
            if store.activeTool == .TAPE, let first = poly.first, let last = poly.last {
                let l = Double(min(first.x, last.x))
                let r = Double(max(first.x, last.x))
                let midY = Double((first.y + last.y) * 0.5)
                let h = max(18.0, Double(abs(last.y - first.y)))
                if r - l > 12 {
                    let tape = MaskTapeItem(x: l, y: midY - h * 0.5, width: r - l, height: h)
                    store.mutateCurrentPage(pushUndo: true) { $0.maskTapes.append(tape) }
                }
            } else if let page = activePage {
                store.selection = LassoEngine.select(page: page, polygon: poly, isRect: store.lassoMode == .RECTANGLE)
            }
            setNeedsDisplay()
            return
        }

        if !laserPoints.isEmpty {
            laserPoints.removeAll()
            activeTouch = nil
            setNeedsDisplay()
        }
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        cancelActiveStroke()
        singlePanLastLoc = nil
        isDraggingZoomTarget = false
        draggingVertexIdx = -1
        isMovingSelection = false
        isScalingSelection = false
        setNeedsDisplay()
    }

    // MARK: - Helpers

    private func scheduleHoldToSnap() {
        holdTimer?.invalidate()
        guard let store = store, store.preferences.holdToSnapEnabled else { return }
        let delay = TimeInterval(store.preferences.holdToSnapDelayMs) / 1000.0
        holdTimer = Timer.scheduledTimer(withTimeInterval: delay, repeats: false) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.trySnapActiveStroke()
            }
        }
    }

    @MainActor
    private func trySnapActiveStroke() {
        guard let store = store, var st = activeStroke, let page = activePage else { return }
        guard let rec = ShapeRecognizer.recognize(points: st.points, existingStrokes: page.strokes) else { return }
        st.points = rec.points
        st.isShape = rec.kind != .line
        st.isStraightLine = rec.kind == .line
        if rec.isClosed && store.preferences.autoFillClosedShapes {
            st.fillColorArgb = st.colorArgb
        }
        activeStroke = st
        snappedShape = rec
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        store.showBanner("\(rec.labelJa)に補正しました")
        setNeedsDisplay()
    }

    private func applyErase(at pt: CGPoint) {
        guard let store = store, let page = activePage else { return }
        let r = store.eraserRadiusPt / Double(max(0.5, viewScale))
        // Check mask tape deletion by eraser
        if let tapeIdx = page.maskTapes.firstIndex(where: { $0.bounds.cgRect.insetBy(dx: -r, dy: -r).contains(pt) }) {
            store.mutateCurrentPage(pushUndo: !didEraseAnything) { $0.maskTapes.remove(at: tapeIdx) }
            didEraseAnything = true
            return
        }
        let updated = EraserEngine.erase(strokes: page.strokes, at: pt, radius: r, mode: store.eraserMode)
        if updated != page.strokes {
            store.mutateCurrentPage(pushUndo: !didEraseAnything) { $0.strokes = updated }
            didEraseAnything = true
        }
    }

    private func translateSelection(dx: Double, dy: Double) {
        guard let store = store else { return }
        let sel = store.selection
        store.mutateCurrentPage(pushUndo: false) { p in
            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) {
                for j in p.strokes[i].points.indices {
                    p.strokes[i].points[j].x += dx
                    p.strokes[i].points[j].y += dy
                }
            }
            for i in p.images.indices where sel.imageIds.contains(p.images[i].id) {
                p.images[i].x += dx; p.images[i].y += dy
            }
            for i in p.textBoxes.indices where sel.textBoxIds.contains(p.textBoxes[i].id) {
                p.textBoxes[i].x += dx; p.textBoxes[i].y += dy
            }
        }
        if let page = activePage {
            store.selection.bounds = LassoEngine.computeBounds(page: page, selection: store.selection)
        }
    }

    private func scaleSelection(factor: Double, anchor: CGPoint) {
        guard let store = store else { return }
        let sel = store.selection
        let ax = Double(anchor.x), ay = Double(anchor.y)
        store.mutateCurrentPage(pushUndo: false) { p in
            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) {
                for j in p.strokes[i].points.indices {
                    p.strokes[i].points[j].x = ax + (p.strokes[i].points[j].x - ax) * factor
                    p.strokes[i].points[j].y = ay + (p.strokes[i].points[j].y - ay) * factor
                }
            }
            for i in p.images.indices where sel.imageIds.contains(p.images[i].id) {
                p.images[i].x = ax + (p.images[i].x - ax) * factor
                p.images[i].y = ay + (p.images[i].y - ay) * factor
                p.images[i].width *= factor
                p.images[i].height *= factor
            }
            for i in p.textBoxes.indices where sel.textBoxIds.contains(p.textBoxes[i].id) {
                p.textBoxes[i].x = ax + (p.textBoxes[i].x - ax) * factor
                p.textBoxes[i].y = ay + (p.textBoxes[i].y - ay) * factor
                p.textBoxes[i].width *= factor
                p.textBoxes[i].height *= factor
                p.textBoxes[i].fontSizePt = max(8, min(96, p.textBoxes[i].fontSizePt * factor))
            }
        }
        if let page = activePage {
            store.selection.bounds = LassoEngine.computeBounds(page: page, selection: store.selection)
        }
    }

    // MARK: - CoreGraphics Draw

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext(), let store = store, let nb = store.currentNotebook, let page = activePage else { return }

        ctx.saveGState()
        ctx.translateBy(x: panOffset.x, y: panOffset.y)
        ctx.scaleBy(x: viewScale, y: viewScale)

        // Subtle paper shadow
        let pageRect = CGRect(x: 0, y: 0, width: page.widthPt, height: page.heightPt)
        ctx.saveGState()
        ctx.setShadow(offset: CGSize(width: 0, height: 4), blur: 14, color: UIColor(white: 0, alpha: 0.16).cgColor)
        ctx.setFillColor(UIColor.white.cgColor)
        ctx.fill(pageRect)
        ctx.restoreGState()

        let pdfPage = store.repository.loadPdfPage(notebookId: nb.id, page: page)
        PageRenderer.drawPage(
            in: ctx,
            page: page,
            pdfPage: pdfPage,
            imageProvider: { store.repository.loadImage(notebookId: nb.id, fileName: $0) },
            includePaperBackground: true,
            includeMaskTapes: true,
            activeStroke: activeStroke,
            selection: readOnlyOverride ? nil : store.selection
        )

        // Post-snap blue editable vertex handles
        if let shape = snappedShape, snappedStrokeId != nil, page.strokes.contains(where: { $0.id == snappedStrokeId }) {
            let r = 6.5 / viewScale
            for v in shape.vertices {
                let hr = CGRect(x: v.x - r, y: v.y - r, width: r * 2, height: r * 2)
                ctx.setFillColor(UIColor.systemBlue.cgColor)
                ctx.fillEllipse(in: hr)
                ctx.setStrokeColor(UIColor.white.cgColor)
                ctx.setLineWidth(2.0 / viewScale)
                ctx.strokeEllipse(in: hr)
            }
        }

        // Zoom Writing Box target highlight rectangle
        if store.isZoomBoxOpen && !readOnlyOverride && !store.isReadOnly {
            let zr = store.zoomTargetRect.cgRect
            ctx.setFillColor(UIColor.systemBlue.withAlphaComponent(0.10).cgColor)
            ctx.fill(zr)
            ctx.setStrokeColor(UIColor.systemBlue.cgColor)
            ctx.setLineWidth(1.8 / viewScale)
            ctx.stroke(zr)
        }

        // Active Lasso / Mask Tape drag preview
        if lassoPath.count >= 2 {
            ctx.setStrokeColor(UIColor.systemBlue.cgColor)
            ctx.setLineWidth(1.6 / viewScale)
            ctx.setLineDash(phase: 0, lengths: [6 / viewScale, 4 / viewScale])
            if store.lassoMode == .RECTANGLE || store.activeTool == .TAPE, let a = lassoPath.first, let b = lassoPath.last {
                ctx.stroke(CGRect(x: min(a.x, b.x), y: min(a.y, b.y), width: abs(b.x - a.x), height: abs(b.y - a.y)))
            } else {
                ctx.move(to: lassoPath[0])
                for pt in lassoPath.dropFirst() { ctx.addLine(to: pt) }
                ctx.strokePath()
            }
            ctx.setLineDash(phase: 0, lengths: [])
        }

        // Eraser visual circle
        if let ep = eraserCursorPt {
            let r = CGFloat(store.eraserRadiusPt) / max(0.5, viewScale)
            ctx.setStrokeColor(UIColor.systemRed.withAlphaComponent(0.75).cgColor)
            ctx.setLineWidth(1.5 / viewScale)
            ctx.strokeEllipse(in: CGRect(x: ep.x - r, y: ep.y - r, width: r * 2, height: r * 2))
        }

        // Laser pointer glowing trail
        if laserPoints.count >= 2 {
            ctx.setStrokeColor(UIColor.systemRed.withAlphaComponent(0.85).cgColor)
            ctx.setLineWidth(4.0 / viewScale)
            ctx.setLineCap(.round)
            ctx.move(to: laserPoints[0])
            for pt in laserPoints.dropFirst() { ctx.addLine(to: pt) }
            ctx.strokePath()
        }

        ctx.restoreGState()
    }
}
