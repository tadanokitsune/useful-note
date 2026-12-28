package com.usefulnote.app.model

/**
 * Shared multilingual string table for both Android and Web (KMP single source of truth).
 * Covers Japanese, English, Simplified Chinese, Traditional Chinese, Korean, Spanish, French, and German.
 */
object AppStrings {
    fun resolve(lang: AppLanguage): AppLanguage {
        if (lang != AppLanguage.SYSTEM) return lang
        val tag = platformDefaultLanguageCode().lowercase()
        return when {
            tag.startsWith("ja") -> AppLanguage.JA
            tag.startsWith("zh-tw") || tag.startsWith("zh-hk") || tag.startsWith("zh-hant") -> AppLanguage.ZH_TW
            tag.startsWith("zh") -> AppLanguage.ZH_CN
            tag.startsWith("ko") -> AppLanguage.KO
            tag.startsWith("es") -> AppLanguage.ES
            tag.startsWith("fr") -> AppLanguage.FR
            tag.startsWith("de") -> AppLanguage.DE
            else -> AppLanguage.EN
        }
    }

    fun mapFor(lang: AppLanguage): Map<String, String> = when (resolve(lang)) {
        AppLanguage.JA -> JA
        AppLanguage.EN -> EN
        AppLanguage.ZH_CN -> ZH_CN
        AppLanguage.ZH_TW -> ZH_TW
        AppLanguage.KO -> KO
        AppLanguage.ES -> ES
        AppLanguage.FR -> FR
        AppLanguage.DE -> DE
        AppLanguage.SYSTEM -> JA
    }

    fun t(lang: AppLanguage, key: String): String {
        val m = mapFor(lang)
        return m[key] ?: EN[key] ?: JA[key] ?: key
    }

    fun toolLabel(lang: AppLanguage, tool: ActiveTool): String = t(lang, "tool_${tool.name}")
    fun penLabel(lang: AppLanguage, pen: PenType): String = t(lang, "pen_${pen.name}")
    fun eraserLabel(lang: AppLanguage, mode: EraserMode): String = t(lang, "eraser_${mode.name}")
    fun lineStyleLabel(lang: AppLanguage, style: StrokeLineStyle): String = t(lang, "line_${style.name}")
    fun stabLabel(lang: AppLanguage, lvl: StabilizationLevel): String = t(lang, "stab_${lvl.name}")
    fun fingerRoleLabel(lang: AppLanguage, role: FingerRole): String = t(lang, "finger_${role.name}")
    fun templateLabel(lang: AppLanguage, tpl: PaperTemplate): String = t(lang, "tpl_${tpl.name}")
    fun bgLabel(lang: AppLanguage, bg: PaperBackgroundColor): String = t(lang, "bg_${bg.name}")

