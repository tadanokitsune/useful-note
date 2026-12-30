import UIKit
import PDFKit

enum PageRenderer {
    /// Renders an entire UfulNote page (paper background, PDFKit vector page, images, strokes, text boxes, mask tapes)
    /// into a CoreGraphics context in page-point coordinates (0..widthPt, 0..heightPt).
    static func drawPage(
        in ctx: CGContext,
        page: PageData,
        pdfPage: PDFPage?,
        imageProvider: (String) -> UIImage?,
        includePaperBackground: Bool = true,
        includeMaskTapes: Bool = true,
        activeStroke: Stroke? = nil,
        selection: LassoSelection? = nil,
        hiddenTextBoxId: String? = nil
    ) {
        let pageRect = CGRect(x: 0, y: 0, width: page.widthPt, height: page.heightPt)

        ctx.saveGState()
        // 1. Background
        if includePaperBackground {
            ctx.setFillColor(page.backgroundColor.argb.uiColor.cgColor)
            ctx.fill(pageRect)
        } else {
            ctx.setFillColor(UIColor.white.cgColor)
            ctx.fill(pageRect)
        }

        // 2. Native PDFKit Vector Page (razor-sharp at ANY zoom!)
        if let pdfPage = pdfPage {
            ctx.saveGState()
            let mediaBox = pdfPage.bounds(for: .mediaBox)
            let sx = pageRect.width / max(1, mediaBox.width)
            let sy = pageRect.height / max(1, mediaBox.height)
            // PDFKit uses bottom-left origin; flip vertically for UIKit top-left origin
            ctx.translateBy(x: 0, y: pageRect.height)
            ctx.scaleBy(x: sx, y: -sy)
            ctx.translateBy(x: -mediaBox.origin.x, y: -mediaBox.origin.y)
            pdfPage.draw(with: .mediaBox, to: ctx)
            ctx.restoreGState()
        } else if includePaperBackground {
            drawPaperTemplate(in: ctx, page: page)
        }

        // 3. Pasted Images & Text Boxes sorted by zIndex
        let sortedImages = page.images.sorted { $0.zIndex < $1.zIndex }
        for img in sortedImages {
            drawPastedImage(in: ctx, item: img, image: imageProvider(img.fileName))
        }

        // 4. Strokes (Highlighters first with multiply blend, then pens) with clip-rect culling
        let clipRect = ctx.boundingBoxOfClipPath.insetBy(dx: -20, dy: -20)
        let shouldCull = !clipRect.isNull && !clipRect.isInfinite && clipRect.width > 0 && clipRect.height > 0
        for st in page.strokes where st.penType == .HIGHLIGHTER {
            if shouldCull && !st.bounds.cgRect.intersects(clipRect) { continue }
            drawStroke(in: ctx, stroke: st)
        }
        for st in page.strokes where st.penType != .HIGHLIGHTER {
            if shouldCull && !st.bounds.cgRect.intersects(clipRect) { continue }
            drawStroke(in: ctx, stroke: st)
        }
        if let active = activeStroke {
            drawStroke(in: ctx, stroke: active)
        }

        // 5. Text Boxes (supports horizontal & vertical Japanese text + hyperlink underline)
        let sortedTexts = page.textBoxes.sorted { $0.zIndex < $1.zIndex }
        for tb in sortedTexts where tb.id != hiddenTextBoxId {
            drawTextBox(in: ctx, item: tb)
        }

        // 6. Mask Tapes (100% opaque study tape when covered)
        if includeMaskTapes {
            for tape in page.maskTapes {
                let r = tape.bounds.cgRect
                let path = UIBezierPath(roundedRect: r, cornerRadius: 4).cgPath
                ctx.saveGState()
                if tape.isRevealed {
                    ctx.setStrokeColor(tape.colorArgb.uiColor.withAlphaComponent(0.6).cgColor)
                    ctx.setLineWidth(1.5)
                    ctx.setLineDash(phase: 0, lengths: [4, 3])
                    ctx.addPath(path)
                    ctx.strokePath()
                } else {
                    ctx.setFillColor(tape.colorArgb.uiColor.withAlphaComponent(1.0).cgColor)
                    ctx.addPath(path)
                    ctx.fillPath()
                }
                ctx.restoreGState()
            }
        }

        // 7. Lasso Selection Outline
        if let sel = selection, !sel.isEmpty, let b = sel.bounds {
            ctx.saveGState()
            let r = b.cgRect.insetBy(dx: -4, dy: -4)
            ctx.setStrokeColor(UIColor.systemBlue.cgColor)
            ctx.setLineWidth(1.6)
            ctx.setLineDash(phase: 0, lengths: [6, 4])
            ctx.stroke(r)
            // Corner resize handles
            ctx.setLineDash(phase: 0, lengths: [])
            ctx.setFillColor(UIColor.white.cgColor)
            let corners = [
                CGPoint(x: r.minX, y: r.minY), CGPoint(x: r.maxX, y: r.minY),
                CGPoint(x: r.minX, y: r.maxY), CGPoint(x: r.maxX, y: r.maxY)
            ]
            for c in corners {
                let hr = CGRect(x: c.x - 5, y: c.y - 5, width: 10, height: 10)
                ctx.fillEllipse(in: hr)
                ctx.strokeEllipse(in: hr)
            }
            ctx.restoreGState()
        }

        ctx.restoreGState()
    }

