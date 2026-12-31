import Foundation
import SwiftUI
import UIKit

// MARK: - Color ARGB Helpers (100% Android Int32 ARGB compatible)

extension Int32 {
    var uiColor: UIColor {
        let u = UInt32(bitPattern: self)
        let a = CGFloat((u >> 24) & 0xFF) / 255.0
        let r = CGFloat((u >> 16) & 0xFF) / 255.0
        let g = CGFloat((u >> 8) & 0xFF) / 255.0
        let b = CGFloat(u & 0xFF) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: a)
    }

    var swiftUIColor: Color {
        Color(uiColor)
    }

    static func argb(_ hex: UInt32) -> Int32 {
        Int32(bitPattern: hex)
    }
}

extension UIColor {
    var argbInt32: Int32 {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 1
        getRed(&r, green: &g, blue: &b, alpha: &a)
        let ai = UInt32(max(0, min(255, Int(round(a * 255)))))
        let ri = UInt32(max(0, min(255, Int(round(r * 255)))))
        let gi = UInt32(max(0, min(255, Int(round(g * 255)))))
        let bi = UInt32(max(0, min(255, Int(round(b * 255)))))
        return Int32(bitPattern: (ai << 24) | (ri << 16) | (gi << 8) | bi)
    }
}

// MARK: - Enums (exact wire names matching Android & Web JSON)

enum PaperSize: String, Codable, CaseIterable, Identifiable {
    case A4, B5, A5, LETTER, FREE
    var id: String { rawValue }
    var widthPt: CGFloat {
        switch self {
        case .A4: return 595
        case .B5: return 499
        case .A5: return 420
        case .LETTER: return 612
        case .FREE: return 595
        }
    }
    var heightPt: CGFloat {
        switch self {
        case .A4: return 842
        case .B5: return 709
        case .A5: return 595
        case .LETTER: return 792
        case .FREE: return 842
        }
    }
    var label: String {
        switch self {
        case .A4: return "A4"
        case .B5: return "B5"
        case .A5: return "A5"
        case .LETTER: return "Letter"
        case .FREE: return "標準"
        }
    }
}

enum PaperOrientation: String, Codable, CaseIterable, Identifiable {
    case PORTRAIT, LANDSCAPE
    var id: String { rawValue }
}

enum PaperTemplate: String, Codable, CaseIterable, Identifiable {
    case BLANK, RULED_7MM, RULED_8MM, GRID_5MM, DOTTED_5MM, CORNELL, MUSIC_STAFF, CHECKLIST
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .BLANK: return "白紙"
        case .RULED_7MM: return "横罫 7mm"
        case .RULED_8MM: return "横罫 8mm"
        case .GRID_5MM: return "方眼 5mm"
        case .DOTTED_5MM: return "ドット方眼"
        case .CORNELL: return "コーネル式"
        case .MUSIC_STAFF: return "五線譜"
        case .CHECKLIST: return "チェックリスト"
        }
    }
}

enum PaperBackgroundColor: String, Codable, CaseIterable, Identifiable {
    case WHITE, CREAM, KRAFT, DARK
    var id: String { rawValue }
    var argb: Int32 {
        switch self {
        case .WHITE: return .argb(0xFFFFFFFF)
        case .CREAM: return .argb(0xFFFDF8E7)
        case .KRAFT: return .argb(0xFFEBD9B7)
        case .DARK: return .argb(0xFF1E2229)
        }
    }
    var lineColor: UIColor {
        switch self {
        case .DARK: return UIColor(white: 1.0, alpha: 0.14)
        case .KRAFT: return UIColor(red: 0.45, green: 0.35, blue: 0.24, alpha: 0.28)
        default: return UIColor(red: 0.58, green: 0.65, blue: 0.74, alpha: 0.38)
        }
    }
    var labelJa: String {
        switch self {
        case .WHITE: return "白"
        case .CREAM: return "クリーム"
        case .KRAFT: return "クラフト"
        case .DARK: return "ダーク"
        }
    }
}

enum CoverTemplate: String, Codable, CaseIterable, Identifiable {
    case KRAFT_BLUE, CLASSIC_NAVY, FOREST_GREEN, CORAL_RED, AMBER_GOLD, LAVENDER_MIST, SLATE_MINIMAL, BOTANICAL_TEAL
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .KRAFT_BLUE: return "スカイブルー"
        case .CLASSIC_NAVY: return "クラシック紺"
        case .FOREST_GREEN: return "フォレスト"
        case .CORAL_RED: return "コーラル"
        case .AMBER_GOLD: return "アンバー"
        case .LAVENDER_MIST: return "ラベンダー"
        case .SLATE_MINIMAL: return "スレート"
        case .BOTANICAL_TEAL: return "ティール"
        }
    }
    var primaryColor: Color {
        switch self {
        case .KRAFT_BLUE: return Color(red: 0.22, green: 0.62, blue: 0.96)
        case .CLASSIC_NAVY: return Color(red: 0.12, green: 0.23, blue: 0.37)
        case .FOREST_GREEN: return Color(red: 0.08, green: 0.47, blue: 0.32)
        case .CORAL_RED: return Color(red: 0.89, green: 0.34, blue: 0.38)
        case .AMBER_GOLD: return Color(red: 0.88, green: 0.59, blue: 0.14)
        case .LAVENDER_MIST: return Color(red: 0.52, green: 0.36, blue: 0.87)
        case .SLATE_MINIMAL: return Color(red: 0.28, green: 0.34, blue: 0.42)
        case .BOTANICAL_TEAL: return Color(red: 0.06, green: 0.48, blue: 0.48)
        }
    }
    var accentColor: Color {
        switch self {
        case .KRAFT_BLUE: return Color(red: 0.11, green: 0.38, blue: 0.78)
        case .CLASSIC_NAVY: return Color(red: 0.83, green: 0.68, blue: 0.35)
        case .FOREST_GREEN: return Color(red: 0.66, green: 0.86, blue: 0.74)
        case .CORAL_RED: return Color(red: 0.99, green: 0.78, blue: 0.78)
        case .AMBER_GOLD: return Color(red: 0.48, green: 0.28, blue: 0.04)
        case .LAVENDER_MIST: return Color(red: 0.84, green: 0.76, blue: 0.99)
        case .SLATE_MINIMAL: return Color(red: 0.74, green: 0.80, blue: 0.87)
        case .BOTANICAL_TEAL: return Color(red: 0.62, green: 0.90, blue: 0.86)
        }
    }
}