    private val JA: Map<String, String> = mapOf(
        // Common
        "app_name" to "UsefulNote",
        "ok" to "OK",
        "done" to "完了",
        "close" to "閉じる",
        "cancel" to "キャンセル",
        "save" to "保存",
        "delete" to "削除",
        "copy" to "コピー",
        "duplicate" to "複製",
        "add" to "追加",
        "download" to "ダウンロード",
        "select" to "選択",
        "settings" to "全体設定",
        "language" to "言語 / Language",
        "dark_mode" to "ダークモード",
        "back" to "戻る",
        "undo" to "戻す",
        "redo" to "進む",

        // Home
        "new_note" to "新規ノート",
        "import_pdf" to "PDF読込",
        "cloud_sync" to "クラウド同期",
        "backup" to "バックアップ",
        "restore" to "復元",
        "search_placeholder" to "ノート名・PDF内テキスト・手書き文字を一括検索...",
        "all" to "すべて",
        "add_folder" to "フォルダ追加",
        "new_folder_prompt" to "新しいフォルダ名",
        "empty_notes_title" to "まだノートがありません",
        "empty_notes_desc" to "「新規ノート」または「PDF読込」から書き始められます。Android版のバックアップJSONもそのまま読み込めます。",
        "create_new_note" to "新規ノートを作成",
        "open_pdf" to "PDFを読み込む",
        "updated" to "更新",
        "pin" to "ピン留め",
        "delete_confirm" to "を削除しますか？",
        "untitled_note" to "無題のノート",

        // New Notebook Modal
        "new_note_title" to "新規ノート作成",
        "title" to "タイトル",
        "title_placeholder" to "例：数学ノート・講義メモ",
        "paper_size" to "用紙サイズ",
        "orientation" to "向き",
        "portrait" to "縦向き",
        "landscape" to "横向き",
        "template" to "テンプレート",
        "paper_color" to "紙の色",
        "folder" to "フォルダ",
        "none" to "なし",
        "create_and_open" to "作成して開く",

        // Templates & Backgrounds
        "tpl_BLANK" to "白紙",
        "tpl_RULED_7MM" to "横罫 (7mm)",
        "tpl_GRID_5MM" to "方眼 (5mm)",
        "tpl_DOT_5MM" to "ドット方眼",
        "tpl_CORNELL" to "コーネル式",
        "bg_WHITE" to "白紙",
        "bg_CREAM" to "クリーム",
        "bg_WARM_GRID" to "アイボリー",
        "bg_DARK" to "ダーク紙",

        // Tools
        "tool_PEN" to "ペン",
        "tool_HIGHLIGHTER" to "マーカー",
        "tool_ERASER" to "消しゴム",
        "tool_LASSO" to "投げ縄",
        "tool_LASSO_RECT" to "四角選択",
        "tool_TEXT" to "テキスト",
        "tool_TAPE" to "暗記テープ",
        "tool_LASER" to "レーザー",
        "tool_HAND" to "移動",

        // Pens & Line styles
        "pen_FOUNTAIN" to "万年筆",
        "pen_BALLPOINT" to "ボールペン",
        "pen_BRUSH" to "筆ペン",
        "pen_PENCIL" to "えんぴつ",
        "pen_HIGHLIGHTER" to "蛍光マーカー",
        "line_SOLID" to "実線",
        "line_DASHED" to "破線",
        "line_DOTTED" to "点線",

        // Erasers
        "eraser_STROKE" to "スクロール消しゴム",
        "eraser_PARTIAL_ROUNDED" to "普通の消しゴム",
        "eraser_PARTIAL_EXACT" to "精密な消しゴム",
        "eraser_HIGHLIGHTER_ONLY" to "マーカーのみ",

        // Stabilization
        "stab_OFF" to "OFF",
        "stab_LOW" to "弱",
        "stab_MEDIUM" to "中",
        "stab_HIGH" to "強",
        "stab_MAX" to "MAX",
        "stab_CUSTOM" to "カスタム",

        // Finger roles
        "finger_SCROLL_ONLY" to "スクロール専用",
        "finger_SCROLL_AND_LONG_PRESS_TEXT" to "スクロール＋長押しPDF選択",
        "finger_LASSO_SELECT" to "指で投げ縄選択",
        "finger_DRAW" to "指でも筆記する",

        // Editor toolbar & actions
        "stabilizer_badge" to "補正",
        "zoom_box" to "拡大枠",
        "guide" to "ガイド",
        "ruler" to "定規",
        "timer" to "タイマー",
        "margin_expand" to "余白拡張",
        "smart_paste" to "スマート貼付",
        "ocr" to "OCR",
        "image" to "画像",
        "sticker" to "ステッカー",
        "fit_screen" to "全体表示",
        "dual_view" to "2画面分割",
        "read_only" to "閲覧専用",
        "presentation" to "プレゼン",
        "exit_presentation" to "プレゼン終了",
        "export" to "書き出し",
        "pages" to "ページ",
        "right_pane" to "右画面",
        "rotate_90" to "90°回転",
        "pdf_export" to "PDF出力",
        "zoom_writing" to "拡大筆記",

        // Settings tabs & labels
        "tab_pen_color" to "ペン・色",
        "tab_input_stab" to "手ブレ補正・入力",
        "tab_general" to "全般",
        "tab_tool_order" to "ツール順",
        "tab_sync" to "同期",
        "tab_update" to "更新",
        "pen_type" to "ペンの種類",
        "saved_presets" to "保存プリセット（太さ・色・線種）",
        "save_to_slot" to "に保存",
        "line_style" to "線の種類",
        "thickness" to "太さ",
        "opacity" to "不透明度",
        "color" to "カラー",
        "highlighter_straight" to "蛍光マーカー直線ロック",
        "input_mode" to "入力デバイス最適化",
        "input_auto" to "自動判定",
        "input_finger" to "指モード",
        "input_stylus" to "タッチペン",
        "per_pen_stab" to "ペンごとの手ブレ補正設定（個別保存）",
        "stab_level" to "手ブレ補正レベル",
        "tail_flick" to "はね・抜き異常補正",
        "hold_to_snap" to "図形・数式曲線 自動補正（長押し）",
        "auto_fill_closed" to "閉じた図形を自動で半透明塗りつぶし",
        "zoom_lock" to "ズームロック（横幅フィット固定）",
        "finger_role_title" to "パームリジェクション時の「指1本」の役割",
        "bottom_toolbar" to "親指操作モード（下部ツールバー）",
        "tool_order_title" to "ツールバーの並び順",
        "eraser_type" to "消しゴムの種類",
        "eraser_size" to "消しゴムサイズ（ズーム連動）",
        "preset_title" to "プリセット",
        "saved_color" to "保存する色",
        "no_fixed_color" to "色固定なし",
        "import_current_pen" to "現在のペンを取込",
        "add_palette_color" to "パレットに色を追加",

        // Lasso & Modals
        "screenshot" to "スクショ",
        "ocr_to_text" to "OCR文字化",
        "thinner" to "細く",
        "thicker" to "太く",
        "front" to "前面",
        "back_layer" to "背面",
        "crop" to "トリミング",
        "text_edit" to "テキスト編集",
        "text_add" to "テキストを追加",
        "text_content" to "内容",
        "font_size" to "文字サイズ",
        "vertical_text" to "縦書きテキスト",
        "hyperlink" to "ハイパーリンク (URL または page:3)",
        "export_title" to "高画質書き出し",
        "export_format" to "出力形式",
        "include_bg" to "背景の罫線・方眼・PDFを含める",
        "include_bg_desc" to "OFFにすると白紙背景で書き出します",
        "margin_title" to "ページの余白を拡張",
        "margin_top" to "上に拡張",
        "margin_bottom" to "下に拡張",
        "margin_left" to "左に拡張",
        "margin_right" to "右に拡張",
        "margin_apply" to "余白を追加",
        "crop_title" to "画像をトリミング",
        "crop_apply" to "トリミングを適用",
        "ocr_title" to "手書き文字認識 (OCR)",
        "ocr_place" to "テキスト配置",
        "ocr_replace" to "手書きを置換",
        "pdf_gesture_title" to "PDFテキスト注釈・操作",
        "highlight" to "ハイライト",
        "underline" to "下線を引く",
        "dict_search" to "辞書検索",
        "pomodoro" to "25分",
        "stopwatch" to "計測",
        "sticker_hint" to "ヒント：投げ縄で手書きを選択して「ステッカー」を押すと追加されます。"
    )

