package com.usefulnote.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class ActiveTool(val labelJa: String) {
    PEN("ペン"),
    HIGHLIGHTER("マーカー"),
    SHAPE("図形"),
    ERASER("消しゴム"),
    LASSO("投げ縄"),
    TEXT("テキスト"),
    TAPE("暗記テープ"),
    LASER("レーザー"),
    HAND("移動")
}

@Serializable
enum class ShapeToolMode(val labelJa: String) {
    LINE_CURVE_ARROW("直線・曲線・矢印"),
    CURVE("曲線特化"),
    RECTANGLE("四角"),
    ELLIPSE("円")
}

@Serializable
enum class MathCurvePreset(val shortLabelJa: String, val detailJa: String) {
    PARABOLA("二次関数 x²", "放物線（下に凸 / 上に凸）"),
    CUBIC("三次関数 x³", "S字・変曲点あり"),
    QUARTIC("四次関数 x⁴", "W字 / M字グラフ"),
    SIN("sin x", "サイン波（1周期）"),
    COS("cos x", "コサイン波（1周期）"),
    TAN("tan x", "タンジェント曲線"),
    EXPONENTIAL("指数関数 aˣ", "急上昇・減衰カーブ"),
    LOGARITHMIC("対数関数 log x", "急立ち上がり→緩やか"),
    RECIPROCAL("反比例 1/x", "双曲線（漸近線）"),
    SQRT("平方根 √x", "横向き放物線の半枝"),
    GAUSSIAN("正規分布", "釣鐘型（ガウス曲線）"),
    SMOOTH_FREE("自由曲線", "手書きを滑らかに補正")
}

@Serializable
enum class ShapeArrowMode(val labelJa: String) {
    NONE("矢印なし"),
    END("終端のみ矢印"),
    BOTH("両端に矢印")
}

@Serializable
enum class HomeItemSize(val labelJa: String) {
    SMALL("小"),
    MEDIUM("中"),
    LARGE("大")
}

@Serializable
enum class CloudSyncProvider(val labelJa: String, val hintJa: String) {
    NONE("未設定", "同期先クラウドを選択してください"),
    GOOGLE_DRIVE("Google Drive", "Google Drive内の同期用フォルダを選択して双方向同期"),
    ONEDRIVE("OneDrive", "OneDrive内の同期用フォルダを選択して双方向同期"),
    CUSTOM_CLOUD("その他クラウド / 端末フォルダ", "Dropbox・Nextcloud・同期フォルダ等を指定して同期"),
    ICLOUD_WEB("iCloud (Web版連携予定)", "将来のWeb/iOS版で同一フォーマットのまま同期可能")
}

@Serializable
data class CloudSyncConfig(
    val provider: CloudSyncProvider = CloudSyncProvider.NONE,
    val folderUri: String? = null,
    val folderDisplayName: String = "",
    val isSingleFileSync: Boolean = false,
    val autoSyncEnabled: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "",
    val lastSyncedAtMap: Map<String, Long> = emptyMap()
)

enum class EraserMode(val labelJa: String) {
    STROKE("スクロール消しゴム"),
    PARTIAL_ROUNDED("普通の消しゴム"),
    PARTIAL_EXACT("精密な消しゴム"),
    HIGHLIGHTER_ONLY("マーカーのみ")
}

enum class LassoMode(val labelJa: String) {
    FREEHAND("投げ縄"),
    RECTANGLE("四角選択")
}

@Serializable
enum class InputMode(val labelJa: String, val descriptionJa: String) {
    AUTO("自動判定", "ペン使用時は指でスクロール、指のみならそのまま筆記"),
    FINGER("指モード", "スマホ素手向け：手ブレ補正MAX・誤はね補正を最適化"),
    STYLUS("タッチペン", "タブレット/スタイラス向け：低遅延・筆圧優先・パームリジェクション")
}

@Serializable
enum class StabilizationLevel(
    val labelJa: String,
    val smoothing: Float,
    val jitterFilter: Float,
    val tailFlickCorrection: Boolean,
    val tailFlickStrength: Float,
    val cornerPreservation: Float
) {
    OFF("OFF", 0.0f, 0.0f, false, 0.0f, 1.0f),
    LOW("弱", 0.25f, 0.22f, false, 0.2f, 0.88f),
    MEDIUM("中", 0.50f, 0.45f, true, 0.5f, 0.78f),
    HIGH("強", 0.75f, 0.72f, true, 0.8f, 0.68f),
    MAX("MAX", 0.94f, 0.92f, true, 0.96f, 0.62f),
    CUSTOM("カスタム", 0.70f, 0.65f, true, 0.75f, 0.72f)
}