enum PenType: String, Codable, CaseIterable, Identifiable {
    case BALLPOINT, FOUNTAIN, BRUSH, PENCIL, HIGHLIGHTER
    var id: String { rawValue }
    var isDrawingPen: Bool { self != .HIGHLIGHTER }
    var minWidth: CGFloat {
        switch self {
        case .FOUNTAIN: return 0.5
        case .BALLPOINT: return 0.5
        case .BRUSH: return 1.0
        case .PENCIL: return 0.5
        case .HIGHLIGHTER: return 6.0
        }
    }
    var maxWidth: CGFloat {
        switch self {
        case .HIGHLIGHTER: return 36.0
        case .BRUSH: return 18.0
        default: return 12.0
        }
    }
}

enum StrokeLineStyle: String, Codable, CaseIterable, Identifiable {
    case SOLID, DASHED, DOTTED
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .SOLID: return "実線"
        case .DASHED: return "破線"
        case .DOTTED: return "点線"
        }
    }
}

enum ActiveTool: String, Codable, CaseIterable, Identifiable {
    case PEN, HIGHLIGHTER, SHAPE, ERASER, LASSO, TEXT, TAPE, LASER, HAND
    var id: String { rawValue }
    var sfSymbol: String {
        switch self {
        case .PEN: return "pencil.tip"
        case .HIGHLIGHTER: return "highlighter"
        case .SHAPE: return "square.on.circle"
        case .ERASER: return "eraser"
        case .LASSO: return "lasso"
        case .TEXT: return "textformat"
        case .TAPE: return "eye.slash"
        case .LASER: return "laser.burst"
        case .HAND: return "hand.raised"
        }
    }
}

enum ShapeToolMode: String, Codable, CaseIterable, Identifiable {
    case LINE_CURVE_ARROW, CURVE, RECTANGLE, ELLIPSE
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .LINE_CURVE_ARROW: return "直線・曲線・矢印"
        case .CURVE: return "曲線特化"
        case .RECTANGLE: return "四角"
        case .ELLIPSE: return "円"
        }
    }
}

enum MathCurvePreset: String, Codable, CaseIterable, Identifiable {
    case PARABOLA
    case CUBIC
    case QUARTIC
    case SIN
    case COS
    case TAN
    case EXPONENTIAL
    case LOGARITHMIC
    case RECIPROCAL
    case SQRT
    case GAUSSIAN
    case SMOOTH_FREE

    var id: String { rawValue }
    var shortLabelJa: String {
        switch self {
        case .PARABOLA: return "二次関数 x²"
        case .CUBIC: return "三次関数 x³"
        case .QUARTIC: return "四次関数 x⁴"
        case .SIN: return "sin x"
        case .COS: return "cos x"
        case .TAN: return "tan x"
        case .EXPONENTIAL: return "指数関数 aˣ"
        case .LOGARITHMIC: return "対数関数 log x"
        case .RECIPROCAL: return "反比例 1/x"
        case .SQRT: return "平方根 √x"
        case .GAUSSIAN: return "正規分布"
        case .SMOOTH_FREE: return "自由曲線"
        }
    }
    var detailJa: String {
        switch self {
        case .PARABOLA: return "放物線（下に凸 / 上に凸）"
        case .CUBIC: return "S字・変曲点あり"
        case .QUARTIC: return "W字 / M字グラフ"
        case .SIN: return "サイン波（1周期）"
        case .COS: return "コサイン波（1周期）"
        case .TAN: return "タンジェント曲線"
        case .EXPONENTIAL: return "急上昇・減衰カーブ"
        case .LOGARITHMIC: return "急立ち上がり→緩やか"
        case .RECIPROCAL: return "双曲線（漸近線）"
        case .SQRT: return "横向き放物線の半枝"
        case .GAUSSIAN: return "釣鐘型（ガウス曲線）"
        case .SMOOTH_FREE: return "手書きを滑らかに補正"
        }
    }
}

enum ShapeArrowMode: String, Codable, CaseIterable, Identifiable {
    case NONE, END, BOTH
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .NONE: return "矢印なし"
        case .END: return "終端のみ矢印"
        case .BOTH: return "両端に矢印"
        }
    }
    var sfSymbol: String {
        switch self {
        case .NONE: return "minus"
        case .END: return "arrow.right"
        case .BOTH: return "arrow.left.and.right"
        }
    }
}

enum HomeItemSize: String, Codable, CaseIterable, Identifiable {
    case SMALL, MEDIUM, LARGE
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .SMALL: return "小"
        case .MEDIUM: return "中"
        case .LARGE: return "大"
        }
    }
}

enum LassoMode: String, Codable {
    case FREEHAND, RECTANGLE
}

enum EraserMode: String, Codable, CaseIterable, Identifiable {
    case STROKE, STANDARD, PRECISION
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .STROKE: return "スクロール消しゴム"
        case .STANDARD: return "普通の消しゴム"
        case .PRECISION: return "精密な消しゴム"
        }
    }
}

enum InputMode: String, Codable, CaseIterable, Identifiable {
    case AUTO, STYLUS_ONLY, FINGER
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .AUTO: return "自動（推奨）"
        case .STYLUS_ONLY: return "Apple Pencilのみ"
        case .FINGER: return "指でも筆記"
        }
    }
}

enum FingerRole: String, Codable, CaseIterable, Identifiable {
    case SCROLL_ONLY, SCROLL_AND_LONG_PRESS_TEXT, LASSO_SELECT, DRAW
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .SCROLL_ONLY: return "スクロール専用"
        case .SCROLL_AND_LONG_PRESS_TEXT: return "スクロール＋長押しPDF選択"
        case .LASSO_SELECT: return "指で投げ縄選択"
        case .DRAW: return "指でも筆記する"
        }
    }
}

enum StylusButtonAction: String, Codable, CaseIterable, Identifiable {
    case TOGGLE_ERASER, TOGGLE_LASSO, PREVIOUS_TOOL, TOGGLE_HIGHLIGHTER, UNDO, NONE
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .TOGGLE_ERASER: return "消しゴムに切り替え"
        case .TOGGLE_LASSO: return "投げ縄に切り替え"
        case .PREVIOUS_TOOL: return "直前のツールに戻る"
        case .TOGGLE_HIGHLIGHTER: return "マーカーに切り替え"
        case .UNDO: return "1つ戻る (Undo)"
        case .NONE: return "割り当てなし"
        }
    }
}

enum StabilizationLevel: String, Codable, CaseIterable, Identifiable {
    case OFF, WEAK, MEDIUM, STRONG
    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .OFF: return "オフ"
        case .WEAK: return "弱"
        case .MEDIUM: return "中"
        case .STRONG: return "強"
        }
    }
}