    private val EN: Map<String, String> = mapOf(
        "app_name" to "UsefulNote",
        "ok" to "OK",
        "done" to "Done",
        "close" to "Close",
        "cancel" to "Cancel",
        "save" to "Save",
        "delete" to "Delete",
        "copy" to "Copy",
        "duplicate" to "Duplicate",
        "add" to "Add",
        "download" to "Download",
        "select" to "Select",
        "settings" to "Settings",
        "language" to "Language",
        "dark_mode" to "Dark Mode",
        "back" to "Back",
        "undo" to "Undo",
        "redo" to "Redo",

        "new_note" to "New Note",
        "import_pdf" to "Import PDF",
        "cloud_sync" to "Cloud Sync",
        "backup" to "Backup",
        "restore" to "Restore",
        "search_placeholder" to "Search titles, PDF text, and handwritten notes...",
        "all" to "All",
        "add_folder" to "Add Folder",
        "new_folder_prompt" to "New folder name",
        "empty_notes_title" to "No notes yet",
        "empty_notes_desc" to "Start with \"New Note\" or \"Import PDF\". Android backup JSON files can also be restored directly.",
        "create_new_note" to "Create New Note",
        "open_pdf" to "Import PDF",
        "updated" to "Updated",
        "pin" to "Pin",
        "delete_confirm" to " — delete this notebook?",
        "untitled_note" to "Untitled Note",

        "new_note_title" to "Create New Note",
        "title" to "Title",
        "title_placeholder" to "e.g. Math Notes, Lecture Memo",
        "paper_size" to "Paper Size",
        "orientation" to "Orientation",
        "portrait" to "Portrait",
        "landscape" to "Landscape",
        "template" to "Template",
        "paper_color" to "Paper Color",
        "folder" to "Folder",
        "none" to "None",
        "create_and_open" to "Create & Open",

        "tpl_BLANK" to "Blank",
        "tpl_RULED_7MM" to "Ruled (7mm)",
        "tpl_GRID_5MM" to "Grid (5mm)",
        "tpl_DOT_5MM" to "Dot Grid",
        "tpl_CORNELL" to "Cornell",
        "bg_WHITE" to "White",
        "bg_CREAM" to "Cream",
        "bg_WARM_GRID" to "Ivory",
        "bg_DARK" to "Dark Paper",

        "tool_PEN" to "Pen",
        "tool_HIGHLIGHTER" to "Highlighter",
        "tool_ERASER" to "Eraser",
        "tool_LASSO" to "Lasso",
        "tool_LASSO_RECT" to "Rect Select",
        "tool_TEXT" to "Text",
        "tool_TAPE" to "Mask Tape",
        "tool_LASER" to "Laser",
        "tool_HAND" to "Pan",

        "pen_FOUNTAIN" to "Fountain",
        "pen_BALLPOINT" to "Ballpoint",
        "pen_BRUSH" to "Brush",
        "pen_PENCIL" to "Pencil",
        "pen_HIGHLIGHTER" to "Highlighter",
        "line_SOLID" to "Solid",
        "line_DASHED" to "Dashed",
        "line_DOTTED" to "Dotted",

        "eraser_STROKE" to "Stroke Eraser",
        "eraser_PARTIAL_ROUNDED" to "Standard Eraser",
        "eraser_PARTIAL_EXACT" to "Precision Eraser",
        "eraser_HIGHLIGHTER_ONLY" to "Highlighter Only",

        "stab_OFF" to "OFF",
        "stab_LOW" to "Low",
        "stab_MEDIUM" to "Med",
        "stab_HIGH" to "High",
        "stab_MAX" to "MAX",
        "stab_CUSTOM" to "Custom",

        "finger_SCROLL_ONLY" to "Scroll Only",
        "finger_SCROLL_AND_LONG_PRESS_TEXT" to "Scroll + Long-press PDF",
        "finger_LASSO_SELECT" to "Finger Lasso",
        "finger_DRAW" to "Draw with Finger",

        "stabilizer_badge" to "Stab",
        "zoom_box" to "Zoom Box",
        "guide" to "Guide",
        "ruler" to "Ruler",
        "timer" to "Timer",
        "margin_expand" to "Margins",
        "smart_paste" to "Smart Paste",
        "ocr" to "OCR",
        "image" to "Image",
        "sticker" to "Stickers",
        "fit_screen" to "Fit",
        "dual_view" to "Split View",
        "read_only" to "Read Only",
        "presentation" to "Present",
        "exit_presentation" to "Exit Presentation",
        "export" to "Export",
        "pages" to "Pages",
        "right_pane" to "Right",
        "rotate_90" to "Rotate 90°",
        "pdf_export" to "Export PDF",
        "zoom_writing" to "Zoom Writing",

        "tab_pen_color" to "Pen & Color",
        "tab_input_stab" to "Stabilizer & Input",
        "tab_general" to "General",
        "tab_tool_order" to "Tool Order",
        "tab_sync" to "Sync",
        "tab_update" to "Update",
        "pen_type" to "Pen Type",
        "saved_presets" to "Saved Presets (Width / Color / Style)",
        "save_to_slot" to "Save Slot",
        "line_style" to "Line Style",
        "thickness" to "Thickness",
        "opacity" to "Opacity",
        "color" to "Color",
        "highlighter_straight" to "Straight Highlighter Lock",
        "input_mode" to "Input Optimization",
        "input_auto" to "Auto",
        "input_finger" to "Finger",
        "input_stylus" to "Stylus",
        "per_pen_stab" to "Per-Pen Stabilization",
        "stab_level" to "Stabilization Level",
        "tail_flick" to "Tail-Flick Correction",
        "hold_to_snap" to "Hold-to-Snap Shapes & Curves",
        "auto_fill_closed" to "Auto Semi-Transparent Fill",
        "zoom_lock" to "Zoom Lock (Fit Width)",
        "finger_role_title" to "Single-Finger Role (Palm Rejection)",
        "bottom_toolbar" to "Thumb Mode (Bottom Toolbar)",
        "tool_order_title" to "Toolbar Order",
        "eraser_type" to "Eraser Mode",
        "eraser_size" to "Eraser Size (Zoom-linked)",
        "preset_title" to "Preset",
        "saved_color" to "Saved Color",
        "no_fixed_color" to "Keep Current Color",
        "import_current_pen" to "Capture Current",
        "add_palette_color" to "Add Palette Color",

        "screenshot" to "Shot",
        "ocr_to_text" to "OCR Text",
        "thinner" to "Thin",
        "thicker" to "Thick",
        "front" to "Front",
        "back_layer" to "Back",
        "crop" to "Crop",
        "text_edit" to "Edit Text",
        "text_add" to "Add Text",
        "text_content" to "Content",
        "font_size" to "Font Size",
        "vertical_text" to "Vertical Text",
        "hyperlink" to "Hyperlink (URL or page:3)",
        "export_title" to "High-Res Export",
        "export_format" to "Format",
        "include_bg" to "Include Paper Rules / Grid / PDF",
        "include_bg_desc" to "Turn off to export on blank white background",
        "margin_title" to "Expand Page Margins",
        "margin_top" to "Expand Top",
        "margin_bottom" to "Expand Bottom",
        "margin_left" to "Expand Left",
        "margin_right" to "Expand Right",
        "margin_apply" to "Add Margins",
        "crop_title" to "Crop Image",
        "crop_apply" to "Apply Crop",
        "ocr_title" to "Handwriting OCR",
        "ocr_place" to "Place Text",
        "ocr_replace" to "Replace Strokes",
        "pdf_gesture_title" to "PDF Text Annotation",
        "highlight" to "Highlight",
        "underline" to "Underline",
        "dict_search" to "Dictionary",
        "pomodoro" to "25m",
        "stopwatch" to "Timer",
        "sticker_hint" to "Tip: Select handwriting with Lasso and tap Stickers to save your own."
    )