@Serializable
data class StabilizationConfig(
    val level: StabilizationLevel = StabilizationLevel.MAX,
    val smoothingStrength: Float = StabilizationLevel.MAX.smoothing,
    val jitterFilterStrength: Float = StabilizationLevel.MAX.jitterFilter,
    val tailFlickCorrection: Boolean = StabilizationLevel.MAX.tailFlickCorrection,
    val tailFlickStrength: Float = StabilizationLevel.MAX.tailFlickStrength,
    val cornerPreservation: Float = StabilizationLevel.MAX.cornerPreservation,
    val velocityWidthDynamics: Float = 0.65f,
    val pressureSensitivity: Float = 0.5f
) {
    fun toPercent(): Int {
        if (level == StabilizationLevel.OFF || smoothingStrength <= 0.001f) return 0
        if (level == StabilizationLevel.MAX) return 100
        return ((smoothingStrength / 0.88f) * 100f).toInt().coerceIn(0, 100)
    }

    fun pressurePercent(): Int = (pressureSensitivity * 100f).toInt().coerceIn(0, 100)

    companion object {
        fun fromLevel(
            level: StabilizationLevel,
            velocityDynamics: Float = 0.65f,
            pressureSensitivity: Float = 0.5f
        ): StabilizationConfig {
            return StabilizationConfig(
                level = level,
                smoothingStrength = level.smoothing,
                jitterFilterStrength = level.jitterFilter,
                tailFlickCorrection = level.tailFlickCorrection,
                tailFlickStrength = level.tailFlickStrength,
                cornerPreservation = level.cornerPreservation,
                velocityWidthDynamics = velocityDynamics,
                pressureSensitivity = pressureSensitivity
            )
        }

        fun fromPercent(
            percent: Int,
            velocityDynamics: Float = 0.65f,
            preserveTailFlick: Boolean? = null,
            pressureSensitivity: Float = 0.5f
        ): StabilizationConfig {
            val p = percent.coerceIn(0, 100)
            if (p == 0) return fromLevel(StabilizationLevel.OFF, velocityDynamics, pressureSensitivity)
            if (p == 100) {
                val m = fromLevel(StabilizationLevel.MAX, velocityDynamics, pressureSensitivity)
                return if (preserveTailFlick != null) m.copy(tailFlickCorrection = preserveTailFlick) else m
            }
            val t = p / 100f
            val lvl = when {
                p <= 30 -> StabilizationLevel.LOW
                p <= 60 -> StabilizationLevel.MEDIUM
                p <= 85 -> StabilizationLevel.HIGH
                else -> StabilizationLevel.MAX
            }
            return StabilizationConfig(
                level = lvl,
                smoothingStrength = t * 0.88f,
                jitterFilterStrength = t * 0.72f,
                tailFlickCorrection = preserveTailFlick ?: true,
                tailFlickStrength = t * 0.85f,
                cornerPreservation = 1.0f - t * 0.55f,
                velocityWidthDynamics = velocityDynamics,
                pressureSensitivity = pressureSensitivity
            )
        }
    }
}

@Serializable
data class PenSettings(
    val penType: PenType = PenType.FOUNTAIN,
    val colorArgb: Int = 0xFF1A1C20.toInt(),
    val widthPt: Float = 2.0f,
    val alpha: Float = 1.0f,
    val lineStyle: StrokeLineStyle = StrokeLineStyle.SOLID
)

@Serializable
data class HighlighterSettings(
    val colorArgb: Int = 0xFFFFF026.toInt(),
    val widthPt: Float = 15.0f,
    val alpha: Float = 0.45f,
    val straightLineMode: Boolean = false
)

@Serializable
data class PenQuickBarConfig(
    val widthPresets: List<Float>,
    val selectedWidthIndex: Int = 1,
    val paletteColors: List<Int>,
    val presetColors: List<Int?> = emptyList(),
    val presetLineStyles: List<StrokeLineStyle> = emptyList()
) {
    fun colorForSlot(index: Int): Int? = presetColors.getOrNull(index)

    fun lineStyleForSlot(index: Int): StrokeLineStyle =
        presetLineStyles.getOrNull(index) ?: StrokeLineStyle.SOLID
}

