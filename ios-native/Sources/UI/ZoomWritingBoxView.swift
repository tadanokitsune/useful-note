import SwiftUI
import UIKit

/// Movable & resizable floating Zoom Writing Box with native Apple Pencil drawing and high-magnification support.
struct ZoomWritingBoxView: View {
    @ObservedObject var store: AppStore
    @State private var boxWidth: CGFloat = min(680, UIScreen.main.bounds.width - 24)
    @State private var boxHeight: CGFloat = 220
    @State private var offset: CGSize = .zero
    @State private var dragStartOffset: CGSize = .zero
    @State private var resizeStartSize: CGSize = .zero

    private var approxZoom: String {
        guard let page = store.currentPage else { return "4.0" }
        return String(format: "%.1f", page.widthPt / max(16.0, store.zoomTargetRect.width))
    }

    var body: some View {
        VStack(spacing: 0) {
            // Draggable header bar
            HStack(spacing: 8) {
                Image(systemName: "line.3.horizontal")
                    .font(.caption.bold())
                    .foregroundStyle(.secondary)
                Text("拡大筆記 (\(approxZoom)×)")
                    .font(.caption.bold())
                    .foregroundStyle(Color.accentColor)
                Spacer()
                Button {
                    store.zoomBoxAutoAdvance.toggle()
                } label: {
                    Text(store.zoomBoxAutoAdvance ? "自動送りON" : "自動送りOFF")
                        .font(.system(size: 10, weight: .bold))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(store.zoomBoxAutoAdvance ? Color.accentColor.opacity(0.18) : Color.secondary.opacity(0.14))
                        .clipShape(Capsule())
                }
                Button { scaleTarget(1.2) } label: { Image(systemName: "minus.magnifyingglass") }
                Button { scaleTarget(0.82) } label: { Image(systemName: "plus.magnifyingglass") }
                Button { store.undo() } label: { Image(systemName: "arrow.uturn.backward") }.disabled(!store.canUndo)
                Button { store.redo() } label: { Image(systemName: "arrow.uturn.forward") }.disabled(!store.canRedo)
                Button { stepHorizontal(-0.65) } label: { Image(systemName: "chevron.left") }
                Button { stepHorizontal(0.65) } label: { Image(systemName: "chevron.right") }
                Button { newLine() } label: { Image(systemName: "return") }
                Button { store.isZoomBoxOpen = false } label: { Image(systemName: "xmark") }
            }
            .font(.system(size: 14, weight: .semibold))
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(Color(.secondarySystemBackground))
            .gesture(
                DragGesture()
                    .onChanged { val in
                        offset = CGSize(
                            width: dragStartOffset.width + val.translation.width,
                            height: dragStartOffset.height + val.translation.height
                        )
                    }
                    .onEnded { _ in dragStartOffset = offset }
            )

            // Native Zoom Canvas
            ZStack(alignment: .bottomTrailing) {
                ZoomBoxCanvasRepresentable(store: store)

                // Corner resize handle (width & height!)
                Image(systemName: "arrow.up.left.and.arrow.down.right")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(.white)
                    .padding(6)
                    .background(Color.accentColor.opacity(0.85))
                    .clipShape(Circle())
                    .padding(6)
                    .gesture(
                        DragGesture()
                            .onChanged { val in
                                if resizeStartSize == .zero {
                                    resizeStartSize = CGSize(width: boxWidth, height: boxHeight)
                                }
                                let maxW = UIScreen.main.bounds.width - 16
                                let maxH = UIScreen.main.bounds.height * 0.6
                                boxWidth = max(280, min(maxW, resizeStartSize.width + val.translation.width))
                                boxHeight = max(140, min(maxH, resizeStartSize.height + val.translation.height))
                            }
                            .onEnded { _ in resizeStartSize = .zero }
                    )
            }
        }
        .frame(width: boxWidth, height: boxHeight)
        .background(Color(.systemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.accentColor, lineWidth: 2))
        .shadow(color: .black.opacity(0.22), radius: 14, y: 6)
        .offset(offset)
    }