    private val ZH_CN: Map<String, String> = EN + mapOf(
        "done" to "完成", "close" to "关闭", "cancel" to "取消", "save" to "保存", "delete" to "删除",
        "copy" to "复制", "duplicate" to "副本", "add" to "添加", "download" to "下载", "select" to "选择",
        "settings" to "设置", "language" to "语言", "dark_mode" to "深色模式", "back" to "返回",
        "undo" to "撤销", "redo" to "重做", "new_note" to "新建笔记", "import_pdf" to "导入PDF",
        "cloud_sync" to "云同步", "backup" to "备份", "restore" to "恢复",
        "search_placeholder" to "搜索标题、PDF文字、手写内容...", "all" to "全部", "add_folder" to "新建文件夹",
        "empty_notes_title" to "暂无笔记", "create_new_note" to "新建笔记", "open_pdf" to "导入PDF",
        "new_note_title" to "新建笔记", "title" to "标题", "paper_size" to "纸张大小", "orientation" to "方向",
        "portrait" to "纵向", "landscape" to "横向", "template" to "模板", "paper_color" to "纸色",
        "folder" to "文件夹", "none" to "无", "create_and_open" to "创建并打开",
        "tool_PEN" to "画笔", "tool_HIGHLIGHTER" to "荧光笔", "tool_ERASER" to "橡皮擦", "tool_LASSO" to "套索",
        "tool_LASSO_RECT" to "矩形选择", "tool_TEXT" to "文本", "tool_TAPE" to "遮挡胶带", "tool_LASER" to "激光笔",
        "tool_HAND" to "移动", "pen_FOUNTAIN" to "钢笔", "pen_BALLPOINT" to "圆珠笔", "pen_BRUSH" to "毛笔",
        "pen_PENCIL" to "铅笔", "pen_HIGHLIGHTER" to "荧光笔", "line_SOLID" to "实线", "line_DASHED" to "虚线",
        "line_DOTTED" to "点线", "stabilizer_badge" to "防抖", "zoom_box" to "放大框", "guide" to "参考线",
        "ruler" to "直尺", "timer" to "计时器", "margin_expand" to "扩展边距", "smart_paste" to "智能粘贴",
        "image" to "图片", "sticker" to "贴纸", "fit_screen" to "适应屏幕", "tab_pen_color" to "画笔与颜色",
        "tab_input_stab" to "防抖与输入", "tab_general" to "常规", "tab_tool_order" to "工具顺序",
        "tab_sync" to "同步", "tab_update" to "更新", "zoom_lock" to "缩放锁定（固定页宽）",
        "bottom_toolbar" to "底部工具栏（单手模式）", "export_title" to "高清导出", "highlight" to "高亮",
        "underline" to "下划线", "dict_search" to "词典查询"
    )