@Serializable
enum class FingerRole(val labelJa: String, val descriptionJa: String) {
    SCROLL_ONLY("スクロール専用", "指1本で画面移動（誤筆記を完全防止）"),
    SCROLL_AND_LONG_PRESS_TEXT("スクロール＋長押しPDF選択", "指でスクロール、長押しでPDFテキスト選択"),
    LASSO_SELECT("指で投げ縄選択", "ペンで書きつつ、指1本ですぐ投げ縄選択"),
    DRAW("指でも筆記する", "ペンと指のどちらでもそのまま筆記")
}

@Serializable
enum class StylusButtonAction(val labelJa: String) {
    TOGGLE_ERASER("消しゴムに切り替え"),
    TOGGLE_LASSO("投げ縄に切り替え"),
    PREVIOUS_TOOL("直前のツールに戻る"),
    TOGGLE_HIGHLIGHTER("マーカーに切り替え"),
    UNDO("1つ戻る (Undo)"),
    NONE("割り当てなし")
}

@Serializable
enum class AppLanguage(val code: String, val nativeLabel: String, val tesseractLang: String) {
    SYSTEM("system", "システム設定 / Auto", "jpn+eng"),
    JA("ja", "日本語", "jpn+eng"),
    EN("en", "English", "eng"),
    ZH_CN("zh-CN", "简体中文", "chi_sim+eng"),
    ZH_TW("zh-TW", "繁體中文", "chi_tra+eng"),
    KO("ko", "한국어", "kor+eng"),
    ES("es", "Español", "spa+eng"),
    FR("fr", "Français", "fra+eng"),
    DE("de", "Deutsch", "deu+eng")
}

@Serializable
enum class PageScrollDirection(val labelJa: String) {
    VERTICAL("上下に連続"),
    HORIZONTAL("左右に連続"),
    SINGLE("1ページ")
}

@Serializable
enum class GestureAction(val labelJa: String) {
    NONE("なし (無効)"),
    UNDO("1つ戻る (Undo)"),
    REDO("1つ進む (Redo)"),
    FIT_ZOOM("表示をリセット"),
    TOGGLE_ERASER("消しゴムに切り替え"),
    TOGGLE_LASSO("投げ縄に切り替え")
}

@Serializable
data class AppPreferences(
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val inputMode: InputMode = InputMode.AUTO,
    val fingerRole: FingerRole = FingerRole.SCROLL_ONLY,
    val zoomLockEnabled: Boolean = false,
    val stabilization: StabilizationConfig = StabilizationConfig(),
    val penStabilizations: Map<PenType, StabilizationConfig> = emptyMap(),
    val holdToSnapEnabled: Boolean = true,
    val holdToSnapDelayMs: Long = 450L,
    val scratchToEraseEnabled: Boolean = true,
    val autoFillClosedShapes: Boolean = false,
    val lassoRequireFullEnclosure: Boolean = false,
    val homeItemSize: HomeItemSize = HomeItemSize.MEDIUM,
    val stylusSideButtonAction: StylusButtonAction = StylusButtonAction.TOGGLE_ERASER,
    val stylusDoubleTapAction: StylusButtonAction = StylusButtonAction.PREVIOUS_TOOL,
    val twoFingerTapAction: GestureAction = GestureAction.UNDO,
    val threeFingerTapAction: GestureAction = GestureAction.REDO,
    val threeFingerSwipeLeftAction: GestureAction = GestureAction.UNDO,
    val threeFingerSwipeRightAction: GestureAction = GestureAction.REDO,
    val darkMode: Boolean = false,
    val bottomToolbarMode: Boolean = false,
    val pageScrollDirection: PageScrollDirection = PageScrollDirection.VERTICAL,
    val toolOrder: List<ActiveTool> = ActiveTool.entries,
    val hiddenTools: Set<ActiveTool> = emptySet(),
    val customFolders: List<String> = emptyList(),
    val notebookOrder: List<String> = emptyList(),
    val folderColors: Map<String, Int> = emptyMap(),
    val deletedNotebookIds: Map<String, Long> = emptyMap(),
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultPaperTemplate: PaperTemplate = PaperTemplate.GRID_5MM,
    val defaultPaperBg: PaperBackgroundColor = PaperBackgroundColor.WHITE,
    val cloudSync: CloudSyncConfig = CloudSyncConfig(),
    val githubUpdateToken: String = "",
    val customColors: List<Int> = DefaultPalettes.initialCustomColors,
    val penBarConfigs: Map<PenType, PenQuickBarConfig> = DefaultPalettes.defaultPenBarConfigs()
) {
    fun stabilizationFor(penType: PenType): StabilizationConfig =
        penStabilizations[penType] ?: stabilization

    fun normalizedToolOrder(): List<ActiveTool> {
        val valid = toolOrder.distinct()
        val missing = ActiveTool.entries.filter { it !in valid }
        return valid + missing
    }

    fun visibleToolOrder(): List<ActiveTool> =
        normalizedToolOrder().filter { it !in hiddenTools || it == ActiveTool.PEN }
}

