import Foundation
import UIKit
import Vision
import PDFKit

/// Native on-device OCR using Apple Vision (Neural Engine accelerated, 100% offline).
enum TextRecognitionManager {
    static func recognizeImage(_ image: UIImage, language: AppLanguage) async -> String {
        guard let cgImage = image.cgImage else { return "" }
        return await withCheckedContinuation { cont in
            let request = VNRecognizeTextRequest { req, _ in
                let observations = (req.results as? [VNRecognizedTextObservation]) ?? []
                let lines = observations.compactMap { $0.topCandidates(1).first?.string }
                cont.resume(returning: lines.joined(separator: "\n"))
            }
            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = true
            request.recognitionLanguages = [language.visionLanguageCode, "ja-JP", "en-US"]
            let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
            DispatchQueue.global(qos: .userInitiated).async {
                try? handler.perform([request])
            }
        }
    }

    static func extractPdfText(pdfPage: PDFPage?, region: RectBounds, pageHeight: Double) -> String {
        guard let pdfPage = pdfPage else { return "" }
        let media = pdfPage.bounds(for: .mediaBox)
        let sy = media.height / max(1, CGFloat(pageHeight))
        let pdfRect = CGRect(
            x: CGFloat(region.left),
            y: media.height - CGFloat(region.bottom) * sy,
            width: max(8, CGFloat(region.width)),
            height: max(8, CGFloat(region.height) * sy)
        )
        return pdfPage.selection(for: pdfRect)?.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }
}