    private val ZH_TW: Map<String, String> = EN + mapOf(
        "done" to "完成", "close" to "關閉", "cancel" to "取消", "save" to "儲存", "delete" to "刪除",
        "copy" to "複製", "duplicate" to "複製", "add" to "新增", "download" to "下載", "select" to "選取",
        "settings" to "設定", "language" to "語言", "dark_mode" to "深色模式", "back" to "返回",
        "undo" to "復原", "redo" to "重做", "new_note" to "新增筆記", "import_pdf" to "匯入PDF",
        "cloud_sync" to "雲端同步", "backup" to "備份", "restore" to "還原",
        "search_placeholder" to "搜尋標題、PDF文字、手寫內容...", "all" to "全部", "add_folder" to "新增資料夾",
        "empty_notes_title" to "尚無筆記", "create_new_note" to "新增筆記", "open_pdf" to "匯入PDF",
        "new_note_title" to "新增筆記", "title" to "標題", "paper_size" to "紙張大小", "orientation" to "方向",
        "portrait" to "直向", "landscape" to "橫向", "template" to "範本", "paper_color" to "紙色",
        "folder" to "資料夾", "none" to "無", "create_and_open" to "建立並開啟",
        "tool_PEN" to "畫筆", "tool_HIGHLIGHTER" to "螢光筆", "tool_ERASER" to "橡皮擦", "tool_LASSO" to "套索",
        "tool_LASSO_RECT" to "矩形選取", "tool_TEXT" to "文字", "tool_TAPE" to "遮擋膠帶", "tool_LASER" to "雷射筆",
        "tool_HAND" to "移動", "pen_FOUNTAIN" to "鋼筆", "pen_BALLPOINT" to "原子筆", "pen_BRUSH" to "毛筆",
        "pen_PENCIL" to "鉛筆", "pen_HIGHLIGHTER" to "螢光筆", "line_SOLID" to "實線", "line_DASHED" to "虛線",
        "line_DOTTED" to "點線", "stabilizer_badge" to "防抖", "zoom_box" to "放大框", "guide" to "格線",
        "ruler" to "直尺", "timer" to "計時器", "margin_expand" to "擴展邊距", "smart_paste" to "智慧貼上",
        "image" to "圖片", "sticker" to "貼紙", "fit_screen" to "符合畫面", "tab_pen_color" to "畫筆與顏色",
        "tab_input_stab" to "防抖與輸入", "tab_general" to "一般", "tab_tool_order" to "工具順序",
        "tab_sync" to "同步", "tab_update" to "更新", "zoom_lock" to "縮放鎖定（固定頁寬）",
        "bottom_toolbar" to "底部工具列（單手模式）", "export_title" to "高畫質匯出", "highlight" to "螢光標記",
        "underline" to "底線", "dict_search" to "字典查詢"
    )