object DefaultPalettes {
    val penColors: List<Int> = listOf(
        0xFF1A1C20.toInt(), // Sumi Black
        0xFF374151.toInt(), // Charcoal
        0xFF1D4ED8.toInt(), // Royal Blue
        0xFF0369A1.toInt(), // Fountain Blue-Black
        0xFFDC2626.toInt(), // Vermilion Red
        0xFFBE123C.toInt(), // Crimson
        0xFF15803D.toInt(), // Forest Green
        0xFF0F766E.toInt(), // Teal
        0xFF7C3AED.toInt(), // Violet
        0xFFD97706.toInt(), // Amber Brown
        0xFF9A3412.toInt(), // Sepia
        0xFFEC4899.toInt()  // Rose Pink
    )

    val highlighterColors: List<Int> = listOf(
        0xFFFFF026.toInt(), // Bright Neon Yellow
        0xFF4ADE80.toInt(), // Mint Green
        0xFF38BDF8.toInt(), // Sky Blue
        0xFFFB7185.toInt(), // Coral Pink
        0xFFC084FC.toInt(), // Lavender
        0xFFFFB020.toInt()  // Bright Orange
    )

    val initialCustomColors: List<Int> = listOf(
        0xFF1E3A5F.toInt(), // Classic Fountain Navy
        0xFF8B2635.toInt()  // Burgundy Ink
    )

    fun defaultQuickBarConfig(penType: PenType): PenQuickBarConfig = when (penType) {
        PenType.FOUNTAIN -> PenQuickBarConfig(
            widthPresets = listOf(0.6f, 1.5f, 3.0f),
            selectedWidthIndex = 1,
            paletteColors = listOf(
                0xFF1A1C20.toInt(),
                0xFF0369A1.toInt(),
                0xFFDC2626.toInt(),
                0xFF15803D.toInt(),
                0xFF7C3AED.toInt()
            )
        )
        PenType.BALLPOINT -> PenQuickBarConfig(
            widthPresets = listOf(0.7f, 1.6f, 3.2f),
            selectedWidthIndex = 1,
            paletteColors = listOf(
                0xFF1A1C20.toInt(),
                0xFF1D4ED8.toInt(),
                0xFFDC2626.toInt(),
                0xFF15803D.toInt()
            )
        )
        PenType.BRUSH -> PenQuickBarConfig(
            widthPresets = listOf(2.0f, 4.5f, 8.5f),
            selectedWidthIndex = 1,
            paletteColors = listOf(
                0xFF1A1C20.toInt(),
                0xFFDC2626.toInt(),
                0xFF0369A1.toInt(),
                0xFF9A3412.toInt()
            )
        )
        PenType.HIGHLIGHTER -> PenQuickBarConfig(
            widthPresets = listOf(10.0f, 15.0f, 24.0f),
            selectedWidthIndex = 1,
            paletteColors = listOf(
                0xFFFFF026.toInt(),
                0xFF4ADE80.toInt(),
                0xFF38BDF8.toInt(),
                0xFFFB7185.toInt(),
                0xFFC084FC.toInt()
            )
        )
        PenType.PENCIL -> PenQuickBarConfig(
            widthPresets = listOf(0.8f, 1.8f, 3.5f),
            selectedWidthIndex = 1,
            paletteColors = listOf(
                0xFF374151.toInt(),
                0xFF1A1C20.toInt(),
                0xFF1D4ED8.toInt(),
                0xFFDC2626.toInt()
            )
        )
    }

    fun defaultPenBarConfigs(): Map<PenType, PenQuickBarConfig> =
        PenType.entries.associateWith { defaultQuickBarConfig(it) }
}