enum AppLanguage: String, Codable, CaseIterable, Identifiable {
    case SYSTEM, JA, EN, ZH_CN, ZH_TW, KO, ES, FR, DE
    var id: String { rawValue }
    var nativeLabel: String {
        switch self {
        case .SYSTEM: return "システム設定 / Auto"
        case .JA: return "日本語"
        case .EN: return "English"
        case .ZH_CN: return "简体中文"
        case .ZH_TW: return "繁體中文"
        case .KO: return "한국어"
        case .ES: return "Español"
        case .FR: return "Français"
        case .DE: return "Deutsch"
        }
    }
    var visionLanguageCode: String {
        switch self {
        case .JA: return "ja-JP"
        case .EN: return "en-US"
        case .ZH_CN: return "zh-Hans"
        case .ZH_TW: return "zh-Hant"
        case .KO: return "ko-KR"
        case .ES: return "es-ES"
        case .FR: return "fr-FR"
        case .DE: return "de-DE"
        case .SYSTEM: return Locale.preferredLanguages.first ?? "ja-JP"
        }
    }
}

// MARK: - Core Data Models (100% Android & Web JSON compatible)

struct RectBounds: Codable, Equatable {
    var left: Double
    var top: Double
    var right: Double
    var bottom: Double

    var width: Double { max(0, right - left) }
    var height: Double { max(0, bottom - top) }
    var cgRect: CGRect { CGRect(x: left, y: top, width: width, height: height) }
    var center: CGPoint { CGPoint(x: (left + right) * 0.5, y: (top + bottom) * 0.5) }
}

struct StrokePoint: Codable, Equatable {
    var x: Double
    var y: Double
    var pressure: Double = 0.5
    var timestampMs: Int64 = 0
    var width: Double = 2.0

    init(x: Double, y: Double, pressure: Double = 0.5, timestampMs: Int64 = 0, width: Double = 2.0) {
        self.x = x; self.y = y; self.pressure = pressure; self.timestampMs = timestampMs; self.width = width
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        x = try c.decodeIfPresent(Double.self, forKey: .x) ?? 0
        y = try c.decodeIfPresent(Double.self, forKey: .y) ?? 0
        pressure = try c.decodeIfPresent(Double.self, forKey: .pressure) ?? 0.5
        timestampMs = try c.decodeIfPresent(Int64.self, forKey: .timestampMs) ?? 0
        width = try c.decodeIfPresent(Double.self, forKey: .width) ?? 2.0
    }
}

struct Stroke: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var penType: PenType = .FOUNTAIN
    var colorArgb: Int32 = .argb(0xFF1A1C20)
    var baseWidth: Double = 2.0
    var alpha: Double = 1.0
    var points: [StrokePoint] = []
    var isStraightLine: Bool = false
    var isShape: Bool = false
    var fillColorArgb: Int32? = nil
    var lineStyle: StrokeLineStyle = .SOLID
    var groupId: String? = nil

    init(
        id: String = UUID().uuidString,
        penType: PenType = .FOUNTAIN,
        colorArgb: Int32 = .argb(0xFF1A1C20),
        baseWidth: Double = 2.0,
        alpha: Double = 1.0,
        points: [StrokePoint] = [],
        isStraightLine: Bool = false,
        isShape: Bool = false,
        fillColorArgb: Int32? = nil,
        lineStyle: StrokeLineStyle = .SOLID,
        groupId: String? = nil
    ) {
        self.id = id; self.penType = penType; self.colorArgb = colorArgb
        self.baseWidth = baseWidth; self.alpha = alpha; self.points = points
        self.isStraightLine = isStraightLine; self.isShape = isShape
        self.fillColorArgb = fillColorArgb; self.lineStyle = lineStyle; self.groupId = groupId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        penType = (try? c.decode(PenType.self, forKey: .penType)) ?? .FOUNTAIN
        colorArgb = try c.decodeIfPresent(Int32.self, forKey: .colorArgb) ?? .argb(0xFF1A1C20)
        baseWidth = try c.decodeIfPresent(Double.self, forKey: .baseWidth) ?? 2.0
        alpha = try c.decodeIfPresent(Double.self, forKey: .alpha) ?? 1.0
        points = try c.decodeIfPresent([StrokePoint].self, forKey: .points) ?? []
        isStraightLine = try c.decodeIfPresent(Bool.self, forKey: .isStraightLine) ?? false
        isShape = try c.decodeIfPresent(Bool.self, forKey: .isShape) ?? false
        fillColorArgb = try c.decodeIfPresent(Int32.self, forKey: .fillColorArgb)
        lineStyle = (try? c.decode(StrokeLineStyle.self, forKey: .lineStyle)) ?? .SOLID
        groupId = try c.decodeIfPresent(String.self, forKey: .groupId)
    }

    var bounds: RectBounds {
        guard let first = points.first else { return RectBounds(left: 0, top: 0, right: 0, bottom: 0) }
        var l = first.x, r = first.x, t = first.y, b = first.y
        for pt in points {
            if pt.x < l { l = pt.x }
            if pt.x > r { r = pt.x }
            if pt.y < t { t = pt.y }
            if pt.y > b { b = pt.y }
        }
        let pad = max(2.0, baseWidth * 0.6)
        return RectBounds(left: l - pad, top: t - pad, right: r + pad, bottom: b + pad)
    }
}