    private val KO: Map<String, String> = EN + mapOf(
        "done" to "완료", "close" to "닫기", "cancel" to "취소", "save" to "저장", "delete" to "삭제",
        "copy" to "복사", "duplicate" to "복제", "add" to "추가", "download" to "다운로드", "select" to "선택",
        "settings" to "설정", "language" to "언어", "dark_mode" to "다크 모드", "back" to "뒤로",
        "undo" to "실행 취소", "redo" to "다시 실행", "new_note" to "새 노트", "import_pdf" to "PDF 가져오기",
        "cloud_sync" to "클라우드 동기화", "backup" to "백업", "restore" to "복원",
        "search_placeholder" to "제목, PDF 텍스트, 필기 검색...", "all" to "전체", "add_folder" to "폴더 추가",
        "empty_notes_title" to "노트가 없습니다", "create_new_note" to "새 노트 만들기", "open_pdf" to "PDF 가져오기",
        "new_note_title" to "새 노트 만들기", "title" to "제목", "paper_size" to "용지 크기", "orientation" to "방향",
        "portrait" to "세로", "landscape" to "가로", "template" to "템플릿", "paper_color" to "용지 색상",
        "folder" to "폴더", "none" to "없음", "create_and_open" to "만들고 열기",
        "tool_PEN" to "펜", "tool_HIGHLIGHTER" to "형광펜", "tool_ERASER" to "지우개", "tool_LASSO" to "올가미",
        "tool_LASSO_RECT" to "사각 선택", "tool_TEXT" to "텍스트", "tool_TAPE" to "암기 테이프", "tool_LASER" to "레이저",
        "tool_HAND" to "이동", "pen_FOUNTAIN" to "만년필", "pen_BALLPOINT" to "볼펜", "pen_BRUSH" to "붓펜",
        "pen_PENCIL" to "연필", "pen_HIGHLIGHTER" to "형광펜", "line_SOLID" to "실선", "line_DASHED" to "파선",
        "line_DOTTED" to "점선", "stabilizer_badge" to "보정", "zoom_box" to "확대창", "guide" to "가이드",
        "ruler" to "자", "timer" to "타이머", "margin_expand" to "여백 확장", "smart_paste" to "스마트 붙여넣기",
        "image" to "이미지", "sticker" to "스티커", "fit_screen" to "화면 맞춤", "tab_pen_color" to "펜·색상",
        "tab_input_stab" to "보정·입력", "tab_general" to "일반", "tab_tool_order" to "도구 순서",
        "tab_sync" to "동기화", "tab_update" to "업데이트", "zoom_lock" to "확대 고정 (가로 맞춤)",
        "bottom_toolbar" to "하단 툴바 (한손 모드)", "export_title" to "고화질 내보내기", "highlight" to "하이라이트",
        "underline" to "밑줄", "dict_search" to "사전 검색"
    )

