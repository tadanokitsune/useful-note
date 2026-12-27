package com.usefulnote.app.model

import kotlinx.serialization.Serializable

/**
 * Standard paper sizes defined in PostScript points (72 pt = 1 inch, 1 mm ≈ 2.83465 pt).
 * Using pt natively matches Android's PdfDocument coordinate system and keeps pen widths consistent.
 */
@Serializable
enum class PaperSize(
    val labelJa: String,
    val widthPt: Float,
    val heightPt: Float,
    val dimensionsLabel: String
) {
    A4("A4", 595f, 842f, "210 × 297 mm"),
    B5("B5", 499f, 709f, "176 × 250 mm"),
    A5("A5", 420f, 595f, "148 × 210 mm"),
    B6("B6", 354f, 499f, "125 × 176 mm"),
    LETTER("レター", 612f, 792f, "216 × 279 mm"),
    SQUARE("正方形", 600f, 600f, "212 × 212 mm");

    fun dimensionsFor(orientation: PaperOrientation): Pair<Float, Float> {
        return when (orientation) {
            PaperOrientation.PORTRAIT -> widthPt to heightPt
            PaperOrientation.LANDSCAPE -> heightPt to widthPt
        }
    }
}

@Serializable
enum class PaperOrientation(val labelJa: String) {
    PORTRAIT("縦向き"),
    LANDSCAPE("横向き")
}

@Serializable
enum class PaperTemplate(val labelJa: String, val spacingPt: Float = 0f) {
    BLANK("白紙", 0f),
    GRID_5MM("5mm方眼", 14.173f),
    GRID_10MM("10mm方眼", 28.346f),
    RULED_6MM("6mm罫線", 17.008f),
    RULED_7MM("7mm罫線", 19.843f),
    RULED_8MM("8mm罫線", 22.677f),
    DOTTED_5MM("5mmドット", 14.173f),
    CORNELL("コーネル式", 19.843f),
    TODO_LIST("ToDoリスト", 24.0f),
    MUSIC_STAFF("五線譜", 6.5f),
    GENKOU("原稿用紙", 22.0f)
}

@Serializable
enum class PaperBackgroundColor(
    val labelJa: String,
    val argb: Int,
    val lineColorArgb: Int,
    val accentLineColorArgb: Int
) {
    WHITE(
        labelJa = "ホワイト",
        argb = 0xFFFFFFFF.toInt(),
        lineColorArgb = 0xFFD8E0EA.toInt(),
        accentLineColorArgb = 0xFFE8A4A4.toInt()
    ),
    CREAM(
        labelJa = "クリーム",
        argb = 0xFFFAF6EE.toInt(),
        lineColorArgb = 0xFFE0D7C5.toInt(),
        accentLineColorArgb = 0xFFD99B9B.toInt()
    ),
    SOFT_GRAY(
        labelJa = "ライトグレー",
        argb = 0xFFF2F4F7.toInt(),
        lineColorArgb = 0xFFD0D5DD.toInt(),
        accentLineColorArgb = 0xFFE09999.toInt()
    ),
    DARK(
        labelJa = "ダーク",
        argb = 0xFF1E2028.toInt(),
        lineColorArgb = 0xFF343846.toInt(),
        accentLineColorArgb = 0xFF6B4C52.toInt()
    )
}

@Serializable
enum class WritingGuideStyle(val labelJa: String) {
    NONE("ガイドなし"),
    BASELINE("下線ガイド"),
    CHARACTER_BOX("文字マス"),
    FINE_GRID("補助方眼")
}