    static func drawPaperTemplate(in ctx: CGContext, page: PageData) {
        let w = CGFloat(page.widthPt)
        let h = CGFloat(page.heightPt)
        let color = page.backgroundColor.lineColor
        ctx.saveGState()
        ctx.setStrokeColor(color.cgColor)
        ctx.setFillColor(color.cgColor)
        ctx.setLineWidth(0.6)

        let mmToPt: CGFloat = 72.0 / 25.4
        switch page.template {
        case .BLANK:
            break
        case .GRID_5MM:
            let step = 5.0 * mmToPt
            var x = step
            while x < w {
                ctx.move(to: CGPoint(x: x, y: 0)); ctx.addLine(to: CGPoint(x: x, y: h))
                x += step
            }
            var y = step
            while y < h {
                ctx.move(to: CGPoint(x: 0, y: y)); ctx.addLine(to: CGPoint(x: w, y: y))
                y += step
            }
            ctx.strokePath()
        case .RULED_7MM, .RULED_8MM:
            let step = (page.template == .RULED_7MM ? 7.0 : 8.0) * mmToPt
            var y: CGFloat = 48
            while y < h - 24 {
                ctx.move(to: CGPoint(x: 24, y: y)); ctx.addLine(to: CGPoint(x: w - 24, y: y))
                y += step
            }
            ctx.strokePath()
        case .DOTTED_5MM:
            let step = 5.0 * mmToPt
            var y = step
            while y < h {
                var x = step
                while x < w {
                    ctx.fillEllipse(in: CGRect(x: x - 0.8, y: y - 0.8, width: 1.6, height: 1.6))
                    x += step
                }
                y += step
            }
        case .CORNELL:
            let cueX = w * 0.28
            let sumY = h * 0.82
            let topY: CGFloat = 68
            ctx.move(to: CGPoint(x: 20, y: topY)); ctx.addLine(to: CGPoint(x: w - 20, y: topY))
            ctx.move(to: CGPoint(x: cueX, y: topY)); ctx.addLine(to: CGPoint(x: cueX, y: sumY))
            ctx.move(to: CGPoint(x: 20, y: sumY)); ctx.addLine(to: CGPoint(x: w - 20, y: sumY))
            ctx.strokePath()
            ctx.setLineWidth(0.45)
            let step = 7.0 * mmToPt
            var y = topY + step
            while y < sumY {
                ctx.move(to: CGPoint(x: cueX + 8, y: y)); ctx.addLine(to: CGPoint(x: w - 20, y: y))
                y += step
            }
            ctx.strokePath()
        case .MUSIC_STAFF:
            let staffGap: CGFloat = 56
            let lineGap: CGFloat = 6.5
            var baseY: CGFloat = 60
            while baseY + lineGap * 4 < h - 36 {
                for i in 0..<5 {
                    let y = baseY + CGFloat(i) * lineGap
                    ctx.move(to: CGPoint(x: 32, y: y)); ctx.addLine(to: CGPoint(x: w - 32, y: y))
                }
                baseY += lineGap * 4 + staffGap
            }
            ctx.strokePath()
        case .CHECKLIST:
            let step = 8.0 * mmToPt
            var y: CGFloat = 48
            while y < h - 24 {
                ctx.stroke(CGRect(x: 28, y: y - 10, width: 11, height: 11))
                ctx.move(to: CGPoint(x: 48, y: y)); ctx.addLine(to: CGPoint(x: w - 24, y: y))
                y += step
            }
            ctx.strokePath()
        }
        ctx.restoreGState()
    }