struct PastedImage: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var fileName: String
    var x: Double
    var y: Double
    var width: Double
    var height: Double
    var rotationDeg: Double = 0
    var groupId: String? = nil
    var zIndex: Int = 0
    var cropLeft: Double = 0
    var cropTop: Double = 0
    var cropRight: Double = 1
    var cropBottom: Double = 1

    var bounds: RectBounds { RectBounds(left: x, top: y, right: x + width, bottom: y + height) }

    init(
        id: String = UUID().uuidString,
        fileName: String,
        x: Double, y: Double, width: Double, height: Double,
        rotationDeg: Double = 0,
        groupId: String? = nil,
        zIndex: Int = 0,
        cropLeft: Double = 0, cropTop: Double = 0, cropRight: Double = 1, cropBottom: Double = 1
    ) {
        self.id = id; self.fileName = fileName; self.x = x; self.y = y
        self.width = width; self.height = height; self.rotationDeg = rotationDeg
        self.groupId = groupId; self.zIndex = zIndex
        self.cropLeft = cropLeft; self.cropTop = cropTop; self.cropRight = cropRight; self.cropBottom = cropBottom
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        fileName = try c.decodeIfPresent(String.self, forKey: .fileName) ?? ""
        x = try c.decodeIfPresent(Double.self, forKey: .x) ?? 0
        y = try c.decodeIfPresent(Double.self, forKey: .y) ?? 0
        width = try c.decodeIfPresent(Double.self, forKey: .width) ?? 120
        height = try c.decodeIfPresent(Double.self, forKey: .height) ?? 120
        rotationDeg = try c.decodeIfPresent(Double.self, forKey: .rotationDeg) ?? 0
        groupId = try c.decodeIfPresent(String.self, forKey: .groupId)
        zIndex = try c.decodeIfPresent(Int.self, forKey: .zIndex) ?? 0
        cropLeft = try c.decodeIfPresent(Double.self, forKey: .cropLeft) ?? 0
        cropTop = try c.decodeIfPresent(Double.self, forKey: .cropTop) ?? 0
        cropRight = try c.decodeIfPresent(Double.self, forKey: .cropRight) ?? 1
        cropBottom = try c.decodeIfPresent(Double.self, forKey: .cropBottom) ?? 1
    }
}

struct TextStyleSpan: Codable, Equatable, Hashable {
    var start: Int
    var end: Int
    var fontFamily: String? = nil
    var fontSizePt: Double? = nil
    var colorArgb: Int32? = nil
    var isBold: Bool? = nil
    var isItalic: Bool? = nil
    var isUnderline: Bool? = nil
}

struct TextBoxItem: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var text: String
    var x: Double
    var y: Double
    var width: Double = 220
    var height: Double = 60
    var fontSizePt: Double = 16
    var colorArgb: Int32 = .argb(0xFF1A1C20)
    var isBold: Bool = false
    var isItalic: Bool = false
    var isUnderline: Bool = false
    var fontFamily: String = "SYSTEM"
    var textAlign: String = "LEFT"
    var listStyle: String = "NONE"
    var spans: [TextStyleSpan] = []
    var isVertical: Bool = false
    var linkUrl: String? = nil
    var groupId: String? = nil
    var zIndex: Int = 0

    var bounds: RectBounds { RectBounds(left: x, top: y, right: x + width, bottom: y + height) }

    init(
        id: String = UUID().uuidString,
        text: String,
        x: Double, y: Double,
        width: Double = 220, height: Double = 60,
        fontSizePt: Double = 16,
        colorArgb: Int32 = .argb(0xFF1A1C20),
        isBold: Bool = false,
        isItalic: Bool = false,
        isUnderline: Bool = false,
        fontFamily: String = "SYSTEM",
        textAlign: String = "LEFT",
        listStyle: String = "NONE",
        spans: [TextStyleSpan] = [],
        isVertical: Bool = false,
        linkUrl: String? = nil,
        groupId: String? = nil,
        zIndex: Int = 0
    ) {
        self.id = id; self.text = text; self.x = x; self.y = y
        self.width = width; self.height = height; self.fontSizePt = fontSizePt
        self.colorArgb = colorArgb; self.isBold = isBold
        self.isItalic = isItalic; self.isUnderline = isUnderline
        self.fontFamily = fontFamily; self.textAlign = textAlign; self.listStyle = listStyle
        self.spans = spans
        self.isVertical = isVertical
        self.linkUrl = linkUrl; self.groupId = groupId; self.zIndex = zIndex
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        text = try c.decodeIfPresent(String.self, forKey: .text) ?? ""
        x = try c.decodeIfPresent(Double.self, forKey: .x) ?? 0
        y = try c.decodeIfPresent(Double.self, forKey: .y) ?? 0
        width = try c.decodeIfPresent(Double.self, forKey: .width) ?? 220
        height = try c.decodeIfPresent(Double.self, forKey: .height) ?? 60
        fontSizePt = try c.decodeIfPresent(Double.self, forKey: .fontSizePt) ?? 16
        colorArgb = try c.decodeIfPresent(Int32.self, forKey: .colorArgb) ?? .argb(0xFF1A1C20)
        isBold = try c.decodeIfPresent(Bool.self, forKey: .isBold) ?? false
        isItalic = try c.decodeIfPresent(Bool.self, forKey: .isItalic) ?? false
        isUnderline = try c.decodeIfPresent(Bool.self, forKey: .isUnderline) ?? false
        fontFamily = try c.decodeIfPresent(String.self, forKey: .fontFamily) ?? "SYSTEM"
        textAlign = try c.decodeIfPresent(String.self, forKey: .textAlign) ?? "LEFT"
        listStyle = try c.decodeIfPresent(String.self, forKey: .listStyle) ?? "NONE"
        spans = try c.decodeIfPresent([TextStyleSpan].self, forKey: .spans) ?? []
        isVertical = try c.decodeIfPresent(Bool.self, forKey: .isVertical) ?? false
        linkUrl = try c.decodeIfPresent(String.self, forKey: .linkUrl)
        groupId = try c.decodeIfPresent(String.self, forKey: .groupId)
        zIndex = try c.decodeIfPresent(Int.self, forKey: .zIndex) ?? 0
    }
}

struct MaskTapeItem: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var x: Double
    var y: Double
    var width: Double
    var height: Double
    var colorArgb: Int32 = .argb(0xFF1D4ED8)
    var isRevealed: Bool = false

    var bounds: RectBounds { RectBounds(left: x, top: y, right: x + width, bottom: y + height) }
}