    private val ES: Map<String, String> = EN + mapOf(
        "done" to "Listo", "close" to "Cerrar", "cancel" to "Cancelar", "save" to "Guardar", "delete" to "Eliminar",
        "copy" to "Copiar", "duplicate" to "Duplicar", "add" to "Añadir", "download" to "Descargar", "select" to "Seleccionar",
        "settings" to "Ajustes", "language" to "Idioma", "dark_mode" to "Modo oscuro", "back" to "Atrás",
        "undo" to "Deshacer", "redo" to "Rehacer", "new_note" to "Nueva nota", "import_pdf" to "Importar PDF",
        "cloud_sync" to "Sincronizar", "backup" to "Respaldo", "restore" to "Restaurar",
        "search_placeholder" to "Buscar títulos, PDF y notas...", "all" to "Todos", "add_folder" to "Nueva carpeta",
        "tool_PEN" to "Lápiz", "tool_HIGHLIGHTER" to "Resaltador", "tool_ERASER" to "Borrador", "tool_LASSO" to "Lazo",
        "tool_TEXT" to "Texto", "tool_TAPE" to "Cinta", "tool_LASER" to "Láser", "tool_HAND" to "Mover",
        "tab_pen_color" to "Lápiz y Color", "tab_input_stab" to "Estabilización", "tab_general" to "General",
        "zoom_lock" to "Bloqueo de zoom", "bottom_toolbar" to "Barra inferior", "export_title" to "Exportar HD"
    )