    static func drawStroke(in ctx: CGContext, stroke: Stroke) {
        guard !stroke.points.isEmpty else { return }
        ctx.saveGState()

        let baseColor = stroke.colorArgb.uiColor
        let alpha = CGFloat(stroke.alpha)
        let color = baseColor.withAlphaComponent(stroke.penType == .PENCIL ? alpha * 0.78 : alpha)

        if stroke.penType == .HIGHLIGHTER {
            ctx.setBlendMode(.multiply)
        }

        // Optional closed shape translucent fill
        if let fillArgb = stroke.fillColorArgb, stroke.points.count >= 3 {
            ctx.saveGState()
            ctx.setFillColor(fillArgb.uiColor.withAlphaComponent(0.22).cgColor)
            ctx.move(to: CGPoint(x: stroke.points[0].x, y: stroke.points[0].y))
            for pt in stroke.points.dropFirst() {
                ctx.addLine(to: CGPoint(x: pt.x, y: pt.y))
            }
            ctx.closePath()
            ctx.fillPath()
            ctx.restoreGState()
        }

        ctx.setStrokeColor(color.cgColor)
        ctx.setFillColor(color.cgColor)
        ctx.setLineCap(stroke.penType == .HIGHLIGHTER ? .square : .round)
        ctx.setLineJoin(.round)

        if stroke.lineStyle == .DASHED {
            let d = max(4.0, stroke.baseWidth * 3.0)
            ctx.setLineDash(phase: 0, lengths: [CGFloat(d), CGFloat(d * 0.75)])
        } else if stroke.lineStyle == .DOTTED {
            let gap = max(3.5, stroke.baseWidth * 2.2)
            ctx.setLineDash(phase: 0, lengths: [0.5, CGFloat(gap)])
        }

        if stroke.points.count == 1 {
            let p = stroke.points[0]
            let r = max(0.5, p.width * 0.5)
            ctx.fillEllipse(in: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2))
            ctx.restoreGState()
            return
        }