struct PageData: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var widthPt: Double = 595
    var heightPt: Double = 842
    var template: PaperTemplate = .GRID_5MM
    var backgroundColor: PaperBackgroundColor = .WHITE
    var pdfFileName: String? = nil
    var pdfPageIndex: Int? = nil
    var rotationDeg: Int = 0
    var strokes: [Stroke] = []
    var images: [PastedImage] = []
    var textBoxes: [TextBoxItem] = []
    var maskTapes: [MaskTapeItem] = []
    var isBookmarked: Bool = false
    var bookmarkTitle: String = ""
    var recognizedText: String = ""

    init(
        id: String = UUID().uuidString,
        widthPt: Double = 595,
        heightPt: Double = 842,
        template: PaperTemplate = .GRID_5MM,
        backgroundColor: PaperBackgroundColor = .WHITE,
        pdfFileName: String? = nil,
        pdfPageIndex: Int? = nil,
        rotationDeg: Int = 0,
        strokes: [Stroke] = [],
        images: [PastedImage] = [],
        textBoxes: [TextBoxItem] = [],
        maskTapes: [MaskTapeItem] = [],
        isBookmarked: Bool = false,
        bookmarkTitle: String = "",
        recognizedText: String = ""
    ) {
        self.id = id; self.widthPt = widthPt; self.heightPt = heightPt
        self.template = template; self.backgroundColor = backgroundColor
        self.pdfFileName = pdfFileName; self.pdfPageIndex = pdfPageIndex
        self.rotationDeg = rotationDeg; self.strokes = strokes
        self.images = images; self.textBoxes = textBoxes; self.maskTapes = maskTapes
        self.isBookmarked = isBookmarked; self.bookmarkTitle = bookmarkTitle
        self.recognizedText = recognizedText
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        widthPt = try c.decodeIfPresent(Double.self, forKey: .widthPt) ?? 595
        heightPt = try c.decodeIfPresent(Double.self, forKey: .heightPt) ?? 842
        template = (try? c.decode(PaperTemplate.self, forKey: .template)) ?? .GRID_5MM
        backgroundColor = (try? c.decode(PaperBackgroundColor.self, forKey: .backgroundColor)) ?? .WHITE
        pdfFileName = try c.decodeIfPresent(String.self, forKey: .pdfFileName)
        pdfPageIndex = try c.decodeIfPresent(Int.self, forKey: .pdfPageIndex)
        rotationDeg = try c.decodeIfPresent(Int.self, forKey: .rotationDeg) ?? 0
        strokes = try c.decodeIfPresent([Stroke].self, forKey: .strokes) ?? []
        images = try c.decodeIfPresent([PastedImage].self, forKey: .images) ?? []
        textBoxes = try c.decodeIfPresent([TextBoxItem].self, forKey: .textBoxes) ?? []
        maskTapes = try c.decodeIfPresent([MaskTapeItem].self, forKey: .maskTapes) ?? []
        isBookmarked = try c.decodeIfPresent(Bool.self, forKey: .isBookmarked) ?? false
        bookmarkTitle = try c.decodeIfPresent(String.self, forKey: .bookmarkTitle) ?? ""
        recognizedText = try c.decodeIfPresent(String.self, forKey: .recognizedText) ?? ""
    }
}

struct Notebook: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var title: String
    var createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    var updatedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    var defaultPaperSize: PaperSize = .A4
    var defaultOrientation: PaperOrientation = .PORTRAIT
    var defaultTemplate: PaperTemplate = .GRID_5MM
    var defaultBackgroundColor: PaperBackgroundColor = .WHITE
    var isPdfNotebook: Bool = false
    var isPinned: Bool = false
    var folderName: String = ""
    var coverTemplate: String? = nil
    var coverImageFileName: String? = nil
    var pages: [PageData] = []

    init(
        id: String = UUID().uuidString,
        title: String,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        updatedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        defaultPaperSize: PaperSize = .A4,
        defaultOrientation: PaperOrientation = .PORTRAIT,
        defaultTemplate: PaperTemplate = .GRID_5MM,
        defaultBackgroundColor: PaperBackgroundColor = .WHITE,
        isPdfNotebook: Bool = false,
        isPinned: Bool = false,
        folderName: String = "",
        coverTemplate: String? = nil,
        coverImageFileName: String? = nil,
        pages: [PageData] = []
    ) {
        self.id = id; self.title = title; self.createdAt = createdAt; self.updatedAt = updatedAt
        self.defaultPaperSize = defaultPaperSize; self.defaultOrientation = defaultOrientation
        self.defaultTemplate = defaultTemplate; self.defaultBackgroundColor = defaultBackgroundColor
        self.isPdfNotebook = isPdfNotebook; self.isPinned = isPinned
        self.folderName = folderName; self.coverTemplate = coverTemplate
        self.coverImageFileName = coverImageFileName; self.pages = pages
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? "無題のノート"
        createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt) ?? Int64(Date().timeIntervalSince1970 * 1000)
        updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt) ?? createdAt
        defaultPaperSize = (try? c.decode(PaperSize.self, forKey: .defaultPaperSize)) ?? .A4
        defaultOrientation = (try? c.decode(PaperOrientation.self, forKey: .defaultOrientation)) ?? .PORTRAIT
        defaultTemplate = (try? c.decode(PaperTemplate.self, forKey: .defaultTemplate)) ?? .GRID_5MM
        defaultBackgroundColor = (try? c.decode(PaperBackgroundColor.self, forKey: .defaultBackgroundColor)) ?? .WHITE
        isPdfNotebook = try c.decodeIfPresent(Bool.self, forKey: .isPdfNotebook) ?? false
        isPinned = try c.decodeIfPresent(Bool.self, forKey: .isPinned) ?? false
        folderName = try c.decodeIfPresent(String.self, forKey: .folderName) ?? ""
        coverTemplate = try c.decodeIfPresent(String.self, forKey: .coverTemplate)
        coverImageFileName = try c.decodeIfPresent(String.self, forKey: .coverImageFileName)
        pages = try c.decodeIfPresent([PageData].self, forKey: .pages) ?? []
    }
}

struct StabilizationConfig: Codable, Equatable {
    var level: StabilizationLevel = .MEDIUM
    var smoothingStrength: Double = 0.45
    var jitterFilterStrength: Double = 0.35
    var tailFlickCorrection: Bool = true
    var tailFlickStrength: Double = 0.55
    var cornerPreservation: Double = 0.6
    var velocityWidthDynamics: Double = 0.5
    var pressureSensitivity: Double = 0.5

    init(
        level: StabilizationLevel = .MEDIUM,
        smoothingStrength: Double = 0.45,
        jitterFilterStrength: Double = 0.35,
        tailFlickCorrection: Bool = true,
        tailFlickStrength: Double = 0.55,
        cornerPreservation: Double = 0.6,
        velocityWidthDynamics: Double = 0.5,
        pressureSensitivity: Double = 0.5
    ) {
        self.level = level
        self.smoothingStrength = smoothingStrength
        self.jitterFilterStrength = jitterFilterStrength
        self.tailFlickCorrection = tailFlickCorrection
        self.tailFlickStrength = tailFlickStrength
        self.cornerPreservation = cornerPreservation
        self.velocityWidthDynamics = velocityWidthDynamics
        self.pressureSensitivity = pressureSensitivity
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        level = (try? c.decode(StabilizationLevel.self, forKey: .level)) ?? .MEDIUM
        smoothingStrength = try c.decodeIfPresent(Double.self, forKey: .smoothingStrength) ?? 0.45
        jitterFilterStrength = try c.decodeIfPresent(Double.self, forKey: .jitterFilterStrength) ?? 0.35
        tailFlickCorrection = try c.decodeIfPresent(Bool.self, forKey: .tailFlickCorrection) ?? true
        tailFlickStrength = try c.decodeIfPresent(Double.self, forKey: .tailFlickStrength) ?? 0.55
        cornerPreservation = try c.decodeIfPresent(Double.self, forKey: .cornerPreservation) ?? 0.6
        velocityWidthDynamics = try c.decodeIfPresent(Double.self, forKey: .velocityWidthDynamics) ?? 0.5
        pressureSensitivity = try c.decodeIfPresent(Double.self, forKey: .pressureSensitivity) ?? 0.5
    }

