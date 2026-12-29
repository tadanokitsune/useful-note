import Foundation
import UIKit
import PDFKit
import Compression

final class NotebookRepository {
    static let shared = NotebookRepository()
    private let fm = FileManager.default
    private let encoder: JSONEncoder = {
        let e = JSONEncoder()
        return e
    }()
    private let decoder = JSONDecoder()
    private var pdfCache: [String: PDFDocument] = [:]
    private var imgCache: [String: UIImage] = [:]

    var rootDir: URL {
        let docs = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let dir = docs.appendingPathComponent("UfulNote", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    var notebooksDir: URL {
        let dir = rootDir.appendingPathComponent("notebooks", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    func notebookDir(_ id: String) -> URL {
        let dir = notebooksDir.appendingPathComponent(id, isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    func assetsDir(_ id: String) -> URL {
        let dir = notebookDir(id).appendingPathComponent("assets", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    func listNotebooks() -> [Notebook] {
        guard let dirs = try? fm.contentsOfDirectory(at: notebooksDir, includingPropertiesForKeys: nil) else { return [] }
        var out: [Notebook] = []
        for d in dirs {
            let f = d.appendingPathComponent("notebook.json")
            guard let data = try? Data(contentsOf: f),
                  let nb = try? decoder.decode(Notebook.self, from: data) else { continue }
            out.append(nb)
        }
        return out.sorted {
            if $0.isPinned != $1.isPinned { return $0.isPinned }
            return $0.updatedAt > $1.updatedAt
        }
    }

    func saveNotebook(_ nb: Notebook) {
        let dir = notebookDir(nb.id)
        let f = dir.appendingPathComponent("notebook.json")
        if let data = try? encoder.encode(nb) {
            try? data.write(to: f, options: .atomic)
        }
    }

    func deleteNotebook(_ id: String) {
        let dir = notebooksDir.appendingPathComponent(id, isDirectory: true)
        try? fm.removeItem(at: dir)
    }

    func loadPreferences() -> AppPreferences {
        let f = rootDir.appendingPathComponent("preferences.json")
        guard let data = try? Data(contentsOf: f),
              let prefs = try? decoder.decode(AppPreferences.self, from: data) else {
            return AppPreferences()
        }
        return prefs
    }

    func savePreferences(_ prefs: AppPreferences) {
        let f = rootDir.appendingPathComponent("preferences.json")
        if let data = try? encoder.encode(prefs) {
            try? data.write(to: f, options: .atomic)
        }
    }

    func saveImage(_ image: UIImage, notebookId: String) -> String? {
        let name = "img_\(UUID().uuidString.prefix(12)).png"
        let url = assetsDir(notebookId).appendingPathComponent(name)
        guard let data = image.pngData() else { return nil }
        do {
            try data.write(to: url, options: .atomic)
            imgCache["\(notebookId)/\(name)"] = image
            return name
        } catch {
            return nil
        }
    }

    func loadImage(notebookId: String, fileName: String) -> UIImage? {
        let key = "\(notebookId)/\(fileName)"
        if let cached = imgCache[key] { return cached }
        let url = assetsDir(notebookId).appendingPathComponent(fileName)
        guard let img = UIImage(contentsOfFile: url.path) else { return nil }
        imgCache[key] = img
        return img
    }

    func loadPdfDocument(notebookId: String, fileName: String) -> PDFDocument? {
        let key = "\(notebookId)/\(fileName)"
        if let cached = pdfCache[key] { return cached }
        let url = notebookDir(notebookId).appendingPathComponent(fileName)
        guard let doc = PDFDocument(url: url) else { return nil }
        pdfCache[key] = doc
        return doc
    }

    func loadPdfPage(notebookId: String, page: PageData) -> PDFPage? {
        guard let fname = page.pdfFileName, let idx = page.pdfPageIndex,
              let doc = loadPdfDocument(notebookId: notebookId, fileName: fname),
              idx >= 0 && idx < doc.pageCount else { return nil }
        return doc.page(at: idx)
    }

    // MARK: - Import PDF / Image

    func importFile(url: URL, folderName: String) -> Notebook? {
        let accessing = url.startAccessingSecurityScopedResource()
        defer { if accessing { url.stopAccessingSecurityScopedResource() } }

        let ext = url.pathExtension.lowercased()
        let baseTitle = url.deletingPathExtension().lastPathComponent
        let nbId = UUID().uuidString

        if ext == "pdf" {
            let destName = "source.pdf"
            let destUrl = notebookDir(nbId).appendingPathComponent(destName)
            do {
                if fm.fileExists(atPath: destUrl.path) { try fm.removeItem(at: destUrl) }
                try fm.copyItem(at: url, to: destUrl)
            } catch {
                return nil
            }
            guard let doc = PDFDocument(url: destUrl), doc.pageCount > 0 else { return nil }
            pdfCache["\(nbId)/\(destName)"] = doc
            var pages: [PageData] = []
            for i in 0..<doc.pageCount {
                guard let p = doc.page(at: i) else { continue }
                let box = p.bounds(for: .mediaBox)
                pages.append(PageData(
                    widthPt: Double(box.width),
                    heightPt: Double(box.height),
                    template: .BLANK,
                    backgroundColor: .WHITE,
                    pdfFileName: destName,
                    pdfPageIndex: i,
                    recognizedText: p.string ?? ""
                ))
            }
            let nb = Notebook(
                id: nbId,
                title: baseTitle.isEmpty ? "PDFノート" : baseTitle,
                defaultPaperSize: .A4,
                defaultOrientation: (pages.first?.widthPt ?? 0) > (pages.first?.heightPt ?? 1) ? .LANDSCAPE : .PORTRAIT,
                defaultTemplate: .BLANK,
                defaultBackgroundColor: .WHITE,
                isPdfNotebook: true,
                folderName: folderName,
                pages: pages
            )
            saveNotebook(nb)
            return nb
        }

        if ["png", "jpg", "jpeg", "heic", "webp"].contains(ext),
           let data = try? Data(contentsOf: url),
           let img = UIImage(data: data) {
            let isLandscape = img.size.width > img.size.height
            let w: Double = isLandscape ? 842 : 595
            let h: Double = isLandscape ? 595 : 842
            guard let savedName = saveImage(img, notebookId: nbId) else { return nil }
            let scale = min((w - 40) / max(1, Double(img.size.width)), (h - 40) / max(1, Double(img.size.height)))
            let iw = Double(img.size.width) * scale
            let ih = Double(img.size.height) * scale
            let item = PastedImage(fileName: savedName, x: (w - iw) * 0.5, y: (h - ih) * 0.5, width: iw, height: ih)
            let page = PageData(widthPt: w, heightPt: h, template: .BLANK, backgroundColor: .WHITE, images: [item])
            let nb = Notebook(
                id: nbId,
                title: baseTitle.isEmpty ? "画像ノート" : baseTitle,
                defaultPaperSize: .A4,
                defaultOrientation: isLandscape ? .LANDSCAPE : .PORTRAIT,
                defaultTemplate: .BLANK,
                folderName: folderName,
                pages: [page]
            )
            saveNotebook(nb)
            return nb
        }

        if ext == "docx" || ext == "pptx" {
            let destName = "source.pdf"
            let destUrl = notebookDir(nbId).appendingPathComponent(destName)
            guard let pdfData = renderOfficeDocumentToPdf(url: url, ext: ext) else { return nil }
            do {
                try pdfData.write(to: destUrl)
            } catch {
                return nil
            }
            guard let doc = PDFDocument(url: destUrl), doc.pageCount > 0 else { return nil }
            pdfCache["\(nbId)/\(destName)"] = doc
            var pages: [PageData] = []
            for i in 0..<doc.pageCount {
                guard let p = doc.page(at: i) else { continue }
                let box = p.bounds(for: .mediaBox)
                pages.append(PageData(
                    widthPt: Double(box.width),
                    heightPt: Double(box.height),
                    template: .BLANK,
                    backgroundColor: .WHITE,
                    pdfFileName: destName,
                    pdfPageIndex: i,
                    recognizedText: p.string ?? ""
                ))
            }
            let nb = Notebook(
                id: nbId,
                title: baseTitle.isEmpty ? (ext == "pptx" ? "スライドノート" : "ドキュメントノート") : baseTitle,
                defaultPaperSize: .A4,
                defaultOrientation: ext == "pptx" ? .LANDSCAPE : .PORTRAIT,
                defaultTemplate: .BLANK,
                defaultBackgroundColor: .WHITE,
                isPdfNotebook: true,
                folderName: folderName,
                pages: pages
            )
            saveNotebook(nb)
            return nb
        }

        return nil
    }

    // MARK: - Native DOCX / PPTX (OOXML ZIP) -> Vector PDF Renderer

    private func renderOfficeDocumentToPdf(url: URL, ext: String) -> Data? {
        guard let zipData = try? Data(contentsOf: url) else { return nil }
        let entries = extractZipEntries(from: zipData)
        guard !entries.isEmpty else { return nil }

        if ext == "pptx" {
            let slideKeys = entries.keys
                .filter { $0.hasPrefix("ppt/slides/slide") && $0.hasSuffix(".xml") }
                .sorted { a, b in
                    let na = Int(a.replacingOccurrences(of: "ppt/slides/slide", with: "").replacingOccurrences(of: ".xml", with: "")) ?? 0
                    let nb = Int(b.replacingOccurrences(of: "ppt/slides/slide", with: "").replacingOccurrences(of: ".xml", with: "")) ?? 0
                    return na < nb
                }
            guard !slideKeys.isEmpty else { return nil }
            let pageRect = CGRect(x: 0, y: 0, width: 842, height: 595)
            let renderer = UIGraphicsPDFRenderer(bounds: pageRect)
            return renderer.pdfData { ctx in
                for (idx, key) in slideKeys.enumerated() {
                    ctx.beginPage()
                    UIColor.white.setFill()
                    UIRectFill(pageRect)
                    let xmlStr = String(data: entries[key] ?? Data(), encoding: .utf8) ?? ""
                    let paragraphs = extractXmlTextParagraphs(xml: xmlStr, tag: "a:p", textTag: "a:t")
                    let headerAttrs: [NSAttributedString.Key: Any] = [
                        .font: UIFont.boldSystemFont(ofSize: 11),
                        .foregroundColor: UIColor.secondaryLabel
                    ]
                    "Slide \(idx + 1)".draw(at: CGPoint(x: 42, y: 24), withAttributes: headerAttrs)
                    var curY: CGFloat = 56
                    for (pIdx, para) in paragraphs.enumerated() {
                        let isTitle = pIdx == 0
                        let font = isTitle ? UIFont.boldSystemFont(ofSize: 22) : UIFont.systemFont(ofSize: 15)
                        let attrs: [NSAttributedString.Key: Any] = [
                            .font: font,
                            .foregroundColor: UIColor.label
                        ]
                        let drawRect = CGRect(x: 48, y: curY, width: pageRect.width - 96, height: pageRect.height - curY - 32)
                        let measured = (para as NSString).boundingRect(
                            with: CGSize(width: drawRect.width, height: .greatestFiniteMagnitude),
                            options: [.usesLineFragmentOrigin, .usesFontLeading],
                            attributes: attrs,
                            context: nil
                        )
                        if curY + measured.height > pageRect.height - 28 { break }
                        (para as NSString).draw(in: CGRect(x: 48, y: curY, width: drawRect.width, height: measured.height + 4), withAttributes: attrs)
                        curY += measured.height + (isTitle ? 18 : 10)
                    }
                }
            }
        } else {
            // DOCX
            guard let docData = entries["word/document.xml"],
                  let xmlStr = String(data: docData, encoding: .utf8) else { return nil }
            let paragraphs = extractXmlTextParagraphs(xml: xmlStr, tag: "w:p", textTag: "w:t")
            let pageRect = CGRect(x: 0, y: 0, width: 595, height: 842)
            let marginX: CGFloat = 46
            let marginY: CGFloat = 48
            let contentW = pageRect.width - marginX * 2
            let renderer = UIGraphicsPDFRenderer(bounds: pageRect)
            return renderer.pdfData { ctx in
                ctx.beginPage()
                UIColor.white.setFill()
                UIRectFill(pageRect)
                var curY = marginY
                let bodyAttrs: [NSAttributedString.Key: Any] = [
                    .font: UIFont.systemFont(ofSize: 12.5),
                    .foregroundColor: UIColor.black
                ]
                for para in paragraphs {
                    if para.isEmpty {
                        curY += 10
                        continue
                    }
                    let measured = (para as NSString).boundingRect(
                        with: CGSize(width: contentW, height: .greatestFiniteMagnitude),
                        options: [.usesLineFragmentOrigin, .usesFontLeading],
                        attributes: bodyAttrs,
                        context: nil
                    )
                    if curY + measured.height > pageRect.height - marginY {
                        ctx.beginPage()
                        UIColor.white.setFill()
                        UIRectFill(pageRect)
                        curY = marginY
                    }
                    (para as NSString).draw(in: CGRect(x: marginX, y: curY, width: contentW, height: measured.height + 4), withAttributes: bodyAttrs)
                    curY += measured.height + 8
                }
            }
        }
    }

    private func extractXmlTextParagraphs(xml: String, tag: String, textTag: String) -> [String] {
        var result: [String] = []
        let paraParts = xml.components(separatedBy: "</\(tag)>")
        for part in paraParts {
            var line = ""
            var searchStart = part.startIndex
            while let openRange = part.range(of: "<\(textTag)", range: searchStart..<part.endIndex),
                  let gtRange = part.range(of: ">", range: openRange.upperBound..<part.endIndex),
                  let closeRange = part.range(of: "</\(textTag)>", range: gtRange.upperBound..<part.endIndex) {
                let token = String(part[gtRange.upperBound..<closeRange.lowerBound])
                line += token
                searchStart = closeRange.upperBound
            }
            let decoded = line
                .replacingOccurrences(of: "&amp;", with: "&")
                .replacingOccurrences(of: "&lt;", with: "<")
                .replacingOccurrences(of: "&gt;", with: ">")
                .replacingOccurrences(of: "&quot;", with: "\"")
                .replacingOccurrences(of: "&apos;", with: "'")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !decoded.isEmpty {
                result.append(decoded)
            }
        }
        return result
    }

    /// Minimal native ZIP reader (Central Directory + Store/Deflate via Apple Compression framework).
    private func extractZipEntries(from data: Data) -> [String: Data] {
        var out: [String: Data] = [:]
        let bytes = [UInt8](data)
        let count = bytes.count
        guard count >= 22 else { return out }

        func u16(_ offset: Int) -> Int {
            Int(bytes[offset]) | (Int(bytes[offset + 1]) << 8)
        }
        func u32(_ offset: Int) -> Int {
            Int(bytes[offset]) | (Int(bytes[offset + 1]) << 8) | (Int(bytes[offset + 2]) << 16) | (Int(bytes[offset + 3]) << 24)
        }

        // Locate End of Central Directory (PK\x05\x06)
        var eocdOffset = -1
        let searchMin = max(0, count - 65557)
        var i = count - 22
        while i >= searchMin {
            if bytes[i] == 0x50 && bytes[i + 1] == 0x4B && bytes[i + 2] == 0x05 && bytes[i + 3] == 0x06 {
                eocdOffset = i
                break
            }
            i -= 1
        }
        guard eocdOffset >= 0 else { return out }

        let cdOffset = u32(eocdOffset + 16)
        let cdCount = u16(eocdOffset + 10)
        var pos = cdOffset
        for _ in 0..<cdCount {
            guard pos + 46 <= count,
                  bytes[pos] == 0x50 && bytes[pos + 1] == 0x4B && bytes[pos + 2] == 0x01 && bytes[pos + 3] == 0x02 else {
                break
            }
            let method = u16(pos + 10)
            let compSize = u32(pos + 20)
            let uncompSize = u32(pos + 24)
            let nameLen = u16(pos + 28)
            let extraLen = u16(pos + 30)
            let commentLen = u16(pos + 32)
            let localHeaderOffset = u32(pos + 42)
            let nameStart = pos + 46
            guard nameStart + nameLen <= count else { break }
            let name = String(bytes: bytes[nameStart..<(nameStart + nameLen)], encoding: .utf8) ?? ""
            pos = nameStart + nameLen + extraLen + commentLen

            if !(name == "word/document.xml" || (name.hasPrefix("ppt/slides/slide") && name.hasSuffix(".xml"))) {
                continue
            }
            guard localHeaderOffset + 30 <= count else { continue }
            let lhNameLen = u16(localHeaderOffset + 26)
            let lhExtraLen = u16(localHeaderOffset + 28)
            let dataStart = localHeaderOffset + 30 + lhNameLen + lhExtraLen
            guard dataStart + compSize <= count else { continue }

            if method == 0 {
                out[name] = Data(bytes[dataStart..<(dataStart + compSize)])
            } else if method == 8 && uncompSize > 0 && uncompSize < 50_000_000 {
                var dst = [UInt8](repeating: 0, count: uncompSize)
                let decodedSize = bytes.withUnsafeBufferPointer { srcBuf -> Int in
                    guard let base = srcBuf.baseAddress else { return 0 }
                    return compression_decode_buffer(&dst, uncompSize, base.advanced(by: dataStart), compSize, nil, COMPRESSION_ZLIB)
                }
                if decodedSize > 0 {
                    out[name] = Data(dst.prefix(decodedSize))
                }
            }
        }
        return out
    }

    // MARK: - Export PDF, High-Res PNG/JPEG & ZIP

    private func preparedPage(_ page: PageData, includeAnnotations: Bool) -> PageData {
        if includeAnnotations { return page }
        var p = page
        p.strokes = []
        p.images = []
        p.textBoxes = []
        p.maskTapes = []
        return p
    }

    func exportNotebookAsPdf(
        _ nb: Notebook,
        pageIndices: [Int]? = nil,
        includePaperBackground: Bool = true,
        includeAnnotations: Bool = true,
        customFileName: String? = nil,
        flattened: Bool = true,
        includeSearchableOcr: Bool = true
    ) -> URL? {
        let indices = pageIndices ?? Array(0..<nb.pages.count)
        guard !indices.isEmpty else { return nil }
        let rawName = (customFileName?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap { $0.isEmpty ? nil : $0 } ?? nb.title
        let safeTitle = rawName.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: ":", with: "_")
        let finalName = safeTitle.lowercased().hasSuffix(".pdf") ? safeTitle : "\(safeTitle).pdf"
        let outUrl = fm.temporaryDirectory.appendingPathComponent(finalName)
        let first = nb.pages[indices[0]]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: first.widthPt, height: first.heightPt))
        do {
            try renderer.writePDF(to: outUrl) { pdfCtx in
                for idx in indices where idx >= 0 && idx < nb.pages.count {
                    let page = preparedPage(nb.pages[idx], includeAnnotations: includeAnnotations)
                    let pageRect = CGRect(x: 0, y: 0, width: page.widthPt, height: page.heightPt)
                    pdfCtx.beginPage(withBounds: pageRect, pageInfo: [:])
                    if flattened {
                        if let flatImg = self.renderPageImage(
                            nb,
                            pageIndex: idx,
                            scale: 2.5,
                            includePaperBackground: includePaperBackground,
                            includeAnnotations: includeAnnotations
                        ) {
                            flatImg.draw(in: pageRect)
                        }
                    } else {
                        let pdfPage = self.loadPdfPage(notebookId: nb.id, page: page)
                        PageRenderer.drawPage(
                            in: pdfCtx.cgContext,
                            page: page,
                            pdfPage: pdfPage,
                            imageProvider: { self.loadImage(notebookId: nb.id, fileName: $0) },
                            includePaperBackground: includePaperBackground,
                            includeMaskTapes: false
                        )
                    }

                    // Embed invisible searchable OCR / text layer when enabled
                    if includeSearchableOcr && includeAnnotations {
                        var searchableParts: [String] = []
                        let ocr = nb.pages[idx].recognizedText.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !ocr.isEmpty { searchableParts.append(ocr) }
                        let tbTexts = nb.pages[idx].textBoxes.map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
                        if !tbTexts.isEmpty { searchableParts.append(tbTexts.joined(separator: "\n")) }
                        let combined = searchableParts.joined(separator: "\n")
                        if !combined.isEmpty {
                            let attrs: [NSAttributedString.Key: Any] = [
                                .font: UIFont.systemFont(ofSize: 9),
                                .foregroundColor: UIColor.clear
                            ]
                            (combined as NSString).draw(
                                in: pageRect.insetBy(dx: 12, dy: 12),
                                withAttributes: attrs
                            )
                        }
                    }
                }
            }
            return outUrl
        } catch {
            return nil
        }
    }

    func printNotebook(
        _ nb: Notebook,
        pageIndices: [Int]? = nil,
        includePaperBackground: Bool = true,
        includeAnnotations: Bool = true,
        customFileName: String? = nil
    ) -> Bool {
        guard let pdfUrl = exportNotebookAsPdf(
            nb,
            pageIndices: pageIndices,
            includePaperBackground: includePaperBackground,
            includeAnnotations: includeAnnotations,
            customFileName: customFileName,
            flattened: false,
            includeSearchableOcr: false
        ), let pdfData = try? Data(contentsOf: pdfUrl) else { return false }
        guard UIPrintInteractionController.canPrint(pdfData) else { return false }
        let pc = UIPrintInteractionController.shared
        let info = UIPrintInfo(dictionary: nil)
        info.outputType = .general
        info.jobName = customFileName?.isEmpty == false ? customFileName! : nb.title
        pc.printInfo = info
        pc.printingItem = pdfData
        pc.present(animated: true, completionHandler: nil)
        return true
    }

    func renderPageImage(
        _ nb: Notebook,
        pageIndex: Int,
        scale: CGFloat = 2.5,
        includePaperBackground: Bool = true,
        includeAnnotations: Bool = true
    ) -> UIImage? {
        guard pageIndex >= 0 && pageIndex < nb.pages.count else { return nil }
        let page = preparedPage(nb.pages[pageIndex], includeAnnotations: includeAnnotations)
        let size = CGSize(width: page.widthPt * Double(scale), height: page.heightPt * Double(scale))
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1.0
        let renderer = UIGraphicsImageRenderer(size: size, format: fmt)
        return renderer.image { ctx in
            ctx.cgContext.scaleBy(x: scale, y: scale)
            let pdfPage = self.loadPdfPage(notebookId: nb.id, page: page)
            PageRenderer.drawPage(
                in: ctx.cgContext,
                page: page,
                pdfPage: pdfPage,
                imageProvider: { self.loadImage(notebookId: nb.id, fileName: $0) },
                includePaperBackground: includePaperBackground,
                includeMaskTapes: true
            )
        }
    }

    func exportPagesAsImages(
        _ nb: Notebook,
        pageIndices: [Int]? = nil,
        asJpeg: Bool,
        packAsZip: Bool,
        scale: CGFloat = 2.5,
        includePaperBackground: Bool = true,
        includeAnnotations: Bool = true,
        customFileName: String? = nil
    ) -> [URL] {
        let indices = pageIndices ?? Array(0..<nb.pages.count)
        let rawName = (customFileName?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap { $0.isEmpty ? nil : $0 } ?? nb.title
        let safeTitle = rawName.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: ":", with: "_")
        let ext = asJpeg ? "jpg" : "png"
        var entries: [(name: String, data: Data)] = []
        var urls: [URL] = []

        for idx in indices where idx >= 0 && idx < nb.pages.count {
            guard let img = renderPageImage(
                nb,
                pageIndex: idx,
                scale: scale,
                includePaperBackground: includePaperBackground || asJpeg,
                includeAnnotations: includeAnnotations
            ) else { continue }
            let data = asJpeg ? img.jpegData(compressionQuality: 0.92) : img.pngData()
            guard let d = data else { continue }
            let name = indices.count == 1 ? "\(safeTitle).\(ext)" : String(format: "%@_P%02d.%@", safeTitle, idx + 1, ext)
            entries.append((name, d))
            if !packAsZip {
                let url = fm.temporaryDirectory.appendingPathComponent(name)
                try? d.write(to: url)
                urls.append(url)
            }
        }

        if packAsZip && !entries.isEmpty {
            let zipData = SimpleZipArchive.createZip(files: entries)
            let zipUrl = fm.temporaryDirectory.appendingPathComponent("\(safeTitle)_images.zip")
            try? zipData.write(to: zipUrl)
            return [zipUrl]
        }
        return urls
    }
}

private enum SimpleZipArchive {
    private static let crcTable: [UInt32] = {
        (0..<256).map { i -> UInt32 in
            var c = UInt32(i)
            for _ in 0..<8 {
                c = (c & 1) != 0 ? (0xEDB88320 ^ (c >> 1)) : (c >> 1)
            }
            return c
        }
    }()

    private static func crc32(_ data: Data) -> UInt32 {
        var crc: UInt32 = 0xFFFFFFFF
        for b in data {
            crc = crcTable[Int((crc ^ UInt32(b)) & 0xFF)] ^ (crc >> 8)
        }
        return crc ^ 0xFFFFFFFF
    }

    private static func appendLE16(_ data: inout Data, _ v: UInt16) {
        var le = v.littleEndian
        data.append(Data(bytes: &le, count: 2))
    }

    private static func appendLE32(_ data: inout Data, _ v: UInt32) {
        var le = v.littleEndian
        data.append(Data(bytes: &le, count: 4))
    }

    static func createZip(files: [(name: String, data: Data)]) -> Data {
        var out = Data()
        var central = Data()
        var offset: UInt32 = 0

        for file in files {
            let nameBytes = Data(file.name.utf8)
            let crc = crc32(file.data)
            let size = UInt32(file.data.count)

            // Local file header
            appendLE32(&out, 0x04034B50)
            appendLE16(&out, 20)
            appendLE16(&out, 0x0800) // UTF-8
            appendLE16(&out, 0)      // Store
            appendLE16(&out, 0)
            appendLE16(&out, 0)
            appendLE32(&out, crc)
            appendLE32(&out, size)
            appendLE32(&out, size)
            appendLE16(&out, UInt16(nameBytes.count))
            appendLE16(&out, 0)
            out.append(nameBytes)
            out.append(file.data)

            // Central directory header
            appendLE32(&central, 0x02014B50)
            appendLE16(&central, 20)
            appendLE16(&central, 20)
            appendLE16(&central, 0x0800)
            appendLE16(&central, 0)
            appendLE16(&central, 0)
            appendLE16(&central, 0)
            appendLE32(&central, crc)
            appendLE32(&central, size)
            appendLE32(&central, size)
            appendLE16(&central, UInt16(nameBytes.count))
            appendLE16(&central, 0)
            appendLE16(&central, 0)
            appendLE16(&central, 0)
            appendLE16(&central, 0)
            appendLE32(&central, 0)
            appendLE32(&central, offset)
            central.append(nameBytes)

            offset = UInt32(out.count)
        }

        let centralOffset = UInt32(out.count)
        out.append(central)

        // End of central directory record
        appendLE32(&out, 0x06054B50)
        appendLE16(&out, 0)
        appendLE16(&out, 0)
        appendLE16(&out, UInt16(files.count))
        appendLE16(&out, UInt16(files.count))
        appendLE32(&out, UInt32(central.count))
        appendLE32(&out, centralOffset)
        appendLE16(&out, 0)
        return out
    }
}