        // Pinhole-free, overlap-free Highlighter rendering using a CG transparency layer:
        // Drawing each short segment with opaque round caps inside a transparency layer guarantees
        // zero self-intersection pinholes AND uniform translucency with multiply blend.
        if stroke.penType == .HIGHLIGHTER {
            ctx.setBlendMode(.multiply)
            ctx.setAlpha(alpha)
            ctx.beginTransparencyLayer(auxiliaryInfo: nil)
            ctx.setStrokeColor(baseColor.cgColor)
            ctx.setFillColor(baseColor.cgColor)
            ctx.setLineWidth(CGFloat(stroke.baseWidth))
            ctx.setLineCap(.round)
            ctx.setLineJoin(.round)

            if stroke.points.count == 1 {
                let p = stroke.points[0]
                let r = max(1.0, stroke.baseWidth * 0.5)
                ctx.fillEllipse(in: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2))
            } else {
                // Draw each segment individually as a convex capsule (guaranteed 0 pinholes)
                for i in 1..<stroke.points.count {
                    let p0 = stroke.points[i - 1]
                    let p1 = stroke.points[i]
                    ctx.move(to: CGPoint(x: p0.x, y: p0.y))
                    ctx.addLine(to: CGPoint(x: p1.x, y: p1.y))
                    ctx.strokePath()
                }
            }
            ctx.endTransparencyLayer()
            ctx.restoreGState()
            return
        }

        // Detect if stroke actually has varying widths (pressure or calligraphy taper)
        let hasVaryingWidth: Bool = {
            if stroke.lineStyle != .SOLID || stroke.isShape || stroke.isStraightLine { return false }
            if stroke.penType == .FOUNTAIN || stroke.penType == .BRUSH || stroke.penType == .PENCIL { return true }
            guard let w0 = stroke.points.first?.width else { return false }
            return stroke.points.contains { abs($0.width - w0) > 0.08 }
        }()

        // Uniform-width fast path for dashed/dotted/uniform ballpoint/snapped shapes
        if !hasVaryingWidth {
            ctx.setLineWidth(CGFloat(stroke.baseWidth))
            ctx.move(to: CGPoint(x: stroke.points[0].x, y: stroke.points[0].y))
            for i in 1..<stroke.points.count {
                let prev = stroke.points[i - 1]
                let curr = stroke.points[i]
                let mid = CGPoint(x: (prev.x + curr.x) * 0.5, y: (prev.y + curr.y) * 0.5)
                ctx.addQuadCurve(to: mid, control: CGPoint(x: prev.x, y: prev.y))
            }
            if let last = stroke.points.last {
                ctx.addLine(to: CGPoint(x: last.x, y: last.y))
            }
            ctx.strokePath()
        } else {
            // Smooth variable-width ribbon outline fill (zero stepping on flicks/harai & pressure transitions!)
            drawSmoothVariableWidthRibbon(in: ctx, points: stroke.points)
        }

        ctx.restoreGState()
    }

    private static func drawSmoothVariableWidthRibbon(in ctx: CGContext, points: [StrokePoint]) {
        guard points.count >= 2 else { return }

        // 1. Subdivide long segments (e.g. fast flick/harai tails) & smoothly interpolate width
        var dense: [(x: CGFloat, y: CGFloat, r: CGFloat)] = []
        dense.reserveCapacity(points.count * 2)
        for i in 0..<points.count {
            let p = points[i]
            let r = CGFloat(max(0.16, p.width * 0.5))
            if i == 0 {
                dense.append((CGFloat(p.x), CGFloat(p.y), r))
            } else {
                let prev = dense[dense.count - 1]
                let dx = CGFloat(p.x) - prev.x
                let dy = CGFloat(p.y) - prev.y
                let dist = hypot(dx, dy)
                if dist < 0.2 {
                    // Update radius if stationary
                    dense[dense.count - 1].r = max(prev.r, r)
                    continue
                }
                let steps = max(1, min(12, Int(ceil(dist / 2.0))))
                if steps == 1 {
                    dense.append((CGFloat(p.x), CGFloat(p.y), r))
                } else {
                    for s in 1...steps {
                        let t = CGFloat(s) / CGFloat(steps)
                        // Smoothstep width interpolation eliminates any stair-stepping
                        let st = t * t * (3.0 - 2.0 * t)
                        dense.append((
                            prev.x + dx * t,
                            prev.y + dy * t,
                            prev.r + (r - prev.r) * st
                        ))
                    }
                }
            }
        }

        guard dense.count >= 2 else {
            let p = dense[0]
            ctx.fillEllipse(in: CGRect(x: p.x - p.r, y: p.y - p.r, width: p.r * 2, height: p.r * 2))
            return
        }

        // 2. Build left & right smooth offset edges along smoothed tangents
        let n = dense.count
        var leftPts: [CGPoint] = []
        var rightPts: [CGPoint] = []
        leftPts.reserveCapacity(n)
        rightPts.reserveCapacity(n)

        var lastNx: CGFloat = 0
        var lastNy: CGFloat = 1

        for i in 0..<n {
            let pPrev = dense[max(0, i - 1)]
            let pNext = dense[min(n - 1, i + 1)]
            let tx = pNext.x - pPrev.x
            let ty = pNext.y - pPrev.y
            let len = hypot(tx, ty)
            let nx: CGFloat
            let ny: CGFloat
            if len > 0.001 {
                nx = -ty / len
                ny = tx / len
                lastNx = nx
                lastNy = ny
            } else {
                nx = lastNx
                ny = lastNy
            }
            let c = dense[i]
            leftPts.append(CGPoint(x: c.x + nx * c.r, y: c.y + ny * c.r))
            rightPts.append(CGPoint(x: c.x - nx * c.r, y: c.y - ny * c.r))
        }

        // 3. Construct closed smooth polygon ribbon with rounded start/end caps
        let path = CGMutablePath()
        let firstC = dense[0]
        let startAngleR = atan2(rightPts[0].y - firstC.y, rightPts[0].x - firstC.x)
        let startAngleL = atan2(leftPts[0].y - firstC.y, leftPts[0].x - firstC.x)
        path.addArc(center: CGPoint(x: firstC.x, y: firstC.y), radius: firstC.r, startAngle: startAngleR, endAngle: startAngleL, clockwise: false)

        // Left outline forward (quadratic midpoint smoothing)
        for i in 1..<n {
            let prev = leftPts[i - 1]
            let curr = leftPts[i]
            let mid = CGPoint(x: (prev.x + curr.x) * 0.5, y: (prev.y + curr.y) * 0.5)
            path.addQuadCurve(to: mid, control: prev)
        }
        path.addLine(to: leftPts[n - 1])

        // End round cap (razor-smooth fine tip on harai, natural round stop on tome)
        let lastC = dense[n - 1]
        let endAngleL = atan2(leftPts[n - 1].y - lastC.y, leftPts[n - 1].x - lastC.x)
        let endAngleR = atan2(rightPts[n - 1].y - lastC.y, rightPts[n - 1].x - lastC.x)
        path.addArc(center: CGPoint(x: lastC.x, y: lastC.y), radius: lastC.r, startAngle: endAngleL, endAngle: endAngleR, clockwise: false)

        // Right outline backward (quadratic midpoint smoothing)
        for i in stride(from: n - 2, through: 0, by: -1) {
            let prev = rightPts[i + 1]
            let curr = rightPts[i]
            let mid = CGPoint(x: (prev.x + curr.x) * 0.5, y: (prev.y + curr.y) * 0.5)
            path.addQuadCurve(to: mid, control: prev)
        }
        path.addLine(to: rightPts[0])
        path.closeSubpath()

        ctx.addPath(path)
        ctx.fillPath(using: .winding)
    }

    static func drawPastedImage(in ctx: CGContext, item: PastedImage, image: UIImage?) {
        guard let img = image, let cgImg = img.cgImage else { return }
        ctx.saveGState()
        let rect = item.bounds.cgRect
        if item.rotationDeg != 0 {
            ctx.translateBy(x: rect.midX, y: rect.midY)
            ctx.rotate(by: CGFloat(item.rotationDeg * .pi / 180.0))
            ctx.translateBy(x: -rect.midX, y: -rect.midY)
        }
        let cropRect = CGRect(
            x: CGFloat(item.cropLeft) * CGFloat(cgImg.width),
            y: CGFloat(item.cropTop) * CGFloat(cgImg.height),
            width: CGFloat(max(0.05, item.cropRight - item.cropLeft)) * CGFloat(cgImg.width),
            height: CGFloat(max(0.05, item.cropBottom - item.cropTop)) * CGFloat(cgImg.height)
        )
        let cropped = cgImg.cropping(to: cropRect) ?? cgImg
        let uiCropped = UIImage(cgImage: cropped)
        UIGraphicsPushContext(ctx)
        uiCropped.draw(in: rect)
        UIGraphicsPopContext()
        ctx.restoreGState()
    }

    private static func formatListText(_ raw: String, listStyle: String) -> String {
        guard listStyle != "NONE" else { return raw }
        let lines = raw.components(separatedBy: "\n")
        return lines.enumerated().map { idx, line in
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty { return line }
            switch listStyle {
            case "BULLET":
                return trimmed.hasPrefix("• ") || trimmed.hasPrefix("・") ? line : "• \(line)"
            case "NUMBERED":
                let prefix = "\(idx + 1). "
                return trimmed.hasPrefix(prefix) ? line : "\(prefix)\(line)"
            case "CHECKLIST":
                return trimmed.hasPrefix("☐ ") || trimmed.hasPrefix("☑ ") ? line : "☐ \(line)"
            default:
                return line
            }
        }.joined(separator: "\n")
    }

    static func makeUIFont(family: String, sizePt: Double, isBold: Bool, isItalic: Bool) -> UIFont {
        let sz = CGFloat(max(6, min(96, sizePt)))
        let weight: UIFont.Weight = isBold ? .bold : .regular
        let design: UIFontDescriptor.SystemDesign
        switch family {
        case "SERIF": design = .serif
        case "ROUNDED": design = .rounded
        case "MONOSPACE": design = .monospaced
        default: design = .default
        }
        let baseFont = UIFont.systemFont(ofSize: sz, weight: weight)
        var desc = baseFont.fontDescriptor.withDesign(design) ?? baseFont.fontDescriptor
        var traits = desc.symbolicTraits
        if isBold { traits.insert(.traitBold) }
        if isItalic { traits.insert(.traitItalic) }
        if let styled = desc.withSymbolicTraits(traits) { desc = styled }
        return UIFont(descriptor: desc, size: sz)
    }

    static func buildAttributedString(for item: TextBoxItem, includeListPrefixes: Bool, fontScale: CGFloat = 1.0) -> NSMutableAttributedString {
        let scale = max(0.35, min(6.0, Double(fontScale)))
        let font = makeUIFont(family: item.fontFamily, sizePt: item.fontSizePt * scale, isBold: item.isBold, isItalic: item.isItalic)
        let color = item.linkUrl != nil ? UIColor.systemBlue : item.colorArgb.uiColor
        let para = NSMutableParagraphStyle()
        switch item.textAlign {
        case "CENTER": para.alignment = .center
        case "RIGHT": para.alignment = .right
        default: para.alignment = .left
        }
        var baseAttrs: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: color,
            .paragraphStyle: para
        ]
        if item.linkUrl != nil || item.isUnderline {
            baseAttrs[.underlineStyle] = NSUnderlineStyle.single.rawValue
        }

        let rawLines = item.text.components(separatedBy: "\n")
        let prefixes: [String] = rawLines.enumerated().map { idx, line in
            guard includeListPrefixes && item.listStyle != "NONE" else { return "" }
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty { return "" }
            switch item.listStyle {
            case "BULLET":
                return (trimmed.hasPrefix("• ") || trimmed.hasPrefix("・")) ? "" : "• "
            case "NUMBERED":
                let prefix = "\(idx + 1). "
                return trimmed.hasPrefix(prefix) ? "" : prefix
            case "CHECKLIST":
                return (trimmed.hasPrefix("☐ ") || trimmed.hasPrefix("☑ ")) ? "" : "☐ "
            default:
                return ""
            }
        }
        let displayText = zip(prefixes, rawLines).map { $0 + $1 }.joined(separator: "\n")
        let attr = NSMutableAttributedString(string: displayText, attributes: baseAttrs)

        let rawUtf16Len = (item.text as NSString).length
        let dispUtf16Len = (displayText as NSString).length
        if !item.spans.isEmpty && rawUtf16Len > 0 {
            var rawToDisp = [Int](repeating: 0, count: rawUtf16Len + 1)
            var rIdx = 0
            var dIdx = 0
            for (lineIdx, line) in rawLines.enumerated() {
                dIdx += (prefixes[lineIdx] as NSString).length
                let lineLen = (line as NSString).length
                for _ in 0..<lineLen {
                    if rIdx <= rawUtf16Len { rawToDisp[rIdx] = dIdx }
                    rIdx += 1
                    dIdx += 1
                }
                if rIdx <= rawUtf16Len { rawToDisp[rIdx] = dIdx }
                if lineIdx < rawLines.count - 1 {
                    rIdx += 1
                    dIdx += 1
                }
            }
            for sp in item.spans {
                let rs = max(0, min(rawUtf16Len, sp.start))
                let re = max(0, min(rawUtf16Len, sp.end))
                guard re > rs else { continue }
                let ds = max(0, min(dispUtf16Len, rawToDisp[rs]))
                let de = max(0, min(dispUtf16Len, rawToDisp[re]))
                guard de > ds else { continue }
                let range = NSRange(location: ds, length: de - ds)
                if sp.fontFamily != nil || sp.fontSizePt != nil || sp.isBold != nil || sp.isItalic != nil {
                    let spFont = makeUIFont(
                        family: sp.fontFamily ?? item.fontFamily,
                        sizePt: (sp.fontSizePt ?? item.fontSizePt) * scale,
                        isBold: sp.isBold ?? item.isBold,
                        isItalic: sp.isItalic ?? item.isItalic
                    )
                    attr.addAttribute(.font, value: spFont, range: range)
                }
                if let c = sp.colorArgb, item.linkUrl == nil {
                    attr.addAttribute(.foregroundColor, value: c.uiColor, range: range)
                }
                if let ul = sp.isUnderline {
                    if ul || item.linkUrl != nil {
                        attr.addAttribute(.underlineStyle, value: NSUnderlineStyle.single.rawValue, range: range)
                    } else {
                        attr.removeAttribute(.underlineStyle, range: range)
                    }
                }
            }
        }
        return attr
    }

    static func drawTextBox(in ctx: CGContext, item: TextBoxItem) {
        UIGraphicsPushContext(ctx)
        let attr = buildAttributedString(for: item, includeListPrefixes: true)
        if item.isVertical {
            let charStep = CGFloat(item.fontSizePt * 1.15)
            let colStep = CGFloat(item.fontSizePt * 1.45)
            var colX = CGFloat(item.x + item.width) - colStep
            var curY = CGFloat(item.y)
            let displayText = attr.string
            let nsStr = displayText as NSString
            var idx = 0
            while idx < nsStr.length {
                let rng = nsStr.rangeOfComposedCharacterSequence(at: idx)
                let ch = nsStr.substring(with: rng)
                if ch == "\n" {
                    colX -= colStep
                    curY = CGFloat(item.y)
                    idx = rng.location + rng.length
                    continue
                }
                let sub = attr.attributedSubstring(from: rng)
                sub.draw(at: CGPoint(x: colX, y: curY))
                curY += charStep
                if curY + charStep > CGFloat(item.y + item.height) {
                    colX -= colStep
                    curY = CGFloat(item.y)
                }
                idx = rng.location + rng.length
            }
        } else {
            attr.draw(in: item.bounds.cgRect)
        }
        UIGraphicsPopContext()
    }
}