    static func defaultPressure(for pen: PenType) -> Double {
        switch pen {
        case .BALLPOINT: return 0.0
        case .FOUNTAIN: return 0.60
        case .BRUSH: return 0.85
        case .PENCIL: return 0.55
        case .HIGHLIGHTER: return 0.0
        }
    }

    static func preset(_ level: StabilizationLevel, pressureSensitivity: Double = 0.5) -> StabilizationConfig {
        switch level {
        case .OFF:
            return StabilizationConfig(level: .OFF, smoothingStrength: 0, jitterFilterStrength: 0, tailFlickCorrection: false, tailFlickStrength: 0, cornerPreservation: 1, velocityWidthDynamics: 0.35, pressureSensitivity: pressureSensitivity)
        case .WEAK:
            return StabilizationConfig(level: .WEAK, smoothingStrength: 0.25, jitterFilterStrength: 0.2, tailFlickCorrection: true, tailFlickStrength: 0.35, cornerPreservation: 0.75, velocityWidthDynamics: 0.45, pressureSensitivity: pressureSensitivity)
        case .MEDIUM:
            return StabilizationConfig(level: .MEDIUM, smoothingStrength: 0.45, jitterFilterStrength: 0.35, tailFlickCorrection: true, tailFlickStrength: 0.55, cornerPreservation: 0.6, velocityWidthDynamics: 0.5, pressureSensitivity: pressureSensitivity)
        case .STRONG:
            return StabilizationConfig(level: .STRONG, smoothingStrength: 0.70, jitterFilterStrength: 0.55, tailFlickCorrection: true, tailFlickStrength: 0.75, cornerPreservation: 0.5, velocityWidthDynamics: 0.55, pressureSensitivity: pressureSensitivity)
        }
    }

    var percent: Int {
        if level == .OFF || smoothingStrength <= 0.001 { return 0 }
        return min(100, max(0, Int(round((smoothingStrength / 0.88) * 100.0))))
    }

    var pressurePercent: Int {
        min(100, max(0, Int(round(pressureSensitivity * 100.0))))
    }

    static func fromPercent(_ percent: Int, preservingPressure: Double = 0.5) -> StabilizationConfig {
        let p = min(100, max(0, percent))
        if p == 0 { return .preset(.OFF, pressureSensitivity: preservingPressure) }
        let t = Double(p) / 100.0
        let lvl: StabilizationLevel = p <= 35 ? .WEAK : (p <= 68 ? .MEDIUM : .STRONG)
        return StabilizationConfig(
            level: lvl,
            smoothingStrength: t * 0.88,
            jitterFilterStrength: t * 0.72,
            tailFlickCorrection: true,
            tailFlickStrength: t * 0.85,
            cornerPreservation: 1.0 - t * 0.55,
            velocityWidthDynamics: 0.4 + t * 0.25,
            pressureSensitivity: preservingPressure
        )
    }
}

struct PenQuickBarConfig: Codable, Equatable {
    var widthPresets: [Double] = [0.8, 1.8, 3.2]
    var selectedWidthIndex: Int = 1
    var paletteColors: [Int32] = [
        .argb(0xFF1A1C20), .argb(0xFF0369A1), .argb(0xFFDC2626), .argb(0xFF15803D), .argb(0xFF7C3AED)
    ]
    var presetColors: [Int32?] = [nil, nil, nil]
    var presetLineStyles: [StrokeLineStyle] = [.SOLID, .SOLID, .SOLID]

    static func defaults(for pen: PenType) -> PenQuickBarConfig {
        switch pen {
        case .FOUNTAIN:
            return PenQuickBarConfig(widthPresets: [0.6, 1.5, 3.0], selectedWidthIndex: 1, paletteColors: [.argb(0xFF1A1C20), .argb(0xFF0369A1), .argb(0xFFDC2626), .argb(0xFF15803D), .argb(0xFF7C3AED)])
        case .BALLPOINT:
            return PenQuickBarConfig(widthPresets: [0.7, 1.6, 3.2], selectedWidthIndex: 1, paletteColors: [.argb(0xFF1A1C20), .argb(0xFF1D4ED8), .argb(0xFFDC2626), .argb(0xFF15803D)])
        case .BRUSH:
            return PenQuickBarConfig(widthPresets: [2.0, 4.5, 8.5], selectedWidthIndex: 1, paletteColors: [.argb(0xFF1A1C20), .argb(0xFFDC2626), .argb(0xFF0369A1), .argb(0xFF9A3412)])
        case .PENCIL:
            return PenQuickBarConfig(widthPresets: [0.8, 1.8, 3.5], selectedWidthIndex: 1, paletteColors: [.argb(0xFF374151), .argb(0xFF1A1C20), .argb(0xFF1D4ED8), .argb(0xFFDC2626)])
        case .HIGHLIGHTER:
            return PenQuickBarConfig(widthPresets: [10.0, 15.0, 24.0], selectedWidthIndex: 1, paletteColors: [.argb(0xFFFFF026), .argb(0xFF4ADE80), .argb(0xFF38BDF8), .argb(0xFFFB7185), .argb(0xFFC084FC)])
        }
    }
}

struct PenSettings: Codable, Equatable {
    var penType: PenType = .FOUNTAIN
    var colorArgb: Int32 = .argb(0xFF1A1C20)
    var widthPt: Double = 1.8
    var alpha: Double = 1.0
    var lineStyle: StrokeLineStyle = .SOLID
}

struct HighlighterSettings: Codable, Equatable {
    var colorArgb: Int32 = .argb(0xFFFFF026)
    var widthPt: Double = 15.0
    var alpha: Double = 0.45
    var straightLineMode: Bool = false
}

struct FolderColorOption: Identifiable {
    let argb: Int32
    let topColor: Color
    let bottomColor: Color
    var id: Int32 { argb }