    private val FR: Map<String, String> = EN + mapOf(
        "done" to "Terminé", "close" to "Fermer", "cancel" to "Annuler", "save" to "Enregistrer", "delete" to "Supprimer",
        "copy" to "Copier", "duplicate" to "Dupliquer", "add" to "Ajouter", "download" to "Télécharger", "select" to "Sélectionner",
        "settings" to "Paramètres", "language" to "Langue", "dark_mode" to "Mode sombre", "back" to "Retour",
        "undo" to "Annuler", "redo" to "Rétablir", "new_note" to "Nouvelle note", "import_pdf" to "Importer PDF",
        "cloud_sync" to "Synchro Cloud", "backup" to "Sauvegarde", "restore" to "Restaurer",
        "search_placeholder" to "Rechercher titres, PDF et notes...", "all" to "Tout", "add_folder" to "Nouveau dossier",
        "tool_PEN" to "Stylo", "tool_HIGHLIGHTER" to "Surligneur", "tool_ERASER" to "Gomme", "tool_LASSO" to "Lasso",
        "tool_TEXT" to "Texte", "tool_TAPE" to "Ruban", "tool_LASER" to "Laser", "tool_HAND" to "Déplacer",
        "tab_pen_color" to "Stylo & Couleur", "tab_input_stab" to "Stabilisation", "tab_general" to "Général",
        "zoom_lock" to "Verrouillage zoom", "bottom_toolbar" to "Barre en bas", "export_title" to "Exporter HD"
    )

    private val DE: Map<String, String> = EN + mapOf(
        "done" to "Fertig", "close" to "Schließen", "cancel" to "Abbrechen", "save" to "Speichern", "delete" to "Löschen",
        "copy" to "Kopieren", "duplicate" to "Duplizieren", "add" to "Hinzufügen", "download" to "Herunterladen", "select" to "Auswählen",
        "settings" to "Einstellungen", "language" to "Sprache", "dark_mode" to "Dunkelmodus", "back" to "Zurück",
        "undo" to "Rückgängig", "redo" to "Wiederholen", "new_note" to "Neue Notiz", "import_pdf" to "PDF importieren",
        "cloud_sync" to "Cloud-Sync", "backup" to "Sicherung", "restore" to "Wiederherstellen",
        "search_placeholder" to "Titel, PDF und Notizen durchsuchen...", "all" to "Alle", "add_folder" to "Neuer Ordner",
        "tool_PEN" to "Stift", "tool_HIGHLIGHTER" to "Marker", "tool_ERASER" to "Radierer", "tool_LASSO" to "Lasso",
        "tool_TEXT" to "Text", "tool_TAPE" to "Abdeckband", "tool_LASER" to "Laser", "tool_HAND" to "Bewegen",
        "tab_pen_color" to "Stift & Farbe", "tab_input_stab" to "Stabilisierung", "tab_general" to "Allgemein",
        "zoom_lock" to "Zoom-Sperre", "bottom_toolbar" to "Untere Leiste", "export_title" to "HD-Export"
    )
}
