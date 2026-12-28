import Foundation
import UIKit
import PDFKit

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

        return nil
    }

    // MARK: - Export PDF & High-Res PNG

    func exportNotebookAsPdf(_ nb: Notebook, pageIndices: [Int]? = nil, includePaperBackground: Bool = true) -> URL? {
        let indices = pageIndices ?? Array(0..<nb.pages.count)
        guard !indices.isEmpty else { return nil }
        let safeTitle = nb.title.replacingOccurrences(of: "/", with: "_")
        let outUrl = fm.temporaryDirectory.appendingPathComponent("\(safeTitle).pdf")
        let first = nb.pages[indices[0]]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: first.widthPt, height: first.heightPt))
        do {
            try renderer.writePDF(to: outUrl) { pdfCtx in
                for idx in indices where idx >= 0 && idx < nb.pages.count {
                    let page = nb.pages[idx]
                    pdfCtx.beginPage(withBounds: CGRect(x: 0, y: 0, width: page.widthPt, height: page.heightPt), pageInfo: [:])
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
            }
            return outUrl
        } catch {
            return nil
        }
    }

    func renderPageImage(_ nb: Notebook, pageIndex: Int, scale: CGFloat = 2.5, includePaperBackground: Bool = true) -> UIImage? {
        guard pageIndex >= 0 && pageIndex < nb.pages.count else { return nil }
        let page = nb.pages[pageIndex]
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
}