    static let palette: [FolderColorOption] = [
        FolderColorOption(argb: .argb(0xFF39B8F5), topColor: Color(red: 0.37, green: 0.82, blue: 1.0), bottomColor: Color(red: 0.22, green: 0.72, blue: 0.96)),
        FolderColorOption(argb: .argb(0xFF3B82F6), topColor: Color(red: 0.38, green: 0.65, blue: 0.98), bottomColor: Color(red: 0.15, green: 0.39, blue: 0.92)),
        FolderColorOption(argb: .argb(0xFF10B981), topColor: Color(red: 0.20, green: 0.83, blue: 0.60), bottomColor: Color(red: 0.02, green: 0.59, blue: 0.41)),
        FolderColorOption(argb: .argb(0xFFF59E0B), topColor: Color(red: 0.99, green: 0.83, blue: 0.30), bottomColor: Color(red: 0.96, green: 0.62, blue: 0.04)),
        FolderColorOption(argb: .argb(0xFFF43F5E), topColor: Color(red: 0.99, green: 0.64, blue: 0.69), bottomColor: Color(red: 0.98, green: 0.44, blue: 0.52)),
        FolderColorOption(argb: .argb(0xFF8B5CF6), topColor: Color(red: 0.77, green: 0.71, blue: 0.99), bottomColor: Color(red: 0.55, green: 0.36, blue: 0.96)),
        FolderColorOption(argb: .argb(0xFFF97316), topColor: Color(red: 0.99, green: 0.73, blue: 0.45), bottomColor: Color(red: 0.98, green: 0.45, blue: 0.09)),
        FolderColorOption(argb: .argb(0xFF64748B), topColor: Color(red: 0.58, green: 0.64, blue: 0.72), bottomColor: Color(red: 0.39, green: 0.45, blue: 0.55)),
    ]

    static func match(_ argb: Int32?) -> FolderColorOption {
        palette.first(where: { $0.argb == argb }) ?? palette[0]
    }
}

enum WritingGuideStyle: String, Codable, CaseIterable, Identifiable {
    case NONE
    case CENTER_CROSS
    case GRID_BOX
    case BASELINE

    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .NONE: return "ガイドなし"
        case .CENTER_CROSS: return "中心十字ガイド"
        case .GRID_BOX: return "文字バランス枠"
        case .BASELINE: return "ベースライン"
        }
    }
}

enum LayerOrderAction: String, CaseIterable {
    case BRING_TO_FRONT
    case BRING_FORWARD
    case SEND_BACKWARD
    case SEND_TO_BACK

    var labelJa: String {
        switch self {
        case .BRING_TO_FRONT: return "最前面へ"
        case .BRING_FORWARD: return "前面へ"
        case .SEND_BACKWARD: return "背面へ"
        case .SEND_TO_BACK: return "最背面へ"
        }
    }
}

struct StickerItem: Codable, Identifiable, Equatable {
    var id: String = UUID().uuidString
    var name: String
    var category: String = "マイステッカー"
    var strokes: [Stroke] = []
    var text: String? = nil
    var textColorArgb: Int32 = Int32(bitPattern: 0xFF2563EB)
    var widthPt: Double = 90
    var heightPt: Double = 40
    var createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
}

enum PageScrollDirection: String, Codable, CaseIterable, Identifiable {
    case VERTICAL
    case HORIZONTAL
    case SINGLE

    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .VERTICAL: return "上下に連続"
        case .HORIZONTAL: return "左右に連続"
        case .SINGLE: return "1ページ"
        }
    }
}

enum GestureAction: String, Codable, CaseIterable, Identifiable {
    case NONE
    case UNDO
    case REDO
    case FIT_ZOOM
    case TOGGLE_ERASER
    case TOGGLE_LASSO

    var id: String { rawValue }
    var labelJa: String {
        switch self {
        case .NONE: return "なし (無効)"
        case .UNDO: return "1つ戻る (Undo)"
        case .REDO: return "1つ進む (Redo)"
        case .FIT_ZOOM: return "表示をリセット"
        case .TOGGLE_ERASER: return "消しゴムに切り替え"
        case .TOGGLE_LASSO: return "投げ縄に切り替え"
        }
    }
}

