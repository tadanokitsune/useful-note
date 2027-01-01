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
    private var isScalingXOnly = false
    private var isScalingYOnly = false
    private var isRotatingSelection = false
    private var selDragLastPt: CGPoint = .zero
    private var selScaleAnchor: CGPoint = .zero
    private var selRotatePivot: CGPoint = .zero
    private var selPrevAngle: CGFloat = 0

    // Zoom target box drag & bottom-right diagonal resize state
    private var isDraggingZoomTarget = false
    private var isResizingZoomTarget = false
    private var zoomDragLastPt: CGPoint = .zero

    // Ruler drag & edge-snap state
    private var isDraggingRuler = false
    private var rulerDragLastPt: CGPoint = .zero
    private var rulerSnapEdgeSign: CGFloat = 0 // +1 or -1 when pen is locked to ruler edge
    private var lastFitResetTrigger: Int = 0

    // Laser pointer trail
    private var laserPoints: [CGPoint] = []

    // Direct TextBox selection & drag state
    private var isDraggingTextBox = false
    private var draggingTextBoxId: String? = nil
    private var textBoxWasAlreadySelected = false
    private var textBoxDidDrag = false
    private var textBoxDragStartPt: CGPoint = .zero
    private var textBoxDragLastPt: CGPoint = .zero

    // Alignment (smart snap) guide lines shown in red while moving images / text boxes / selections
    private struct AlignmentGuideLine {
        let isVertical: Bool
        let pos: CGFloat       // x (if vertical) or y (if horizontal) in page pts
        let start: CGFloat     // y1 (if vertical) or x1 (if horizontal)
        let end: CGFloat       // y2 (if vertical) or x2 (if horizontal)
    }
    private var activeAlignmentGuides: [AlignmentGuideLine] = []
    private var alignDragOriginRect: CGRect? = nil
    private var alignDragRawDelta: CGPoint = .zero

    // Finger tap vs scroll tracking (for dismissing lasso/text selection on tap outside)
    private var singlePanStartLoc: CGPoint? = nil
    private var singlePanMoved = false

    // Apple Pencil palm rejection tracking
    private var lastPencilUpTime: TimeInterval = 0

    private func computeAlignmentSnap(
        movingRect: CGRect,
        page: PageData,
        excludeImageIds: Set<String>,
        excludeTextBoxIds: Set<String>
    ) -> (dx: CGFloat, dy: CGFloat, guides: [AlignmentGuideLine]) {
        let threshold = max(2.5, min(10.0, 6.5 / max(0.3, viewScale)))
        var xTargets: [(pos: CGFloat, y1: CGFloat, y2: CGFloat)] = [
            (CGFloat(page.widthPt) * 0.5, 0, CGFloat(page.heightPt))
        ]
        var yTargets: [(pos: CGFloat, x1: CGFloat, x2: CGFloat)] = [
            (CGFloat(page.heightPt) * 0.5, 0, CGFloat(page.widthPt))
        ]

        for img in page.images where !excludeImageIds.contains(img.id) {
            let r = img.bounds.cgRect
            xTargets.append((r.minX, r.minY, r.maxY))
            xTargets.append((r.midX, r.minY, r.maxY))
            xTargets.append((r.maxX, r.minY, r.maxY))
            yTargets.append((r.minY, r.minX, r.maxX))
            yTargets.append((r.midY, r.minX, r.maxX))
            yTargets.append((r.maxY, r.minX, r.maxX))
        }
        for tb in page.textBoxes where !excludeTextBoxIds.contains(tb.id) {
            let r = tb.bounds.cgRect
            xTargets.append((r.minX, r.minY, r.maxY))
            xTargets.append((r.midX, r.minY, r.maxY))
            xTargets.append((r.maxX, r.minY, r.maxY))
            yTargets.append((r.minY, r.minX, r.maxX))
            yTargets.append((r.midY, r.minX, r.maxX))
            yTargets.append((r.maxY, r.minX, r.maxX))
        }

        let mXs = [movingRect.minX, movingRect.midX, movingRect.maxX]
        let mYs = [movingRect.minY, movingRect.midY, movingRect.maxY]

        var bestDx: CGFloat = 0
        var bestDistX = threshold + 0.001
        var bestXLine: AlignmentGuideLine? = nil
        for mx in mXs {
            for t in xTargets {
                let d = abs(t.pos - mx)
                if d < bestDistX {
                    bestDistX = d
                    bestDx = t.pos - mx
                    let y1 = min(movingRect.minY, t.y1) - 12
                    let y2 = max(movingRect.maxY, t.y2) + 12
                    bestXLine = AlignmentGuideLine(isVertical: true, pos: t.pos, start: max(0, y1), end: min(CGFloat(page.heightPt), y2))
                }
            }
        }

        var bestDy: CGFloat = 0
        var bestDistY = threshold + 0.001
        var bestYLine: AlignmentGuideLine? = nil
        for my in mYs {
            for t in yTargets {
                let d = abs(t.pos - my)
                if d < bestDistY {
                    bestDistY = d
                    bestDy = t.pos - my
                    let x1 = min(movingRect.minX, t.x1) - 12
                    let x2 = max(movingRect.maxX, t.x2) + 12
                    bestYLine = AlignmentGuideLine(isVertical: false, pos: t.pos, start: max(0, x1), end: min(CGFloat(page.widthPt), x2))
                }
            }
        }

        var guides: [AlignmentGuideLine] = []
        if let lx = bestXLine { guides.append(lx) }
        if let ly = bestYLine { guides.append(ly) }
        return (bestDx, bestDy, guides)
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isMultipleTouchEnabled = true
        contentMode = .redraw

        // 2-finger pinch-zoom
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(handlePinch(_:)))
        pinch.delegate = self
        addGestureRecognizer(pinch)

        // 2-finger pan
        let pan = UIPanGestureRecognizer(target: self, action: #selector(handleTwoFingerPan(_:)))
        pan.minimumNumberOfTouches = 2
        pan.maximumNumberOfTouches = 2
        pan.delegate = self
        addGestureRecognizer(pan)

        // 2-finger rotation for Ruler
        let rot = UIRotationGestureRecognizer(target: self, action: #selector(handleRotation(_:)))
        rot.delegate = self
        addGestureRecognizer(rot)

        // 2-finger tap & 3-finger tap (customizable via Gesture Settings)
        let twoFingerTap = UITapGestureRecognizer(target: self, action: #selector(handleTwoFingerTapUndo(_:)))
        twoFingerTap.numberOfTouchesRequired = 2
        twoFingerTap.cancelsTouchesInView = false
        twoFingerTap.delegate = self
        addGestureRecognizer(twoFingerTap)

        let threeFingerTap = UITapGestureRecognizer(target: self, action: #selector(handleThreeFingerTapRedo(_:)))
        threeFingerTap.numberOfTouchesRequired = 3
        threeFingerTap.cancelsTouchesInView = false
        threeFingerTap.delegate = self
        addGestureRecognizer(threeFingerTap)

        // 3-finger left / right swipe (matches native iOS Undo/Redo gesture & customizable)
        let threeSwipeLeft = UISwipeGestureRecognizer(target: self, action: #selector(handleThreeFingerSwipeLeft(_:)))
        threeSwipeLeft.numberOfTouchesRequired = 3
        threeSwipeLeft.direction = .left
        threeSwipeLeft.cancelsTouchesInView = false
        threeSwipeLeft.delegate = self
        addGestureRecognizer(threeSwipeLeft)

        let threeSwipeRight = UISwipeGestureRecognizer(target: self, action: #selector(handleThreeFingerSwipeRight(_:)))
        threeSwipeRight.numberOfTouchesRequired = 3
        threeSwipeRight.direction = .right
        threeSwipeRight.cancelsTouchesInView = false
        threeSwipeRight.delegate = self
        addGestureRecognizer(threeSwipeRight)

        // Prevent pinch/pan/rot/swipe from false-triggering 2-finger or 3-finger tap
        twoFingerTap.require(toFail: pinch)
        twoFingerTap.require(toFail: pan)
        twoFingerTap.require(toFail: rot)
        threeFingerTap.require(toFail: threeSwipeLeft)
        threeFingerTap.require(toFail: threeSwipeRight)
        threeFingerTap.require(toFail: pinch)
        threeFingerTap.require(toFail: pan)

        // Long-press on empty area -> Paste / Text Input / Image / Sticker menu
        let emptyLongPress = UILongPressGestureRecognizer(target: self, action: #selector(handleEmptyLongPress(_:)))
        emptyLongPress.minimumPressDuration = 0.52
        emptyLongPress.allowableMovement = 10
        emptyLongPress.delegate = self
        addGestureRecognizer(emptyLongPress)

        // Apple Pencil hover tracking (for Apple Pencil Pro Squeeze palette position)
        let hover = UIHoverGestureRecognizer(target: self, action: #selector(handlePencilHover(_:)))
        addGestureRecognizer(hover)

        // Apple Pencil 2 / Pro double-tap & squeeze interaction
        let pencilInteraction = UIPencilInteraction()
        pencilInteraction.delegate = self
        addInteraction(pencilInteraction)
    }

    private struct PageTileEntry {
        let image: UIImage
        let contentKey: String
        let renderScale: CGFloat
        var lastUsed: CFTimeInterval
    }

    private var lastHoverViewPoint: CGPoint?
    private var pageTileCache: [String: PageTileEntry] = [:]
    private var isPinchingViewport: Bool = false
    private var isTwoFingerPanning: Bool = false
    private var lastViewportGestureTime: CFTimeInterval = 0
    private var sharpRedrawTimer: Timer?
    private var lastZoomPublishTime: CFTimeInterval = 0
    private var isShapeToolStroke: Bool = false
    private var shapeDragStartPt: CGPoint? = nil

    @objc private func handleEmptyLongPress(_ g: UILongPressGestureRecognizer) {
        guard g.state == .began, !readOnlyOverride, let store = store, let page = activePage else { return }
        if activeStroke != nil || isErasing || isMovingSelection || isDraggingTextBox || !lassoPath.isEmpty { return }
        let vLoc = g.location(in: self)
        let pt = viewToPage(vLoc)
        let hitTb = page.textBoxes.contains { $0.bounds.cgRect.insetBy(dx: -8, dy: -8).contains(pt) }
        let hitImg = page.images.contains { $0.bounds.cgRect.insetBy(dx: -8, dy: -8).contains(pt) }
        if hitTb || hitImg { return }
        Task { @MainActor [weak self] in
            self?.store?.emptyLongPressMenu = EmptyLongPressContext(viewPos: vLoc, pagePt: pt)
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        }
    }

    @objc private func handleTwoFingerTapUndo(_ g: UITapGestureRecognizer) {
        guard g.state == .ended else { return }
        guard CACurrentMediaTime() - lastViewportGestureTime > 0.25 else { return }
        cancelActiveStroke()
        Task { @MainActor [weak self] in
            guard let store = self?.store else { return }
            store.performGestureAction(store.preferences.twoFingerTapAction)
        }
    }

    @objc private func handleThreeFingerTapRedo(_ g: UITapGestureRecognizer) {
        guard g.state == .ended else { return }
        guard CACurrentMediaTime() - lastViewportGestureTime > 0.25 else { return }
        cancelActiveStroke()
        Task { @MainActor [weak self] in
            guard let store = self?.store else { return }
            store.performGestureAction(store.preferences.threeFingerTapAction)
        }
    }

    @objc private func handleThreeFingerSwipeLeft(_ g: UISwipeGestureRecognizer) {
        guard g.state == .ended else { return }
        cancelActiveStroke()
        Task { @MainActor [weak self] in
            guard let store = self?.store else { return }
            store.performGestureAction(store.preferences.threeFingerSwipeLeftAction)
        }
    }

    @objc private func handleThreeFingerSwipeRight(_ g: UISwipeGestureRecognizer) {
        guard g.state == .ended else { return }
        cancelActiveStroke()
        Task { @MainActor [weak self] in
            guard let store = self?.store else { return }
            store.performGestureAction(store.preferences.threeFingerSwipeRightAction)
        }
    }

    @objc private func handlePencilHover(_ g: UIHoverGestureRecognizer) {
        if g.state == .began || g.state == .changed {
            lastHoverViewPoint = g.location(in: self)
        }
    }

    required init?(coder: NSCoder) { fatalError() }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
        // Never let tap or 3-finger swipe fire simultaneously with pinch/pan/rotation
        if gestureRecognizer is UITapGestureRecognizer || otherGestureRecognizer is UITapGestureRecognizer {
            return false
        }
        if gestureRecognizer is UISwipeGestureRecognizer || otherGestureRecognizer is UISwipeGestureRecognizer {
            return false
        }
        return true
    }

    func pencilInteractionDidTap(_ interaction: UIPencilInteraction) {
        Task { @MainActor [weak self] in
            self?.store?.handleApplePencilDoubleTap()
        }
    }

    @available(iOS 17.5, *)
    func pencilInteraction(_ interaction: UIPencilInteraction, didReceiveSqueeze squeeze: UIPencilInteraction.Squeeze) {
        guard squeeze.phase == .ended else { return }
        let loc = squeeze.hoverPose?.location ?? lastHoverViewPoint ?? CGPoint(x: bounds.midX, y: bounds.midY)
        Task { @MainActor [weak self] in
            self?.store?.toggleSqueezePalette(at: loc)
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
    }

    private var activePage: PageData? {
        pageOverride ?? store?.currentPage
    }

    private var suppressNextPageFitReset = false
    private let continuousPageGapPt: CGFloat = 24.0

    private func continuousPageOffsets(pages: [PageData], activeIndex: Int, direction: PageScrollDirection) -> [(index: Int, page: PageData, dx: CGFloat, dy: CGFloat)] {
        guard activeIndex >= 0 && activeIndex < pages.count else { return [] }
        let active = pages[activeIndex]
        if direction == .SINGLE || readOnlyOverride || pageOverride != nil || pages.count <= 1 {
            return [(activeIndex, active, 0, 0)]
        }
        var result = Array(repeating: (index: 0, page: active, dx: CGFloat(0), dy: CGFloat(0)), count: pages.count)
        result[activeIndex] = (activeIndex, active, 0, 0)
        if direction == .VERTICAL {
            var curY: CGFloat = 0
            if activeIndex > 0 {
                for i in stride(from: activeIndex - 1, through: 0, by: -1) {
                    let p = pages[i]
                    curY -= continuousPageGapPt + CGFloat(p.heightPt)
                    let dx = (CGFloat(active.widthPt) - CGFloat(p.widthPt)) * 0.5
                    result[i] = (i, p, dx, curY)
                }
            }
            curY = CGFloat(active.heightPt)
            if activeIndex + 1 < pages.count {
                for i in (activeIndex + 1)..<pages.count {
                    let p = pages[i]
                    curY += continuousPageGapPt
                    let dx = (CGFloat(active.widthPt) - CGFloat(p.widthPt)) * 0.5
                    result[i] = (i, p, dx, curY)
                    curY += CGFloat(p.heightPt)
                }
            }
        } else {
            var curX: CGFloat = 0
            if activeIndex > 0 {
                for i in stride(from: activeIndex - 1, through: 0, by: -1) {
                    let p = pages[i]
                    curX -= continuousPageGapPt + CGFloat(p.widthPt)
                    let dy = (CGFloat(active.heightPt) - CGFloat(p.heightPt)) * 0.5
                    result[i] = (i, p, curX, dy)
                }
            }
            curX = CGFloat(active.widthPt)
            if activeIndex + 1 < pages.count {
                for i in (activeIndex + 1)..<pages.count {
                    let p = pages[i]
                    curX += continuousPageGapPt
                    let dy = (CGFloat(active.heightPt) - CGFloat(p.heightPt)) * 0.5
                    result[i] = (i, p, curX, dy)
                    curX += CGFloat(p.widthPt)
                }
            }
        }
        return result
    }

    private func switchToContinuousPage(targetIndex: Int, dx: CGFloat, dy: CGFloat) {
        guard let store = store, let nb = store.currentNotebook,
              targetIndex >= 0 && targetIndex < nb.pages.count,
              targetIndex != store.currentPageIndex else { return }
        suppressNextPageFitReset = true
        panOffset.x += dx * viewScale
        panOffset.y += dy * viewScale
        lastPageId = nb.pages[targetIndex].id
        snappedShape = nil
        snappedStrokeId = nil
        store.currentPageIndex = targetIndex
        store.selection = LassoSelection()
        store.selectedTextBoxId = nil
        store.selectedTextBoxViewRect = nil
        store.lassoSelectionViewRect = nil
    }

    private func checkContinuousScrollPageSwitch() {
        guard !readOnlyOverride, pageOverride == nil,
              let store = store, let nb = store.currentNotebook,
              store.preferences.pageScrollDirection != .SINGLE,
              nb.pages.count > 1 else { return }
        let dir = store.preferences.pageScrollDirection
        let layouts = continuousPageOffsets(pages: nb.pages, activeIndex: store.currentPageIndex, direction: dir)
        let centerPt = viewToPage(CGPoint(x: bounds.midX, y: bounds.midY))
        if let hit = layouts.first(where: { item in
            if dir == .VERTICAL {
                return centerPt.y >= item.dy - continuousPageGapPt * 0.5 && centerPt.y <= item.dy + CGFloat(item.page.heightPt) + continuousPageGapPt * 0.5
            } else {
                return centerPt.x >= item.dx - continuousPageGapPt * 0.5 && centerPt.x <= item.dx + CGFloat(item.page.widthPt) + continuousPageGapPt * 0.5
            }
        }), hit.index != store.currentPageIndex {
            switchToContinuousPage(targetIndex: hit.index, dx: hit.dx, dy: hit.dy)
        }
    }

    func syncFromStore() {
        guard let page = activePage, let store = store else { return }
        if lastPageId != page.id {
            lastPageId = page.id
            if suppressNextPageFitReset {
                suppressNextPageFitReset = false
            } else {
                hasInitializedViewport = false
            }
            snappedShape = nil
            snappedStrokeId = nil
        }
        if let sid = snappedStrokeId, !page.strokes.contains(where: { $0.id == sid }) {
            snappedShape = nil
            snappedStrokeId = nil
            draggingVertexIdx = -1
        }
        if lastFitResetTrigger != store.fitResetTrigger {
            lastFitResetTrigger = store.fitResetTrigger
            fitPageToView(page)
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

    private var momentumVelocity: CGPoint = .zero
    private var momentumDisplayLink: CADisplayLink?
    private var lastMomentumTime: CFTimeInterval = 0
    private var singlePanVelocity: CGPoint = .zero
    private var singlePanLastTime: CFTimeInterval = 0

    private func stopMomentumScroll() {
        momentumDisplayLink?.invalidate()
        momentumDisplayLink = nil
        momentumVelocity = .zero
    }

    private func startMomentumScroll(velocity: CGPoint) {
        let speed = hypot(velocity.x, velocity.y)
        guard speed > 85 else {
            stopMomentumScroll()
            return
        }
        let maxSpeed: CGFloat = 4200
        let scale = speed > maxSpeed ? maxSpeed / speed : 1.0
        momentumVelocity = CGPoint(x: velocity.x * scale, y: velocity.y * scale)
        lastMomentumTime = CACurrentMediaTime()
        if momentumDisplayLink == nil {
            let dl = CADisplayLink(target: self, selector: #selector(handleMomentumTick(_:)))
            if #available(iOS 15.0, *) {
                dl.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: 120, preferred: 120)
            }
            dl.add(to: .main, forMode: .common)
            momentumDisplayLink = dl
        }
    }

    /// Keeps a wide overscroll range so edge-writing stays comfortable,
    /// while ensuring the page (or continuous multi-page strip) can never completely leave the screen.
    private func clampPanOffset() {
        guard bounds.width > 20, bounds.height > 20, let page = activePage else { return }
        var minPageX: CGFloat = 0
        var minPageY: CGFloat = 0
        var maxPageX: CGFloat = CGFloat(page.widthPt)
        var maxPageY: CGFloat = CGFloat(page.heightPt)

        if !readOnlyOverride, pageOverride == nil,
           let store = store, let nb = store.currentNotebook,
           store.preferences.pageScrollDirection != .SINGLE,
           nb.pages.count > 1 {
            let layouts = continuousPageOffsets(
                pages: nb.pages,
                activeIndex: store.currentPageIndex,
                direction: store.preferences.pageScrollDirection
            )
            if !layouts.isEmpty {
                minPageX = layouts.map { $0.dx }.min() ?? 0
                minPageY = layouts.map { $0.dy }.min() ?? 0
                maxPageX = layouts.map { $0.dx + CGFloat($0.page.widthPt) }.max() ?? maxPageX
                maxPageY = layouts.map { $0.dy + CGFloat($0.page.heightPt) }.max() ?? maxPageY
            }
        }

        let contentW = (maxPageX - minPageX) * viewScale
        let contentH = (maxPageY - minPageY) * viewScale
        let minVisibleX = min(120.0, min(contentW, bounds.width) * 0.25)
        let minVisibleY = min(120.0, min(contentH, bounds.height) * 0.25)

        let minPanX = minVisibleX - maxPageX * viewScale
        let maxPanX = bounds.width - minVisibleX - minPageX * viewScale
        let minPanY = minVisibleY - maxPageY * viewScale
        let maxPanY = bounds.height - minVisibleY - minPageY * viewScale

        let clampedX = min(maxPanX, max(minPanX, panOffset.x))
        let clampedY = min(maxPanY, max(minPanY, panOffset.y))
        if clampedX != panOffset.x {
            panOffset.x = clampedX
            momentumVelocity.x = 0
        }
        if clampedY != panOffset.y {
            panOffset.y = clampedY
            momentumVelocity.y = 0
        }
    }

    @objc private func handleMomentumTick(_ dl: CADisplayLink) {
        guard let store = store else {
            stopMomentumScroll()
            return
        }
        let now = CACurrentMediaTime()
        let dt = CGFloat(min(0.05, max(0.001, now - lastMomentumTime)))
        lastMomentumTime = now

        if !store.preferences.zoomLockEnabled {
            panOffset.x += momentumVelocity.x * dt
        }
        panOffset.y += momentumVelocity.y * dt
        clampPanOffset()

        // Silky iOS-like exponential friction (0.935 per 60Hz frame)
        let decay = pow(0.935, dt * 60.0)
        momentumVelocity.x *= decay
        momentumVelocity.y *= decay

        checkContinuousScrollPageSwitch()
        setNeedsDisplay()

        if hypot(momentumVelocity.x, momentumVelocity.y) < 16 {
            stopMomentumScroll()
            syncViewportToStoreIfNeeded(force: true)
        }
    }

    private func scheduleSharpRedraw() {
        sharpRedrawTimer?.invalidate()
        sharpRedrawTimer = nil
        isPinchingViewport = false
        syncViewportToStoreIfNeeded(force: true)
        setNeedsDisplay()
    }

    private func syncViewportToStoreIfNeeded(force: Bool) {
        guard !readOnlyOverride, let store = store else { return }
        let now = CACurrentMediaTime()
        if !force && now - lastZoomPublishTime < 0.16 { return }
        lastZoomPublishTime = now
        let pct = Int(round((viewScale / max(0.01, fitScale)) * 100))
        let sc = viewScale
        let editTb = store.editingTextBox
        let vr: CGRect? = editTb.map { tb in
            let b = tb.bounds.cgRect
            return CGRect(
                x: b.origin.x * viewScale + panOffset.x,
                y: b.origin.y * viewScale + panOffset.y,
                width: b.width * viewScale,
                height: b.height * viewScale
            )
        }
        let lassoRect: CGRect? = (!store.selection.isEmpty ? store.selection.bounds?.cgRect : nil).map { sb in
            CGRect(
                x: sb.origin.x * viewScale + panOffset.x,
                y: sb.origin.y * viewScale + panOffset.y,
                width: sb.width * viewScale,
                height: sb.height * viewScale
            )
        }
        Task { @MainActor in
            if store.currentZoomPercent != pct { store.currentZoomPercent = pct }
            if abs(store.canvasViewScale - sc) > 0.005 { store.canvasViewScale = sc }
            if let vr = vr, store.selectedTextBoxViewRect != vr {
                store.selectedTextBoxViewRect = vr
            }
            if store.lassoSelectionViewRect != lassoRect {
                store.lassoSelectionViewRect = lassoRect
            }
        }
    }

    override func willMove(toWindow newWindow: UIWindow?) {
        super.willMove(toWindow: newWindow)
        if newWindow == nil {
            stopMomentumScroll()
            sharpRedrawTimer?.invalidate()
            sharpRedrawTimer = nil
            pageTileCache.removeAll()
        }
    }

    private func fitPageToView(_ page: PageData) {
        stopMomentumScroll()
        let pad: CGFloat = 20
        let sx = (bounds.width - pad * 2) / max(1, CGFloat(page.widthPt))
        let sy = (bounds.height - pad * 2) / max(1, CGFloat(page.heightPt))
        fitScale = min(sx, sy)
        viewScale = fitScale
        let pw = CGFloat(page.widthPt) * viewScale
        let ph = CGFloat(page.heightPt) * viewScale
        panOffset = CGPoint(x: (bounds.width - pw) * 0.5, y: max(pad, (bounds.height - ph) * 0.5))
        if !readOnlyOverride {
            store?.currentZoomPercent = 100
        }
    }

    private func viewToPage(_ pt: CGPoint) -> CGPoint {
        CGPoint(x: (pt.x - panOffset.x) / viewScale, y: (pt.y - panOffset.y) / viewScale)
    }

    // MARK: - Pinch, Pan & Ruler Rotation Gestures

    @objc private func handleRotation(_ g: UIRotationGestureRecognizer) {
        guard let store = store, store.isRulerVisible, !readOnlyOverride else { return }
        if g.state == .changed {
            store.rulerAngleDeg = (store.rulerAngleDeg + Double(g.rotation) * 180.0 / .pi).truncatingRemainder(dividingBy: 360.0)
            g.rotation = 0
            setNeedsDisplay()
        }
    }

    @objc private func handlePinch(_ g: UIPinchGestureRecognizer) {
        guard let store = store, !store.preferences.zoomLockEnabled,
              !(store.isPresentation && store.presentationMirrorMode == .fullPage) else { return }
        if g.state == .began {
            lastViewportGestureTime = CACurrentMediaTime()
            stopMomentumScroll()
            cancelActiveStroke()
            sharpRedrawTimer?.invalidate()
            isPinchingViewport = true
        }
        if g.state == .changed {
            lastViewportGestureTime = CACurrentMediaTime()
            let loc = g.location(in: self)
            let newScale = max(fitScale * 0.45, min(fitScale * 10.0, viewScale * g.scale))
            let ratio = newScale / viewScale
            panOffset.x = loc.x - (loc.x - panOffset.x) * ratio
            panOffset.y = loc.y - (loc.y - panOffset.y) * ratio
            viewScale = newScale
            clampPanOffset()
            g.scale = 1.0
            setNeedsDisplay()
        } else if g.state == .ended || g.state == .cancelled || g.state == .failed {
            lastViewportGestureTime = CACurrentMediaTime()
            clampPanOffset()
            scheduleSharpRedraw()
        }
    }

    @objc private func handleTwoFingerPan(_ g: UIPanGestureRecognizer) {
        guard let store = store else { return }
        if g.state == .began {
            lastViewportGestureTime = CACurrentMediaTime()
            stopMomentumScroll()
            cancelActiveStroke()
            isTwoFingerPanning = true
        }
        if g.state == .changed {
            lastViewportGestureTime = CACurrentMediaTime()
            let tr = g.translation(in: self)
            if !store.preferences.zoomLockEnabled {
                panOffset.x += tr.x
            }
            panOffset.y += tr.y
            clampPanOffset()
            g.setTranslation(.zero, in: self)
            checkContinuousScrollPageSwitch()
            setNeedsDisplay()
        } else if g.state == .ended || g.state == .cancelled || g.state == .failed {
            lastViewportGestureTime = CACurrentMediaTime()
            isTwoFingerPanning = false
            clampPanOffset()
            let vel = g.velocity(in: self)
            if hypot(vel.x, vel.y) > 85 {
                startMomentumScroll(velocity: vel)
            } else {
                syncViewportToStoreIfNeeded(force: true)
            }
        }
    }

    private func cancelActiveStroke() {
        holdTimer?.invalidate()
        holdTimer = nil
        activeTouch = nil
        stabilizer = nil
        activeStroke = nil
        isShapeToolStroke = false
        shapeDragStartPt = nil
        isErasing = false
        eraserCursorPt = nil
        didEraseAnything = false
        lassoPath.removeAll()
        laserPoints.removeAll()
        singlePanLastLoc = nil
        singlePanStartLoc = nil
        singlePanMoved = false
        singlePanVelocity = .zero
        isDraggingTextBox = false
        draggingTextBoxId = nil
        textBoxDidDrag = false
        isDraggingRuler = false
        rulerSnapEdgeSign = 0
        isDraggingZoomTarget = false
        isResizingZoomTarget = false
        draggingVertexIdx = -1
        isMovingSelection = false
        isScalingSelection = false
        isScalingXOnly = false
        isScalingYOnly = false
        isRotatingSelection = false
        setNeedsDisplay()
    }

    // MARK: - Native UITouch Handling (240Hz Apple Pencil + Palm Rejection)

    private var singlePanLastLoc: CGPoint?

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        stopMomentumScroll()
        singlePanVelocity = .zero
        singlePanLastTime = CACurrentMediaTime()
        guard let store = store, var page = activePage else { return }
        let touch = touches.first(where: { $0.type == .pencil }) ?? touches.first
        guard let touch = touch else { return }
        if store.isSqueezePaletteVisible {
            store.isSqueezePaletteVisible = false
        }

        // Multi-touch (non-pencil fingers) -> yield to pinch/pan/2-finger-undo gestures
        let allTouches = event?.allTouches ?? touches
        let activeTouchesCount = allTouches.filter { $0.phase != .ended && $0.phase != .cancelled }.count
        if activeTouchesCount >= 2 && touch.type != .pencil {
            cancelActiveStroke()
            return
        }

        let isPencil = touch.type == .pencil
        let isEffectiveReadOnly = readOnlyOverride || store.isReadOnly

        // Hardware Apple Pencil Palm Rejection
        if !isPencil {
            if Date().timeIntervalSince1970 - lastPencilUpTime < 0.32 { return }
            if store.preferences.inputMode == .STYLUS_ONLY && !isEffectiveReadOnly {
                let fingerPt = viewToPage(touch.location(in: self))
                if store.isZoomBoxOpen {
                    let zr = store.zoomTargetRect.cgRect
                    let brHitR = max(14.0, min(28.0, 20.0 / max(0.3, viewScale)))
                    if hypot(fingerPt.x - zr.maxX, fingerPt.y - zr.maxY) <= brHitR {
                        isResizingZoomTarget = true
                        zoomDragLastPt = fingerPt
                        activeTouch = touch
                        return
                    }
                    if zr.insetBy(dx: -8, dy: -8).contains(fingerPt) {
                        isDraggingZoomTarget = true
                        zoomDragLastPt = fingerPt
                        activeTouch = touch
                        return
                    }
                }
                cancelActiveStroke()
                singlePanLastLoc = touch.location(in: self)
                singlePanStartLoc = singlePanLastLoc
                singlePanMoved = false
                return
            }
        } else {
            // New Apple Pencil touch ALWAYS clears any stale finger-pan or interrupted stroke state!
            if singlePanLastLoc != nil || activeTouch != nil || activeStroke != nil || isShapeToolStroke {
                cancelActiveStroke()
            }
        }

        let viewLoc = touch.location(in: self)
        var pt = viewToPage(viewLoc)
        if !readOnlyOverride && pageOverride == nil,
           let nb = store.currentNotebook,
           store.preferences.pageScrollDirection != .SINGLE,
           nb.pages.count > 1,
           !(pt.x >= 0 && pt.x <= CGFloat(page.widthPt) && pt.y >= 0 && pt.y <= CGFloat(page.heightPt)) {
            let layouts = continuousPageOffsets(pages: nb.pages, activeIndex: store.currentPageIndex, direction: store.preferences.pageScrollDirection)
            if let hit = layouts.first(where: { item in
                item.index != store.currentPageIndex &&
                pt.x >= item.dx && pt.x <= item.dx + CGFloat(item.page.widthPt) &&
                pt.y >= item.dy && pt.y <= item.dy + CGFloat(item.page.heightPt)
            }) {
                switchToContinuousPage(targetIndex: hit.index, dx: hit.dx, dy: hit.dy)
                page = hit.page
                pt = viewToPage(viewLoc)
            }
        }

        // Eyedropper one-shot color pick
        if store.isEyedropperActive && !readOnlyOverride {
            if let picked = sampleColor(at: viewLoc) {
                let argb = picked.argbInt32
                if store.activeTool == .HIGHLIGHTER { store.highlighterSettings.colorArgb = argb }
                else { store.penSettings.colorArgb = argb }
                store.isEyedropperActive = false
                store.showBanner("色をスポイトで取得しました")
            }
            return
        }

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

        // Ruler interaction: drag ruler body with finger (or non-drawing), or snap pen along ruler edge!
        rulerSnapEdgeSign = 0
        if store.isRulerVisible && !readOnlyOverride {
            let local = pageToRulerLocal(pt, center: store.rulerCenterPt, angleDeg: store.rulerAngleDeg)
            let halfLen: CGFloat = 180
            let halfThick: CGFloat = 22
            if abs(local.x) <= halfLen && abs(local.y) <= halfThick {
                // Touch inside ruler body -> move ruler!
                isDraggingRuler = true
                rulerDragLastPt = pt
                activeTouch = touch
                return
            } else if (store.activeTool == .PEN || store.activeTool == .HIGHLIGHTER) &&
                abs(local.x) <= halfLen + 20 && abs(abs(local.y) - halfThick) <= 18 {
                // Drawing right next to ruler edge -> lock straight along ruler!
                rulerSnapEdgeSign = local.y >= 0 ? 1 : -1
            }
        }

        // Resizing (bottom-right corner) or dragging Zoom Writing Box target rect on canvas
        if store.isZoomBoxOpen {
            let zr = store.zoomTargetRect.cgRect
            let brHitR = max(14.0, min(28.0, 20.0 / max(0.3, viewScale)))
            if hypot(pt.x - zr.maxX, pt.y - zr.maxY) <= brHitR {
                isResizingZoomTarget = true
                zoomDragLastPt = pt
                activeTouch = touch
                return
            }
            if zr.insetBy(dx: -8, dy: -8).contains(pt) {
                isDraggingZoomTarget = true
                zoomDragLastPt = pt
                activeTouch = touch
                return
            }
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

        // Direct tap/drag on currently selected TextBox (works from ANY tool!)
        if let selTbId = store.selectedTextBoxId,
           let selTb = page.textBoxes.first(where: { $0.id == selTbId }) {
            let expanded = selTb.bounds.cgRect.insetBy(dx: -8, dy: -8)
            if expanded.contains(pt) {
                isDraggingTextBox = true
                draggingTextBoxId = selTbId
                textBoxWasAlreadySelected = true
                textBoxDidDrag = false
                textBoxDragStartPt = pt
                textBoxDragLastPt = pt
                activeTouch = touch
                setNeedsDisplay()
                return
            } else {
                // Tapped outside selected TextBox -> deselect it!
                store.selectedTextBoxId = nil
                store.selectedTextBoxViewRect = nil
                setNeedsDisplay()
            }
        }

        // Finger role separation when using finger (not Apple Pencil)
        var toolForTouch = store.activeTool
        if !isPencil && store.preferences.inputMode == .AUTO {
            switch store.preferences.fingerRole {
            case .SCROLL_ONLY, .SCROLL_AND_LONG_PRESS_TEXT:
                // Allow tapping mask tapes or existing text boxes with finger, otherwise scroll (or tap to clear lasso)!
                if let tape = page.maskTapes.reversed().first(where: { $0.bounds.cgRect.insetBy(dx: -4, dy: -4).contains(pt) }) {
                    store.mutateCurrentPage(pushUndo: false) { p in
                        if let i = p.maskTapes.firstIndex(where: { $0.id == tape.id }) { p.maskTapes[i].isRevealed.toggle() }
                    }
                    setNeedsDisplay()
                    return
                }
                if let tb = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.contains(pt) }) {
                    store.selectedTextBoxId = tb.id
                    store.selection = LassoSelection()
                    isDraggingTextBox = true
                    draggingTextBoxId = tb.id
                    textBoxWasAlreadySelected = false
                    textBoxDidDrag = false
                    textBoxDragStartPt = pt
                    textBoxDragLastPt = pt
                    activeTouch = touch
                    updateSelectedTextBoxViewRect(for: tb)
                    setNeedsDisplay()
                    return
                }
                singlePanLastLoc = viewLoc
                singlePanStartLoc = viewLoc
                singlePanMoved = false
                return
            case .LASSO_SELECT:
                toolForTouch = .LASSO
            case .DRAW:
                break
            }
        }

        if toolForTouch == .HAND {
            if let tb = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.contains(pt) }) {
                store.selectedTextBoxId = tb.id
                store.selection = LassoSelection()
                isDraggingTextBox = true
                draggingTextBoxId = tb.id
                textBoxWasAlreadySelected = false
                textBoxDidDrag = false
                textBoxDragStartPt = pt
                textBoxDragLastPt = pt
                activeTouch = touch
                updateSelectedTextBoxViewRect(for: tb)
                setNeedsDisplay()
                return
            }
            singlePanLastLoc = viewLoc
            singlePanStartLoc = viewLoc
            singlePanMoved = false
            return
        }

        if singlePanLastLoc != nil || activeTouch != nil || activeStroke != nil || isShapeToolStroke {
            cancelActiveStroke()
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

        case .SHAPE:
            isShapeToolStroke = true
            shapeDragStartPt = pt
            let width = store.penSettings.widthPt
            let colorArgb = store.penSettings.colorArgb
            let lineStyle = store.penSettings.lineStyle
            if store.shapeToolMode == .LINE_CURVE_ARROW || store.shapeToolMode == .CURVE {
                let stab = StrokeStabilizer(config: .preset(.MEDIUM), penType: .BALLPOINT, baseWidth: width, isPrecisionPointer: isPencil)
                let ts = Int64(Date().timeIntervalSince1970 * 1000)
                let pts = stab.addPoint(x: Double(pt.x), y: Double(pt.y), pressure: 0.65, timestampMs: ts)
                stabilizer = stab
                activeStroke = Stroke(penType: .BALLPOINT, colorArgb: colorArgb, baseWidth: width, alpha: 1.0, points: pts, isShape: true, lineStyle: lineStyle)
            } else {
                stabilizer = nil
                let fill: Int32? = store.preferences.autoFillClosedShapes ? colorArgb : nil
                let pts = store.shapeToolMode == .RECTANGLE
                    ? ShapeRecognizer.buildRectPoints(from: pt, to: pt)
                    : ShapeRecognizer.buildEllipsePoints(from: pt, to: pt)
                activeStroke = Stroke(penType: .BALLPOINT, colorArgb: colorArgb, baseWidth: width, alpha: 1.0, points: pts, isShape: true, fillColorArgb: fill, lineStyle: lineStyle)
            }
            lastRawPt = pt
            setNeedsDisplay()

        case .ERASER:
            isErasing = true
            didEraseAnything = false
            eraserCursorPt = pt
            applyErase(at: pt)
            setNeedsDisplay()

        case .LASSO:
            // If tapping inside existing selection bounds -> drag, scale, independent X/Y resize, or rotate!
            if !store.selection.isEmpty, let b = store.selection.bounds {
                let r = b.cgRect.insetBy(dx: -8, dy: -8)
                let hitR = max(16.0, 18.0 / viewScale)
                // Top-center rotation handle
                let rotHandle = CGPoint(x: r.midX, y: r.minY - 22.0 / viewScale)
                if store.selection.hasElements && hypot(pt.x - rotHandle.x, pt.y - rotHandle.y) <= hitR {
                    isRotatingSelection = true
                    selRotatePivot = CGPoint(x: r.midX, y: r.midY)
                    selPrevAngle = atan2(pt.y - selRotatePivot.y, pt.x - selRotatePivot.x)
                    return
                }
                // Independent X / Y edge handles when only rectangle shapes are selected
                if canIndependentRectResize(page: page, sel: store.selection) {
                    let rightMid = CGPoint(x: r.maxX, y: r.midY)
                    let bottomMid = CGPoint(x: r.midX, y: r.maxY)
                    if hypot(pt.x - rightMid.x, pt.y - rightMid.y) <= hitR {
                        isScalingXOnly = true
                        selScaleAnchor = CGPoint(x: r.minX, y: r.midY)
                        selDragLastPt = pt
                        return
                    }
                    if hypot(pt.x - bottomMid.x, pt.y - bottomMid.y) <= hitR {
                        isScalingYOnly = true
                        selScaleAnchor = CGPoint(x: r.midX, y: r.minY)
                        selDragLastPt = pt
                        return
                    }
                }
                let brCorner = CGPoint(x: r.maxX, y: r.maxY)
                if store.selection.hasElements && hypot(pt.x - brCorner.x, pt.y - brCorner.y) <= hitR {
                    isScalingSelection = true
                    selScaleAnchor = CGPoint(x: r.minX, y: r.minY)
                    selDragLastPt = pt
                    return
                }
                if store.selection.hasElements && r.contains(pt) {
                    isMovingSelection = true
                    selDragLastPt = pt
                    alignDragOriginRect = b.cgRect
                    alignDragRawDelta = .zero
                    activeAlignmentGuides = []
                    return
                }
            }
            store.selection = LassoSelection()
            lassoPath = [pt]
            setNeedsDisplay()

        case .TEXT:
            if let existing = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.insetBy(dx: -8, dy: -8).contains(pt) }) {
                store.selectedTextBoxId = existing.id
                store.selection = LassoSelection()
                isDraggingTextBox = true
                draggingTextBoxId = existing.id
                textBoxWasAlreadySelected = true
                textBoxDidDrag = false
                textBoxDragStartPt = pt
                textBoxDragLastPt = pt
                updateSelectedTextBoxViewRect(for: existing)
                setNeedsDisplay()
            } else {
                store.startInlineTextBox(at: pt, viewPos: viewLoc)
                activeTouch = nil
            }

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
        guard let store = store else { return }
        let matchedActive = activeTouch.flatMap { touches.contains($0) ? $0 : nil }
        guard let touch = matchedActive ?? touches.first else { return }

        if activeTouch == nil, let lastLoc = singlePanLastLoc {
            let loc = touch.location(in: self)
            if let startLoc = singlePanStartLoc, hypot(loc.x - startLoc.x, loc.y - startLoc.y) > 8 {
                singlePanMoved = true
            }
            if singlePanMoved {
                let now = CACurrentMediaTime()
                let dt = max(0.004, now - singlePanLastTime)
                let dx = loc.x - lastLoc.x
                let dy = loc.y - lastLoc.y
                singlePanVelocity = CGPoint(
                    x: singlePanVelocity.x * 0.4 + (dx / CGFloat(dt)) * 0.6,
                    y: singlePanVelocity.y * 0.4 + (dy / CGFloat(dt)) * 0.6
                )
                singlePanLastTime = now
                if !store.preferences.zoomLockEnabled {
                    panOffset.x += dx
                }
                panOffset.y += dy
                clampPanOffset()
                singlePanLastLoc = loc
                checkContinuousScrollPageSwitch()
                setNeedsDisplay()
            }
            return
        }

        guard touch == activeTouch else { return }
        let pt = viewToPage(touch.location(in: self))

        // Dragging selected TextBox directly (without Lasso!)
        if isDraggingTextBox, let tbId = draggingTextBoxId {
            if hypot(pt.x - textBoxDragStartPt.x, pt.y - textBoxDragStartPt.y) > 4 {
                if !textBoxDidDrag, let tb = activePage?.textBoxes.first(where: { $0.id == tbId }) {
                    alignDragOriginRect = tb.bounds.cgRect
                    alignDragRawDelta = .zero
                }
                textBoxDidDrag = true
            }
            if textBoxDidDrag {
                let rawDx = pt.x - textBoxDragLastPt.x
                let rawDy = pt.y - textBoxDragLastPt.y
                textBoxDragLastPt = pt
                alignDragRawDelta.x += rawDx
                alignDragRawDelta.y += rawDy
                var applyDx = Double(rawDx)
                var applyDy = Double(rawDy)
                if let page = activePage, let origin = alignDragOriginRect,
                   let curTb = page.textBoxes.first(where: { $0.id == tbId }) {
                    let cand = origin.offsetBy(dx: alignDragRawDelta.x, dy: alignDragRawDelta.y)
                    let snap = computeAlignmentSnap(movingRect: cand, page: page, excludeImageIds: [], excludeTextBoxIds: [tbId])
                    activeAlignmentGuides = snap.guides
                    let targetX = Double(cand.origin.x + snap.dx)
                    let targetY = Double(cand.origin.y + snap.dy)
                    applyDx = targetX - curTb.x
                    applyDy = targetY - curTb.y
                }
                store.mutateCurrentPage(pushUndo: false) { p in
                    if let i = p.textBoxes.firstIndex(where: { $0.id == tbId }) {
                        p.textBoxes[i].x += applyDx
                        p.textBoxes[i].y += applyDy
                        updateSelectedTextBoxViewRect(for: p.textBoxes[i])
                    }
                }
                setNeedsDisplay()
            }
            return
        }

        if isDraggingRuler {
            let dx = pt.x - rulerDragLastPt.x
            let dy = pt.y - rulerDragLastPt.y
            rulerDragLastPt = pt
            store.rulerCenterPt = CGPoint(x: store.rulerCenterPt.x + dx, y: store.rulerCenterPt.y + dy)
            setNeedsDisplay()
            return
        }

        if isResizingZoomTarget {
            if let page = activePage {
                var r = store.zoomTargetRect
                let minW = 32.0
                let minH = 24.0
                r.right = max(r.left + minW, min(page.widthPt, Double(pt.x)))
                r.bottom = max(r.top + minH, min(page.heightPt, Double(pt.y)))
                store.zoomTargetRect = r
            }
            setNeedsDisplay()
            return
        }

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

        // Live Rectangle / Ellipse preview when dragging with Shape Tool
        if isShapeToolStroke, let start = shapeDragStartPt, var st = activeStroke,
           (store.shapeToolMode == .RECTANGLE || store.shapeToolMode == .ELLIPSE) {
            st.points = store.shapeToolMode == .RECTANGLE
                ? ShapeRecognizer.buildRectPoints(from: start, to: pt)
                : ShapeRecognizer.buildEllipsePoints(from: start, to: pt)
            st.fillColorArgb = store.preferences.autoFillClosedShapes ? st.colorArgb : nil
            activeStroke = st
            setNeedsDisplay()
            return
        }

        // Coalesced 240Hz Apple Pencil drawing (with Hold-to-Snap lock & Ruler edge-snap support!)
        if let stab = stabilizer, var st = activeStroke {
            // CRITICAL FIX: once Hold-to-Snap has converted the stroke into a clean shape,
            // NEVER overwrite st.points with raw stabilizer points!
            if var shape = snappedShape {
                if shape.kind == .line && shape.vertices.count >= 2 {
                    shape.vertices[1] = pt
                    let newPts = ShapeRecognizer.rebuildFromVertices(shape: shape, vertices: shape.vertices, baseWidth: st.baseWidth)
                    shape.points = newPts
                    snappedShape = shape
                    st.points = newPts
                    activeStroke = st
                    setNeedsDisplay()
                }
                return
            }

            let coalesced = event?.coalescedTouches(for: touch) ?? [touch]
            let isPencil = touch.type == .pencil
            for ct in coalesced {
                var cpt = viewToPage(ct.location(in: self))
                if rulerSnapEdgeSign != 0 && store.isRulerVisible {
                    cpt = projectToRulerEdge(cpt, center: store.rulerCenterPt, angleDeg: store.rulerAngleDeg, edgeSign: rulerSnapEdgeSign)
                    st.isStraightLine = true
                }
                let pressure = isPencil && ct.maximumPossibleForce > 0 ? Double(ct.force / ct.maximumPossibleForce) : 0.5
                let ts = Int64(Date().timeIntervalSince1970 * 1000)
                st.points = stab.addPoint(x: Double(cpt.x), y: Double(cpt.y), pressure: pressure, timestampMs: ts)
                if hypot(cpt.x - lastRawPt.x, cpt.y - lastRawPt.y) > 6 {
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
            let rawDx = pt.x - selDragLastPt.x
            let rawDy = pt.y - selDragLastPt.y
            selDragLastPt = pt
            alignDragRawDelta.x += rawDx
            alignDragRawDelta.y += rawDy
            var applyDx = Double(rawDx)
            var applyDy = Double(rawDy)
            if let page = activePage, let origin = alignDragOriginRect, let curB = store.selection.bounds {
                let cand = origin.offsetBy(dx: alignDragRawDelta.x, dy: alignDragRawDelta.y)
                let snap = computeAlignmentSnap(
                    movingRect: cand,
                    page: page,
                    excludeImageIds: store.selection.imageIds,
                    excludeTextBoxIds: store.selection.textBoxIds
                )
                activeAlignmentGuides = snap.guides
                let targetX = Double(cand.origin.x + snap.dx)
                let targetY = Double(cand.origin.y + snap.dy)
                applyDx = targetX - curB.left
                applyDy = targetY - curB.top
            }
            translateSelection(dx: applyDx, dy: applyDy)
            setNeedsDisplay()
            return
        }

        if isRotatingSelection {
            let curAngle = atan2(pt.y - selRotatePivot.y, pt.x - selRotatePivot.x)
            let delta = curAngle - selPrevAngle
            selPrevAngle = curAngle
            rotateSelection(deltaRad: Double(delta), pivot: selRotatePivot)
            setNeedsDisplay()
            return
        }

        if isScalingXOnly {
            let prevDx = max(10.0, Double(abs(selDragLastPt.x - selScaleAnchor.x)))
            let curDx = max(10.0, Double(abs(pt.x - selScaleAnchor.x)))
            let sx = max(0.5, min(2.0, curDx / prevDx))
            selDragLastPt = pt
            scaleSelectionXY(sx: sx, sy: 1.0, anchor: selScaleAnchor)
            setNeedsDisplay()
            return
        }

        if isScalingYOnly {
            let prevDy = max(10.0, Double(abs(selDragLastPt.y - selScaleAnchor.y)))
            let curDy = max(10.0, Double(abs(pt.y - selScaleAnchor.y)))
            let sy = max(0.5, min(2.0, curDy / prevDy))
            selDragLastPt = pt
            scaleSelectionXY(sx: 1.0, sy: sy, anchor: selScaleAnchor)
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
        guard let store = store else { return }
        if touches.contains(where: { $0.type == .pencil }) {
            lastPencilUpTime = Date().timeIntervalSince1970
        }
        let matchedActive = activeTouch.flatMap { touches.contains($0) ? $0 : nil }
        guard let touch = matchedActive ?? touches.first else { return }

        // Finger tap (not scroll!) outside lasso selection -> deselect lasso & text box!
        if activeTouch == nil && singlePanLastLoc != nil {
            let wasTap = !singlePanMoved
            let endVel = singlePanVelocity
            singlePanLastLoc = nil
            singlePanStartLoc = nil
            singlePanMoved = false
            singlePanVelocity = .zero
            if wasTap {
                let pt = viewToPage(touch.location(in: self))
                if !store.selection.isEmpty {
                    let hitSel = store.selection.bounds?.cgRect.insetBy(dx: -8, dy: -8).contains(pt) ?? false
                    if !hitSel {
                        store.selection = LassoSelection()
                        setNeedsDisplay()
                    }
                }
                if store.selectedTextBoxId != nil {
                    store.selectedTextBoxId = nil
                    store.selectedTextBoxViewRect = nil
                    setNeedsDisplay()
                }
            } else {
                if hypot(endVel.x, endVel.y) > 85 {
                    startMomentumScroll(velocity: endVel)
                } else {
                    syncViewportToStoreIfNeeded(force: true)
                }
            }
            return
        }

        guard touch == activeTouch else { return }
        holdTimer?.invalidate()
        holdTimer = nil
        rulerSnapEdgeSign = 0

        if isDraggingTextBox {
            let tbId = draggingTextBoxId
            let didDrag = textBoxDidDrag
            let wasAlready = textBoxWasAlreadySelected
            isDraggingTextBox = false
            draggingTextBoxId = nil
            textBoxDidDrag = false
            textBoxWasAlreadySelected = false
            activeAlignmentGuides = []
            alignDragOriginRect = nil
            alignDragRawDelta = .zero
            activeTouch = nil
            if didDrag {
                store.persistCurrentNotebook()
                setNeedsDisplay()
            } else if wasAlready, let tbId = tbId, let page = activePage,
                      let tb = page.textBoxes.first(where: { $0.id == tbId }) {
                store.textSettings.fontFamily = tb.fontFamily
                store.textSettings.fontSizePt = tb.fontSizePt
                store.textSettings.colorArgb = tb.colorArgb
                store.textSettings.isBold = tb.isBold
                store.textSettings.isItalic = tb.isItalic
                store.textSettings.isUnderline = tb.isUnderline
                store.textSettings.textAlign = tb.textAlign
                store.textSettings.listStyle = tb.listStyle
                store.textSettings.isVertical = tb.isVertical
                updateSelectedTextBoxViewRect(for: tb)
                store.editingTextBox = tb
            }
            setNeedsDisplay()
            return
        }

        if isDraggingRuler {
            isDraggingRuler = false
            activeTouch = nil
            return
        }

        if isDraggingZoomTarget || isResizingZoomTarget {
            isDraggingZoomTarget = false
            isResizingZoomTarget = false
            activeTouch = nil
            return
        }

        if draggingVertexIdx >= 0 {
            draggingVertexIdx = -1
            activeTouch = nil
            store.persistCurrentNotebook()
            return
        }

        if isShapeToolStroke, var st = activeStroke {
            if let stab = stabilizer {
                let finalPts = stab.finish()
                if !finalPts.isEmpty { st.points = finalPts }
            }
            // Allow scratch-to-erase in shape tool (freehand line/curve & curve-specialized modes)
            if store.preferences.scratchToEraseEnabled &&
               (store.shapeToolMode == .LINE_CURVE_ARROW || store.shapeToolMode == .CURVE) &&
               EraserEngine.isScratchGesture(points: st.points, visualScale: Double(viewScale)),
               let page = activePage {
                let b = st.bounds
                let hitIds = Set(page.strokes.filter { other in
                    let ob = other.bounds
                    if ob.right < b.left || ob.left > b.right || ob.bottom < b.top || ob.top > b.bottom { return false }
                    return other.points.contains { pt in
                        pt.x >= b.left - 3 && pt.x <= b.right + 3 && pt.y >= b.top - 3 && pt.y <= b.bottom + 3
                    }
                }.map(\.id))
                if !hitIds.isEmpty {
                    isShapeToolStroke = false
                    shapeDragStartPt = nil
                    stabilizer = nil
                    activeStroke = nil
                    activeTouch = nil
                    store.mutateCurrentPage(pushUndo: true) { p in
                        p.strokes.removeAll { hitIds.contains($0.id) }
                    }
                    store.showBanner("スクラッチ消しで\(hitIds.count)本の線を消去しました")
                    setNeedsDisplay()
                    return
                }
            }
            let finalized = ShapeRecognizer.finalizeShapeToolStroke(
                st,
                mode: store.shapeToolMode,
                arrowMode: store.shapeArrowMode,
                curvePreset: store.shapeCurvePreset,
                existingStrokes: activePage?.strokes ?? [],
                autoFill: store.preferences.autoFillClosedShapes
            )
            isShapeToolStroke = false
            shapeDragStartPt = nil
            stabilizer = nil
            activeStroke = nil
            activeTouch = nil
            if finalized.points.count >= 2 && (finalized.bounds.width >= 3 || finalized.bounds.height >= 3) {
                store.mutateCurrentPage(pushUndo: true) { p in
                    p.strokes.append(finalized)
                }
            }
            setNeedsDisplay()
            return
        }

        if let stab = stabilizer, var st = activeStroke {
            let finalPts = stab.finish()
            if !st.isShape && !st.isStraightLine && snappedShape == nil {
                st.points = finalPts.isEmpty ? st.points : finalPts
            }
            // Highlighter Straight-Line Lock mode (matches Android!)
            if st.penType == .HIGHLIGHTER && store.highlighterSettings.straightLineMode,
               let first = st.points.first, let last = st.points.last {
                var endX = last.x
                var endY = last.y
                let dx = endX - first.x
                let dy = endY - first.y
                let dist = hypot(dx, dy)
                if dist > 4 {
                    let angle = abs(atan2(dy, dx))
                    if angle < 0.17 || abs(angle - .pi) < 0.17 { endY = first.y }
                    else if abs(angle - .pi * 0.5) < 0.17 { endX = first.x }
                }
                st.points = [
                    StrokePoint(x: first.x, y: first.y, pressure: 0.5, width: st.baseWidth),
                    StrokePoint(x: endX, y: endY, pressure: 0.5, width: st.baseWidth)
                ]
                st.isStraightLine = true
            }
            stabilizer = nil
            activeStroke = nil
            activeTouch = nil

            // Tap on existing text box text even in PEN mode -> select it with frame & nearby options!
            if !st.isShape && !st.isStraightLine && snappedShape == nil,
               st.bounds.width < 4.5 && st.bounds.height < 4.5,
               let firstPt = st.points.first,
               let page = activePage,
               let hitTb = page.textBoxes.reversed().first(where: { $0.bounds.cgRect.contains(CGPoint(x: firstPt.x, y: firstPt.y)) }) {
                store.selectedTextBoxId = hitTb.id
                store.selection = LassoSelection()
                updateSelectedTextBoxViewRect(for: hitTb)
                setNeedsDisplay()
                return
            }

            // Scratch-to-erase detection (only when enabled in settings and overlapping existing strokes)
            if store.preferences.scratchToEraseEnabled &&
               st.penType != .HIGHLIGHTER && !st.isShape && !st.isStraightLine &&
               EraserEngine.isScratchGesture(points: st.points, visualScale: Double(viewScale)),
               let page = activePage {
                let b = st.bounds
                let hitIds = Set(page.strokes.filter { other in
                    let ob = other.bounds
                    if ob.right < b.left || ob.left > b.right || ob.bottom < b.top || ob.top > b.bottom { return false }
                    return other.points.contains { pt in
                        pt.x >= b.left - 3 && pt.x <= b.right + 3 && pt.y >= b.top - 3 && pt.y <= b.bottom + 3
                    }
                }.map(\.id))
                if !hitIds.isEmpty {
                    store.mutateCurrentPage(pushUndo: true) { p in
                        p.strokes.removeAll { hitIds.contains($0.id) }
                    }
                    store.showBanner("スクラッチ消しで\(hitIds.count)本の線を消去しました")
                    setNeedsDisplay()
                    return
                }
            }

            store.mutateCurrentPage(pushUndo: true) { p in
                p.strokes.append(st)
            }
            if st.isShape || st.isStraightLine || snappedShape != nil {
                snappedStrokeId = st.id
            }
            setNeedsDisplay()
            return
        }

        if isErasing {
            isErasing = false
            eraserCursorPt = nil
            activeTouch = nil
            if didEraseAnything {
                store.activeTool = store.prevToolBeforeEraser
            }
            setNeedsDisplay()
            return
        }

        if isMovingSelection || isScalingSelection || isScalingXOnly || isScalingYOnly || isRotatingSelection {
            isMovingSelection = false
            isScalingSelection = false
            isScalingXOnly = false
            isScalingYOnly = false
            isRotatingSelection = false
            activeAlignmentGuides = []
            alignDragOriginRect = nil
            alignDragRawDelta = .zero
            activeTouch = nil
            store.persistCurrentNotebook()
            setNeedsDisplay()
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
                store.selection = LassoEngine.select(
                    page: page,
                    polygon: poly,
                    isRect: store.lassoMode == .RECTANGLE,
                    requireFullEnclosure: store.preferences.lassoRequireFullEnclosure
                )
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
        singlePanStartLoc = nil
        singlePanMoved = false
        isDraggingTextBox = false
        draggingTextBoxId = nil
        isDraggingRuler = false
        rulerSnapEdgeSign = 0
        isDraggingZoomTarget = false
        isResizingZoomTarget = false
        draggingVertexIdx = -1
        isMovingSelection = false
        isScalingSelection = false
        isScalingXOnly = false
        isScalingYOnly = false
        isRotatingSelection = false
        activeAlignmentGuides = []
        alignDragOriginRect = nil
        alignDragRawDelta = .zero
        setNeedsDisplay()
    }

    private func updateSelectedTextBoxViewRect(for tb: TextBoxItem) {
        let b = tb.bounds.cgRect
        let vr = CGRect(
            x: b.origin.x * viewScale + panOffset.x,
            y: b.origin.y * viewScale + panOffset.y,
            width: b.width * viewScale,
            height: b.height * viewScale
        )
        let sc = viewScale
        Task { @MainActor [weak self] in
            self?.store?.canvasViewScale = sc
            self?.store?.selectedTextBoxViewRect = vr
        }
    }

    // MARK: - Helpers (Hold-to-Snap on RunLoop.common, Ruler geometry, Eyedropper)

    private func scheduleHoldToSnap() {
        holdTimer?.invalidate()
        guard let store = store, store.preferences.holdToSnapEnabled, rulerSnapEdgeSign == 0 else { return }
        let delay = TimeInterval(store.preferences.holdToSnapDelayMs) / 1000.0
        // CRITICAL on iOS: schedule on .common RunLoop mode so timer fires during active touch tracking!
        let timer = Timer(timeInterval: delay, repeats: false) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.trySnapActiveStroke()
            }
        }
        RunLoop.main.add(timer, forMode: .common)
        holdTimer = timer
    }

    private func pageToRulerLocal(_ pt: CGPoint, center: CGPoint, angleDeg: Double) -> CGPoint {
        let rad = CGFloat(-angleDeg * .pi / 180.0)
        let dx = pt.x - center.x
        let dy = pt.y - center.y
        return CGPoint(x: dx * cos(rad) - dy * sin(rad), y: dx * sin(rad) + dy * cos(rad))
    }

    private func projectToRulerEdge(_ pt: CGPoint, center: CGPoint, angleDeg: Double, edgeSign: CGFloat) -> CGPoint {
        let local = pageToRulerLocal(pt, center: center, angleDeg: angleDeg)
        let clampedY: CGFloat = edgeSign * 22.0
        let rad = CGFloat(angleDeg * .pi / 180.0)
        return CGPoint(
            x: center.x + local.x * cos(rad) - clampedY * sin(rad),
            y: center.y + local.x * sin(rad) + clampedY * cos(rad)
        )
    }

    private func sampleColor(at viewPoint: CGPoint) -> UIColor? {
        var pixel: [UInt8] = [0, 0, 0, 0]
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(data: &pixel, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        ctx.translateBy(x: -viewPoint.x, y: -viewPoint.y)
        layer.render(in: ctx)
        return UIColor(red: CGFloat(pixel[0]) / 255.0, green: CGFloat(pixel[1]) / 255.0, blue: CGFloat(pixel[2]) / 255.0, alpha: 1.0)
    }

    @MainActor
    private func trySnapActiveStroke() {
        guard let store = store, var st = activeStroke, let page = activePage else { return }

        // Pen-mode PDF Text Gesture Annotation: if holding still on a PDF page over text -> select PDF text!
        if page.pdfFileName != nil,
           st.bounds.width < 12 && st.bounds.height < 12,
           let nb = store.currentNotebook,
           let pdfPage = store.repository.loadPdfPage(notebookId: nb.id, page: page),
           let first = st.points.first {
            let mediaBox = pdfPage.bounds(for: .mediaBox)
            let pdfPt = CGPoint(
                x: mediaBox.origin.x + CGFloat(first.x / max(1, page.widthPt)) * mediaBox.width,
                y: mediaBox.origin.y + (1.0 - CGFloat(first.y / max(1, page.heightPt))) * mediaBox.height
            )
            if let pdfSel = pdfPage.selectionForWord(at: pdfPt) ?? pdfPage.selectionForLine(at: pdfPt),
               let text = pdfSel.string?.trimmingCharacters(in: .whitespacesAndNewlines),
               !text.isEmpty {
                let selBounds = pdfSel.bounds(for: pdfPage)
                let leftPt = Double((selBounds.minX - mediaBox.origin.x) / max(1, mediaBox.width)) * page.widthPt
                let rightPt = Double((selBounds.maxX - mediaBox.origin.x) / max(1, mediaBox.width)) * page.widthPt
                let topPt = (1.0 - Double((selBounds.maxY - mediaBox.origin.y) / max(1, mediaBox.height))) * page.heightPt
                let bottomPt = (1.0 - Double((selBounds.minY - mediaBox.origin.y) / max(1, mediaBox.height))) * page.heightPt
                cancelActiveStroke()
                store.pdfTextSelection = PdfGestureSelection(
                    text: text,
                    rectPt: RectBounds(left: leftPt, top: topPt, right: rightPt, bottom: bottomPt)
                )
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                setNeedsDisplay()
                return
            }
        }

        guard var rec = ShapeRecognizer.recognize(points: st.points, existingStrokes: page.strokes) else { return }
        if rec.kind == .line, rec.vertices.count >= 2 {
            let (snappedStart, snappedEnd) = LassoEngine.snapStraightLineEndpoints(
                start: rec.vertices[0],
                end: rec.vertices[1],
                existingStrokes: page.strokes
            )
            if snappedStart != rec.vertices[0] || snappedEnd != rec.vertices[1] {
                rec.vertices[0] = snappedStart
                rec.vertices[1] = snappedEnd
                let w = st.baseWidth
                rec.points = (0...16).map { i in
                    let t = Double(i) / 16.0
                    return StrokePoint(
                        x: Double(snappedStart.x) + (Double(snappedEnd.x) - Double(snappedStart.x)) * t,
                        y: Double(snappedStart.y) + (Double(snappedEnd.y) - Double(snappedStart.y)) * t,
                        pressure: 0.5,
                        width: w
                    )
                }
            }
        }
        st.points = rec.points
        st.isShape = rec.kind != .line
        st.isStraightLine = rec.kind == .line
        if rec.isClosed && store.preferences.autoFillClosedShapes {
            st.fillColorArgb = st.colorArgb
        }
        activeStroke = st
        snappedShape = rec
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        store.showBanner("\(rec.labelJa)に補正しました")
        setNeedsDisplay()
    }

    private func canIndependentRectResize(page: PageData, sel: LassoSelection) -> Bool {
        guard !sel.strokeIds.isEmpty, sel.imageIds.isEmpty, sel.textBoxIds.isEmpty else { return false }
        let selected = page.strokes.filter { sel.strokeIds.contains($0.id) }
        return !selected.isEmpty && selected.allSatisfy { $0.isShape }
    }

    private func scaleSelectionXY(sx: Double, sy: Double, anchor: CGPoint) {
        guard let store = store else { return }
        let sel = store.selection
        let ax = Double(anchor.x), ay = Double(anchor.y)
        store.mutateCurrentPage(pushUndo: false) { p in
            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) {
                for j in p.strokes[i].points.indices {
                    p.strokes[i].points[j].x = ax + (p.strokes[i].points[j].x - ax) * sx
                    p.strokes[i].points[j].y = ay + (p.strokes[i].points[j].y - ay) * sy
                }
            }
        }
        if let page = activePage {
            store.selection.bounds = LassoEngine.computeBounds(page: page, selection: store.selection)
        }
    }

    private func rotateSelection(deltaRad: Double, pivot: CGPoint) {
        guard let store = store else { return }
        let sel = store.selection
        let px = Double(pivot.x), py = Double(pivot.y)
        let cosA = cos(deltaRad), sinA = sin(deltaRad)
        store.mutateCurrentPage(pushUndo: false) { p in
            for i in p.strokes.indices where sel.strokeIds.contains(p.strokes[i].id) {
                for j in p.strokes[i].points.indices {
                    let dx = p.strokes[i].points[j].x - px
                    let dy = p.strokes[i].points[j].y - py
                    p.strokes[i].points[j].x = px + dx * cosA - dy * sinA
                    p.strokes[i].points[j].y = py + dx * sinA + dy * cosA
                }
            }
            for i in p.images.indices where sel.imageIds.contains(p.images[i].id) {
                let cx = p.images[i].x + p.images[i].width * 0.5 - px
                let cy = p.images[i].y + p.images[i].height * 0.5 - py
                p.images[i].x = px + cx * cosA - cy * sinA - p.images[i].width * 0.5
                p.images[i].y = py + cx * sinA + cy * cosA - p.images[i].height * 0.5
            }
            for i in p.textBoxes.indices where sel.textBoxIds.contains(p.textBoxes[i].id) {
                let cx = p.textBoxes[i].x + p.textBoxes[i].width * 0.5 - px
                let cy = p.textBoxes[i].y + p.textBoxes[i].height * 0.5 - py
                p.textBoxes[i].x = px + cx * cosA - cy * sinA - p.textBoxes[i].width * 0.5
                p.textBoxes[i].y = py + cx * sinA + cy * cosA - p.textBoxes[i].height * 0.5
            }
        }
        if let page = activePage {
            store.selection.bounds = LassoEngine.computeBounds(page: page, selection: store.selection)
        }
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

    private func pageContentKey(nbId: String, nbUpdatedAt: Int64, page p: PageData, isCur: Bool, store: AppStore) -> String {
        var h = Hasher()
        h.combine(nbId)
        h.combine(nbUpdatedAt)
        h.combine(p.id)
        h.combine(p.widthPt)
        h.combine(p.heightPt)
        h.combine(p.template.rawValue)
        h.combine(p.backgroundColor.rawValue)
        h.combine(p.pdfPageIndex ?? -1)
        h.combine(p.strokes.count)
        for s in p.strokes {
            h.combine(s.id)
            h.combine(s.colorArgb)
            h.combine(s.points.count)
            if let f = s.points.first {
                h.combine(Int(f.x * 10))
                h.combine(Int(f.y * 10))
            }
            if let l = s.points.last {
                h.combine(Int(l.x * 10))
                h.combine(Int(l.y * 10))
            }
        }
        h.combine(p.images.count)
        for img in p.images {
            h.combine(img.id)
            h.combine(Int(img.x * 10))
            h.combine(Int(img.y * 10))
            h.combine(Int(img.width * 10))
            h.combine(Int(img.height * 10))
        }
        h.combine(p.textBoxes.count)
        for tb in p.textBoxes {
            h.combine(tb.id)
            h.combine(tb.text)
            h.combine(Int(tb.x * 10))
            h.combine(Int(tb.y * 10))
            h.combine(Int(tb.width * 10))
            h.combine(Int(tb.height * 10))
            h.combine(Int(tb.fontSizePt * 10))
            h.combine(tb.colorArgb)
            h.combine(tb.textAlign)
            h.combine(tb.isBold)
            h.combine(tb.isVertical)
            h.combine(tb.spans.count)
        }
        h.combine(p.maskTapes.count)
        for mt in p.maskTapes {
            h.combine(mt.id)
            h.combine(mt.isRevealed)
            h.combine(Int(mt.x * 10))
            h.combine(Int(mt.y * 10))
        }
        if isCur && !readOnlyOverride {
            h.combine(store.selection.isEmpty)
            h.combine(store.selection.strokeIds.count)
            h.combine(store.selection.imageIds.count)
            h.combine(store.selection.textBoxIds.count)
            h.combine(store.selectedTextBoxId ?? "")
            h.combine(store.editingTextBox?.id ?? "")
        }
        return "\(p.id)_\(h.finalize())"
    }

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext(), let store = store, let nb = store.currentNotebook, let page = activePage else { return }

        let isActivelyGesturingViewport = isPinchingViewport || isTwoFingerPanning || momentumDisplayLink != nil || singlePanLastLoc != nil

        // Publish latest view-space rects for SwiftUI overlays only when not actively pinching/scrolling
        // so SwiftUI does not re-evaluate EditorView on every 120Hz frame.
        if !readOnlyOverride && !isActivelyGesturingViewport {
            if !store.selection.isEmpty, let sb = store.selection.bounds?.cgRect {
                let vr = CGRect(
                    x: sb.origin.x * viewScale + panOffset.x,
                    y: sb.origin.y * viewScale + panOffset.y,
                    width: sb.width * viewScale,
                    height: sb.height * viewScale
                )
                if store.lassoSelectionViewRect != vr {
                    Task { @MainActor [weak self] in
                        self?.store?.lassoSelectionViewRect = vr
                    }
                }
            } else if store.lassoSelectionViewRect != nil {
                Task { @MainActor [weak self] in
                    self?.store?.lassoSelectionViewRect = nil
                }
            }
            let sc = viewScale
            if abs(store.canvasViewScale - sc) > 0.005 {
                Task { @MainActor in store.canvasViewScale = sc }
            }
            if let editTb = store.editingTextBox {
                let b = editTb.bounds.cgRect
                let vr = CGRect(
                    x: b.origin.x * viewScale + panOffset.x,
                    y: b.origin.y * viewScale + panOffset.y,
                    width: b.width * viewScale,
                    height: b.height * viewScale
                )
                if store.selectedTextBoxViewRect != vr {
                    Task { @MainActor in store.selectedTextBoxViewRect = vr }
                }
            }
        }

        let scrollDir = store.preferences.pageScrollDirection
        let pageLayouts = continuousPageOffsets(pages: nb.pages, activeIndex: store.currentPageIndex, direction: scrollDir)
        let visibleBounds = bounds.insetBy(dx: -40, dy: -40)
        let isInteractiveMutation = isMovingSelection || isScalingSelection || isScalingXOnly || isScalingYOnly || isRotatingSelection || isDraggingTextBox || draggingVertexIdx >= 0
        let screenScale = min(2.0, UIScreen.main.scale)
        let nowTs = CACurrentMediaTime()

        ctx.saveGState()
        ctx.translateBy(x: panOffset.x, y: panOffset.y)
        ctx.scaleBy(x: viewScale, y: viewScale)

        for item in pageLayouts {
            let p = item.page
            let screenRect = CGRect(
                x: panOffset.x + item.dx * viewScale,
                y: panOffset.y + item.dy * viewScale,
                width: CGFloat(p.widthPt) * viewScale,
                height: CGFloat(p.heightPt) * viewScale
            )
            if !screenRect.intersects(visibleBounds) { continue }

            ctx.saveGState()
            ctx.translateBy(x: item.dx, y: item.dy)
            let pRect = CGRect(x: 0, y: 0, width: p.widthPt, height: p.heightPt)
            let isCur = item.index == store.currentPageIndex

            // Drop shadow when settled; lightweight border during active 120Hz gestures to avoid blur overhead
            if !isActivelyGesturingViewport {
                ctx.saveGState()
                ctx.setShadow(offset: CGSize(width: 0, height: 4), blur: 14, color: UIColor(white: 0, alpha: 0.16).cgColor)
                ctx.setFillColor(UIColor.white.cgColor)
                ctx.fill(pRect)
                ctx.restoreGState()
            }

            let maxPageDim = max(1.0, max(CGFloat(p.widthPt), CGFloat(p.heightPt)))
            let desiredScale = max(0.5, viewScale * screenScale)
            let desiredPx = maxPageDim * desiredScale
            let canUseNativeTile = desiredPx <= 3200.0
            let contentKey = pageContentKey(nbId: nb.id, nbUpdatedAt: nb.updatedAt, page: p, isCur: isCur, store: store)

            // Evict stale tile immediately if page contents changed (prevents erased strokes ghosting on pan/zoom!)
            if let existing = pageTileCache[p.id], existing.contentKey != contentKey {
                pageTileCache.removeValue(forKey: p.id)
            }

            let validCachedEntry = pageTileCache[p.id]
            // Never stretch a low-res tile >1.35x during zoom — fall back to crisp culled vector rendering!
            let isTileSharpEnoughForGesture: Bool = {
                guard let e = validCachedEntry else { return false }
                return desiredScale <= e.renderScale * 1.35
            }()
            let useGestureFastTile = isActivelyGesturingViewport && isTileSharpEnoughForGesture

            if (isCur && isInteractiveMutation) || bounds.width <= 10 || bounds.height <= 10 || (!canUseNativeTile && !useGestureFastTile) {
                if isCur && isInteractiveMutation {
                    pageTileCache.removeValue(forKey: p.id)
                }
                let pdfPage = store.repository.loadPdfPage(notebookId: nb.id, page: p)
                PageRenderer.drawPage(
                    in: ctx,
                    page: p,
                    pdfPage: pdfPage,
                    imageProvider: { store.repository.loadImage(notebookId: nb.id, fileName: $0) },
                    includePaperBackground: true,
                    includeMaskTapes: true,
                    activeStroke: isCur ? activeStroke : nil,
                    selection: (isCur && !readOnlyOverride) ? store.selection : nil,
                    hiddenTextBoxId: isCur ? store.editingTextBox?.id : nil
                )
            } else {
                let targetRenderScale = min(desiredScale, 3200.0 / maxPageDim)
                ctx.interpolationQuality = .high

                let tileImage: UIImage
                if useGestureFastTile, var fastEntry = validCachedEntry {
                    fastEntry.lastUsed = nowTs
                    pageTileCache[p.id] = fastEntry
                    tileImage = fastEntry.image
                } else if var entry = validCachedEntry,
                          abs(entry.renderScale - targetRenderScale) / max(0.1, entry.renderScale) <= 0.10 {
                    entry.lastUsed = nowTs
                    pageTileCache[p.id] = entry
                    tileImage = entry.image
                } else {
                    let fmt = UIGraphicsImageRendererFormat()
                    fmt.scale = targetRenderScale
                    fmt.opaque = true
                    let renderer = UIGraphicsImageRenderer(size: pRect.size, format: fmt)
                    let rendered = renderer.image { rCtx in
                        let bctx = rCtx.cgContext
                        bctx.setFillColor(UIColor.white.cgColor)
                        bctx.fill(pRect)
                        let pdfPage = store.repository.loadPdfPage(notebookId: nb.id, page: p)
                        PageRenderer.drawPage(
                            in: bctx,
                            page: p,
                            pdfPage: pdfPage,
                            imageProvider: { store.repository.loadImage(notebookId: nb.id, fileName: $0) },
                            includePaperBackground: true,
                            includeMaskTapes: true,
                            activeStroke: nil,
                            selection: (isCur && !readOnlyOverride) ? store.selection : nil,
                            hiddenTextBoxId: isCur ? store.editingTextBox?.id : nil
                        )
                    }
                    pageTileCache[p.id] = PageTileEntry(
                        image: rendered,
                        contentKey: contentKey,
                        renderScale: targetRenderScale,
                        lastUsed: nowTs
                    )
                    if pageTileCache.count > 4 {
                        if let oldestKey = pageTileCache.min(by: { $0.value.lastUsed < $1.value.lastUsed })?.key {
                            pageTileCache.removeValue(forKey: oldestKey)
                        }
                    }
                    tileImage = rendered
                }

                tileImage.draw(in: pRect)

                if isActivelyGesturingViewport {
                    ctx.setStrokeColor(UIColor(white: 0, alpha: 0.14).cgColor)
                    ctx.setLineWidth(1.0 / max(0.25, viewScale))
                    ctx.stroke(pRect)
                }

                if isCur, let active = activeStroke {
                    PageRenderer.drawStroke(in: ctx, stroke: active)
                }
            }

            if !isCur && scrollDir != .SINGLE {
                let badge = "P.\(item.index + 1)" as NSString
                let attrs: [NSAttributedString.Key: Any] = [
                    .font: UIFont.systemFont(ofSize: max(9, 11 / max(0.5, viewScale)), weight: .semibold),
                    .foregroundColor: UIColor.secondaryLabel
                ]
                badge.draw(at: CGPoint(x: 10, y: 8), withAttributes: attrs)
            }
            ctx.restoreGState()
        }

        // Writing Guide Overlay (文字バランスガイド)
        if !readOnlyOverride && store.preferences.writingGuideStyle != .NONE {
            ctx.saveGState()
            ctx.setStrokeColor(UIColor.systemTeal.withAlphaComponent(0.28).cgColor)
            ctx.setLineWidth(0.9 / viewScale)
            ctx.setLineDash(phase: 0, lengths: [4 / viewScale, 4 / viewScale])
            let step: CGFloat = 48
            switch store.preferences.writingGuideStyle {
            case .CENTER_CROSS:
                var y: CGFloat = step
                while y < CGFloat(page.heightPt) {
                    ctx.move(to: CGPoint(x: 16, y: y)); ctx.addLine(to: CGPoint(x: CGFloat(page.widthPt) - 16, y: y))
                    y += step
                }
                ctx.move(to: CGPoint(x: CGFloat(page.widthPt) * 0.5, y: 16))
                ctx.addLine(to: CGPoint(x: CGFloat(page.widthPt) * 0.5, y: CGFloat(page.heightPt) - 16))
            case .GRID_BOX:
                var y: CGFloat = 24
                while y + step <= CGFloat(page.heightPt) - 16 {
                    var x: CGFloat = 24
                    while x + step <= CGFloat(page.widthPt) - 16 {
                        ctx.stroke(CGRect(x: x, y: y, width: step, height: step))
                        ctx.move(to: CGPoint(x: x + step * 0.5, y: y)); ctx.addLine(to: CGPoint(x: x + step * 0.5, y: y + step))
                        ctx.move(to: CGPoint(x: x, y: y + step * 0.5)); ctx.addLine(to: CGPoint(x: x + step, y: y + step * 0.5))
                        x += step + 8
                    }
                    y += step + 8
                }
            case .BASELINE:
                var y: CGFloat = 40
                while y < CGFloat(page.heightPt) - 16 {
                    ctx.move(to: CGPoint(x: 16, y: y)); ctx.addLine(to: CGPoint(x: CGFloat(page.widthPt) - 16, y: y))
                    y += 28
                }
            case .NONE:
                break
            }
            ctx.strokePath()
            ctx.restoreGState()
        }

        // Selection Rotation & Independent X/Y Resize Handles
        if !readOnlyOverride, !store.selection.isEmpty, store.selection.hasElements, let b = store.selection.bounds {
            let r = b.cgRect.insetBy(dx: -8, dy: -8)
            let hr = 6.0 / viewScale
            let rotPt = CGPoint(x: r.midX, y: r.minY - 22.0 / viewScale)
            ctx.setStrokeColor(UIColor.systemGreen.cgColor)
            ctx.setLineWidth(1.4 / viewScale)
            ctx.move(to: CGPoint(x: r.midX, y: r.minY))
            ctx.addLine(to: rotPt)
            ctx.strokePath()
            ctx.setFillColor(UIColor.systemGreen.cgColor)
            ctx.fillEllipse(in: CGRect(x: rotPt.x - hr, y: rotPt.y - hr, width: hr * 2, height: hr * 2))

            if canIndependentRectResize(page: page, sel: store.selection) {
                ctx.setFillColor(UIColor.systemOrange.cgColor)
                let rm = CGPoint(x: r.maxX, y: r.midY)
                let bm = CGPoint(x: r.midX, y: r.maxY)
                ctx.fillEllipse(in: CGRect(x: rm.x - hr, y: rm.y - hr, width: hr * 2, height: hr * 2))
                ctx.fillEllipse(in: CGRect(x: bm.x - hr, y: bm.y - hr, width: hr * 2, height: hr * 2))
            }
        }

        // Red alignment (smart snap) guide lines while moving images / text boxes / selections
        if !readOnlyOverride, !activeAlignmentGuides.isEmpty {
            ctx.saveGState()
            ctx.setStrokeColor(UIColor(red: 0.937, green: 0.267, blue: 0.267, alpha: 0.92).cgColor)
            ctx.setLineWidth(1.2 / viewScale)
            ctx.setLineDash(phase: 0, lengths: [5.0 / viewScale, 3.0 / viewScale])
            for g in activeAlignmentGuides {
                if g.isVertical {
                    ctx.move(to: CGPoint(x: g.pos, y: g.start))
                    ctx.addLine(to: CGPoint(x: g.pos, y: g.end))
                } else {
                    ctx.move(to: CGPoint(x: g.start, y: g.pos))
                    ctx.addLine(to: CGPoint(x: g.end, y: g.pos))
                }
            }
            ctx.strokePath()
            ctx.restoreGState()
        }

        // Selected TextBox direct-move frame
        if !readOnlyOverride, let selTbId = store.selectedTextBoxId,
           let tb = page.textBoxes.first(where: { $0.id == selTbId }) {
            let r = tb.bounds.cgRect.insetBy(dx: -4, dy: -4)
            ctx.saveGState()
            ctx.setStrokeColor(UIColor.systemBlue.cgColor)
            ctx.setLineWidth(1.6 / viewScale)
            ctx.setLineDash(phase: 0, lengths: [5 / viewScale, 3 / viewScale])
            ctx.stroke(r)
            ctx.setLineDash(phase: 0, lengths: [])
            ctx.setFillColor(UIColor.white.cgColor)
            let cr = 4.5 / viewScale
            for c in [CGPoint(x: r.minX, y: r.minY), CGPoint(x: r.maxX, y: r.minY), CGPoint(x: r.minX, y: r.maxY), CGPoint(x: r.maxX, y: r.maxY)] {
                let crRect = CGRect(x: c.x - cr, y: c.y - cr, width: cr * 2, height: cr * 2)
                ctx.fillEllipse(in: crRect)
                ctx.strokeEllipse(in: crRect)
            }
            ctx.restoreGState()
        }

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

        // Zoom Writing Box target highlight rectangle + bottom-right diagonal resize handle
        if store.isZoomBoxOpen && !readOnlyOverride && !store.isReadOnly {
            let zr = store.zoomTargetRect.cgRect
            ctx.setFillColor(UIColor.systemBlue.withAlphaComponent(0.10).cgColor)
            ctx.fill(zr)
            ctx.setStrokeColor(UIColor.systemBlue.cgColor)
            ctx.setLineWidth(1.8 / viewScale)
            ctx.stroke(zr)

            let hr = max(4.0, min(14.0, 8.0 / max(0.3, viewScale)))
            let handleRect = CGRect(x: zr.maxX - hr, y: zr.maxY - hr, width: hr * 2, height: hr * 2)
            ctx.setFillColor(UIColor.systemBlue.cgColor)
            ctx.fillEllipse(in: handleRect)
            ctx.setStrokeColor(UIColor.white.cgColor)
            ctx.setLineWidth(1.8 / viewScale)
            ctx.strokeEllipse(in: handleRect)
            let innerR = hr * 0.42
            let innerRect = CGRect(x: zr.maxX - innerR, y: zr.maxY - innerR, width: innerR * 2, height: innerR * 2)
            ctx.setFillColor(UIColor.white.cgColor)
            ctx.fillEllipse(in: innerRect)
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

        // Translucent Graduated Ruler Overlay
        if store.isRulerVisible && !readOnlyOverride {
            ctx.saveGState()
            ctx.translateBy(x: store.rulerCenterPt.x, y: store.rulerCenterPt.y)
            ctx.rotate(by: CGFloat(store.rulerAngleDeg * .pi / 180.0))
            let rRect = CGRect(x: -180, y: -22, width: 360, height: 44)
            ctx.setFillColor(UIColor.systemBackground.withAlphaComponent(0.84).cgColor)
            ctx.fill(rRect)
            ctx.setStrokeColor(UIColor.systemBlue.withAlphaComponent(0.85).cgColor)
            ctx.setLineWidth(1.4)
            ctx.stroke(rRect)
            // Tick marks every 10pt
            ctx.setStrokeColor(UIColor.secondaryLabel.cgColor)
            ctx.setLineWidth(0.8)
            var x: CGFloat = -170
            while x <= 170 {
                let isMajor = Int(x) % 50 == 0
                let tickH: CGFloat = isMajor ? 10 : 5
                ctx.move(to: CGPoint(x: x, y: -22)); ctx.addLine(to: CGPoint(x: x, y: -22 + tickH))
                ctx.move(to: CGPoint(x: x, y: 22)); ctx.addLine(to: CGPoint(x: x, y: 22 - tickH))
                x += 10
            }
            ctx.strokePath()
            // Degree readout in center
            UIGraphicsPushContext(ctx)
            let degStr = "\(Int(round(store.rulerAngleDeg)))°" as NSString
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 11),
                .foregroundColor: UIColor.systemBlue
            ]
            let sz = degStr.size(withAttributes: attrs)
            degStr.draw(at: CGPoint(x: -sz.width * 0.5, y: -sz.height * 0.5), withAttributes: attrs)
            UIGraphicsPopContext()
            ctx.restoreGState()
        }

        ctx.restoreGState()
    }
}