    private func scaleTarget(_ factor: Double) {
        guard let page = store.currentPage else { return }
        let r = store.zoomTargetRect
        let cx = (r.left + r.right) * 0.5
        let cy = (r.top + r.bottom) * 0.5
        let nw = max(page.widthPt / 14.0, min(page.widthPt, r.width * factor))
        let nh = max(page.heightPt / 18.0, min(page.heightPt, r.height * factor))
        let nl = max(0, min(page.widthPt - nw, cx - nw * 0.5))
        let nt = max(0, min(page.heightPt - nh, cy - nh * 0.5))
        store.zoomTargetRect = RectBounds(left: nl, top: nt, right: nl + nw, bottom: nt + nh)
    }

    private func stepHorizontal(_ ratio: Double) {
        guard let page = store.currentPage else { return }
        let r = store.zoomTargetRect
        let w = r.width
        let nl = max(0, min(page.widthPt - w, r.left + w * ratio))
        store.zoomTargetRect = RectBounds(left: nl, top: r.top, right: nl + w, bottom: r.bottom)
    }

    private func newLine() {
        guard let page = store.currentPage else { return }
        let r = store.zoomTargetRect
        let w = r.width, h = r.height
        let nt = min(page.heightPt - h, r.top + h * 0.85)
        store.zoomTargetRect = RectBounds(left: 24, top: nt, right: 24 + w, bottom: nt + h)
    }
}

private struct ZoomBoxCanvasRepresentable: UIViewRepresentable {
    @ObservedObject var store: AppStore

    func makeUIView(context: Context) -> ZoomBoxCanvasUIView {
        let v = ZoomBoxCanvasUIView()
        v.store = store
        return v
    }

    func updateUIView(_ uiView: ZoomBoxCanvasUIView, context: Context) {
        uiView.store = store
        uiView.setNeedsDisplay()
    }
}