struct AppPreferences: Codable, Equatable {
    var appLanguage: AppLanguage = .SYSTEM
    var inputMode: InputMode = .AUTO
    var fingerRole: FingerRole = .SCROLL_ONLY
    var zoomLockEnabled: Bool = false
    var stabilization: StabilizationConfig = .preset(.MEDIUM)
    var penStabilizations: [String: StabilizationConfig] = [:]
    var holdToSnapEnabled: Bool = true
    var holdToSnapDelayMs: Int64 = 450
    var scratchToEraseEnabled: Bool = true
    var autoFillClosedShapes: Bool = false
    var lassoRequireFullEnclosure: Bool = false
    var homeItemSize: HomeItemSize = .MEDIUM
    var writingGuideStyle: WritingGuideStyle = .NONE
    var stylusDoubleTapAction: StylusButtonAction = .TOGGLE_ERASER
    var twoFingerTapAction: GestureAction = .UNDO
    var threeFingerTapAction: GestureAction = .REDO
    var threeFingerSwipeLeftAction: GestureAction = .UNDO
    var threeFingerSwipeRightAction: GestureAction = .REDO
    var darkMode: Bool = false
    var bottomToolbarMode: Bool = false
    var pageScrollDirection: PageScrollDirection = .VERTICAL
    var toolOrder: [ActiveTool] = ActiveTool.allCases
    var hiddenTools: Set<String> = []
    var customFolders: [String] = []
    var notebookOrder: [String] = []
    var folderColors: [String: Int32] = [:]
    var deletedNotebookIds: [String: Int64] = [:]
    var defaultPaperSize: PaperSize = .A4
    var defaultPaperTemplate: PaperTemplate = .GRID_5MM
    var defaultPaperBg: PaperBackgroundColor = .WHITE
    var cloudSyncFolderName: String? = nil
    var lastCloudSyncAt: Int64? = nil
    var lastCloudSyncSummary: String? = nil
    var autoSyncEnabled: Bool = true
    var lastSyncedAtMap: [String: Int64] = [:]
    var penBarConfigs: [String: PenQuickBarConfig] = [:]
    var customStickers: [StickerItem] = []

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        appLanguage = try c.decodeIfPresent(AppLanguage.self, forKey: .appLanguage) ?? .SYSTEM
        inputMode = try c.decodeIfPresent(InputMode.self, forKey: .inputMode) ?? .AUTO
        fingerRole = try c.decodeIfPresent(FingerRole.self, forKey: .fingerRole) ?? .SCROLL_ONLY
        zoomLockEnabled = try c.decodeIfPresent(Bool.self, forKey: .zoomLockEnabled) ?? false
        stabilization = try c.decodeIfPresent(StabilizationConfig.self, forKey: .stabilization) ?? .preset(.MEDIUM)
        penStabilizations = try c.decodeIfPresent([String: StabilizationConfig].self, forKey: .penStabilizations) ?? [:]
        holdToSnapEnabled = try c.decodeIfPresent(Bool.self, forKey: .holdToSnapEnabled) ?? true
        holdToSnapDelayMs = try c.decodeIfPresent(Int64.self, forKey: .holdToSnapDelayMs) ?? 450
        scratchToEraseEnabled = try c.decodeIfPresent(Bool.self, forKey: .scratchToEraseEnabled) ?? true
        autoFillClosedShapes = try c.decodeIfPresent(Bool.self, forKey: .autoFillClosedShapes) ?? false
        lassoRequireFullEnclosure = try c.decodeIfPresent(Bool.self, forKey: .lassoRequireFullEnclosure) ?? false
        homeItemSize = try c.decodeIfPresent(HomeItemSize.self, forKey: .homeItemSize) ?? .MEDIUM
        writingGuideStyle = try c.decodeIfPresent(WritingGuideStyle.self, forKey: .writingGuideStyle) ?? .NONE
        stylusDoubleTapAction = try c.decodeIfPresent(StylusButtonAction.self, forKey: .stylusDoubleTapAction) ?? .TOGGLE_ERASER
        twoFingerTapAction = try c.decodeIfPresent(GestureAction.self, forKey: .twoFingerTapAction) ?? .UNDO
        threeFingerTapAction = try c.decodeIfPresent(GestureAction.self, forKey: .threeFingerTapAction) ?? .REDO
        threeFingerSwipeLeftAction = try c.decodeIfPresent(GestureAction.self, forKey: .threeFingerSwipeLeftAction) ?? .UNDO
        threeFingerSwipeRightAction = try c.decodeIfPresent(GestureAction.self, forKey: .threeFingerSwipeRightAction) ?? .REDO
        darkMode = try c.decodeIfPresent(Bool.self, forKey: .darkMode) ?? false
        bottomToolbarMode = try c.decodeIfPresent(Bool.self, forKey: .bottomToolbarMode) ?? false
        pageScrollDirection = try c.decodeIfPresent(PageScrollDirection.self, forKey: .pageScrollDirection) ?? .VERTICAL
        toolOrder = try c.decodeIfPresent([ActiveTool].self, forKey: .toolOrder) ?? ActiveTool.allCases
        hiddenTools = try c.decodeIfPresent(Set<String>.self, forKey: .hiddenTools) ?? []
        customFolders = try c.decodeIfPresent([String].self, forKey: .customFolders) ?? []
        notebookOrder = try c.decodeIfPresent([String].self, forKey: .notebookOrder) ?? []
        folderColors = try c.decodeIfPresent([String: Int32].self, forKey: .folderColors) ?? [:]
        deletedNotebookIds = try c.decodeIfPresent([String: Int64].self, forKey: .deletedNotebookIds) ?? [:]
        defaultPaperSize = try c.decodeIfPresent(PaperSize.self, forKey: .defaultPaperSize) ?? .A4
        defaultPaperTemplate = try c.decodeIfPresent(PaperTemplate.self, forKey: .defaultPaperTemplate) ?? .GRID_5MM
        defaultPaperBg = try c.decodeIfPresent(PaperBackgroundColor.self, forKey: .defaultPaperBg) ?? .WHITE
        cloudSyncFolderName = try c.decodeIfPresent(String.self, forKey: .cloudSyncFolderName)
        lastCloudSyncAt = try c.decodeIfPresent(Int64.self, forKey: .lastCloudSyncAt)
        lastCloudSyncSummary = try c.decodeIfPresent(String.self, forKey: .lastCloudSyncSummary)
        autoSyncEnabled = try c.decodeIfPresent(Bool.self, forKey: .autoSyncEnabled) ?? true
        lastSyncedAtMap = try c.decodeIfPresent([String: Int64].self, forKey: .lastSyncedAtMap) ?? [:]
        penBarConfigs = try c.decodeIfPresent([String: PenQuickBarConfig].self, forKey: .penBarConfigs) ?? [:]
        customStickers = try c.decodeIfPresent([StickerItem].self, forKey: .customStickers) ?? []
    }

    func normalizedToolOrder() -> [ActiveTool] {
        var seen = Set<ActiveTool>()
        var result: [ActiveTool] = []
        for t in toolOrder where !seen.contains(t) {
            seen.insert(t)
            result.append(t)
        }
        for t in ActiveTool.allCases where !seen.contains(t) {
            result.append(t)
        }
        return result
    }

    func visibleToolOrder() -> [ActiveTool] {
        normalizedToolOrder().filter { !hiddenTools.contains($0.rawValue) || $0 == .PEN }
    }

    func stabilization(for pen: PenType) -> StabilizationConfig {
        if let custom = penStabilizations[pen.rawValue] {
            return custom
        }
        var fallback = stabilization
        fallback.pressureSensitivity = StabilizationConfig.defaultPressure(for: pen)
        return fallback
    }

    func barConfig(for pen: PenType) -> PenQuickBarConfig {
        penBarConfigs[pen.rawValue] ?? .defaults(for: pen)
    }
}

struct CloudSyncManifest: Codable {
    var formatVersion: Int = 1
    var updatedAtEpochMs: Int64 = 0
    var folders: [String] = []
    var deletedNotebooks: [String: Int64] = [:]

    init(formatVersion: Int = 1, updatedAtEpochMs: Int64 = 0, folders: [String] = [], deletedNotebooks: [String: Int64] = [:]) {
        self.formatVersion = formatVersion; self.updatedAtEpochMs = updatedAtEpochMs
        self.folders = folders; self.deletedNotebooks = deletedNotebooks
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        formatVersion = try c.decodeIfPresent(Int.self, forKey: .formatVersion) ?? 1
        updatedAtEpochMs = try c.decodeIfPresent(Int64.self, forKey: .updatedAtEpochMs) ?? 0
        folders = try c.decodeIfPresent([String].self, forKey: .folders) ?? []
        deletedNotebooks = try c.decodeIfPresent([String: Int64].self, forKey: .deletedNotebooks) ?? [:]
    }
}