private final class ZoomBoxCanvasUIView: UIView {
    weak var store: AppStore?
    private var stabilizer: StrokeStabilizer?
    private var activeStroke: Stroke?

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .white
        contentMode = .redraw
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(onPinch(_:)))
        addGestureRecognizer(pinch)
    }

    required init?(coder: NSCoder) { fatalError() }

    @objc private func onPinch(_ g: UIPinchGestureRecognizer) {
        guard let store = store, let page = store.currentPage, g.state == .changed else { return }
        let factor = 1.0 / Double(max(0.5, min(2.0, g.scale)))
        let r = store.zoomTargetRect
        let cx = (r.left + r.right) * 0.5
        let cy = (r.top + r.bottom) * 0.5
        let nw = max(page.widthPt / 14.0, min(page.widthPt, r.width * factor))
        let nh = max(page.heightPt / 18.0, min(page.heightPt, r.height * factor))
        let nl = max(0, min(page.widthPt - nw, cx - nw * 0.5))
        let nt = max(0, min(page.heightPt - nh, cy - nh * 0.5))
        store.zoomTargetRect = RectBounds(left: nl, top: nt, right: nl + nw, bottom: nt + nh)
        g.scale = 1.0
        setNeedsDisplay()
    }

    private func toPagePt(_ loc: CGPoint) -> CGPoint {
        guard let store = store else { return .zero }
        let zr = store.zoomTargetRect
        let scale = min(bounds.width / max(20, CGFloat(zr.width)), bounds.height / max(20, CGFloat(zr.height)))
        return CGPoint(x: CGFloat(zr.left) + loc.x / scale, y: CGFloat(zr.top) + loc.y / scale)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let touch = touches.first else { return }
        if (event?.allTouches?.count ?? 1) >= 2 { stabilizer = nil; activeStroke = nil; return }
        let pt = toPagePt(touch.location(in: self))
        if store.activeTool == .ERASER {
            if let page = store.currentPage {
                let updated = EraserEngine.erase(strokes: page.strokes, at: pt, radius: store.eraserRadiusPt * 0.4, mode: store.eraserMode)
                store.mutateCurrentPage(pushUndo: true) { $0.strokes = updated }
            }
            setNeedsDisplay()
            return
        }
        let isHl = store.activeTool == .HIGHLIGHTER
        let penType = isHl ? PenType.HIGHLIGHTER : store.penSettings.penType
        let width = isHl ? store.highlighterSettings.widthPt : store.penSettings.widthPt
        let color = isHl ? store.highlighterSettings.colorArgb : store.penSettings.colorArgb
        let alpha = isHl ? store.highlighterSettings.alpha : store.penSettings.alpha
        let stab = StrokeStabilizer(config: store.preferences.stabilization(for: penType), penType: penType, baseWidth: width, isPrecisionPointer: touch.type == .pencil)
        let pressure = touch.type == .pencil && touch.maximumPossibleForce > 0 ? Double(touch.force / touch.maximumPossibleForce) : 0.5
        let pts = stab.addPoint(x: Double(pt.x), y: Double(pt.y), pressure: pressure, timestampMs: Int64(Date().timeIntervalSince1970 * 1000))
        stabilizer = stab
        activeStroke = Stroke(penType: penType, colorArgb: color, baseWidth: width, alpha: alpha, points: pts, lineStyle: isHl ? .SOLID : store.penSettings.lineStyle)
        setNeedsDisplay()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let touch = touches.first else { return }
        if store.activeTool == .ERASER {
            let pt = toPagePt(touch.location(in: self))
            if let page = store.currentPage {
                let updated = EraserEngine.erase(strokes: page.strokes, at: pt, radius: store.eraserRadiusPt * 0.4, mode: store.eraserMode)
                store.mutateCurrentPage(pushUndo: false) { $0.strokes = updated }
            }
            setNeedsDisplay()
            return
        }
        guard let stab = stabilizer, var st = activeStroke else { return }
        let coalesced = event?.coalescedTouches(for: touch) ?? [touch]
        for ct in coalesced {
            let pt = toPagePt(ct.location(in: self))
            let pressure = ct.type == .pencil && ct.maximumPossibleForce > 0 ? Double(ct.force / ct.maximumPossibleForce) : 0.5
            st.points = stab.addPoint(x: Double(pt.x), y: Double(pt.y), pressure: pressure, timestampMs: Int64(Date().timeIntervalSince1970 * 1000))
        }
        activeStroke = st
        setNeedsDisplay()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let store = store, let stab = stabilizer, var st = activeStroke else { return }
        let finalPts = stab.finish()
        st.points = finalPts.isEmpty ? st.points : finalPts
        stabilizer = nil
        activeStroke = nil
        store.mutateCurrentPage(pushUndo: true) { $0.strokes.append(st) }
        // Auto-advance right when writing reaches right 25% of the zoom target box
        if store.zoomBoxAutoAdvance, let page = store.currentPage, let last = st.points.last {
            let zr = store.zoomTargetRect
            if last.x > zr.left + zr.width * 0.75 {
                let w = zr.width
                let nl = min(page.widthPt - w, zr.left + w * 0.55)
                if nl > zr.left + 1 {
                    store.zoomTargetRect = RectBounds(left: nl, top: zr.top, right: nl + w, bottom: zr.bottom)
                }
            }
        }
        setNeedsDisplay()
    }

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext(), let store = store, let nb = store.currentNotebook, let page = store.currentPage else { return }
        let zr = store.zoomTargetRect
        let scale = min(bounds.width / max(20, CGFloat(zr.width)), bounds.height / max(20, CGFloat(zr.height)))
        ctx.saveGState()
        ctx.scaleBy(x: scale, y: scale)
        ctx.translateBy(x: -CGFloat(zr.left), y: -CGFloat(zr.top))
        let pdfPage = store.repository.loadPdfPage(notebookId: nb.id, page: page)
        PageRenderer.drawPage(
            in: ctx,
            page: page,
            pdfPage: pdfPage,
            imageProvider: { store.repository.loadImage(notebookId: nb.id, fileName: $0) },
            includePaperBackground: true,
            includeMaskTapes: false,
            activeStroke: activeStroke
        )
        ctx.restoreGState()
    }
}
