import Foundation

struct AppStrings {
    static func resolved(_ lang: AppLanguage) -> AppLanguage {
        if lang != .SYSTEM { return lang }
        let code = (Locale.preferredLanguages.first ?? "ja").lowercased()
        if code.hasPrefix("ja") { return .JA }
        if code.hasPrefix("zh-hant") || code.hasPrefix("zh-tw") || code.hasPrefix("zh-hk") { return .ZH_TW }
        if code.hasPrefix("zh") { return .ZH_CN }
        if code.hasPrefix("ko") { return .KO }
        if code.hasPrefix("es") { return .ES }
        if code.hasPrefix("fr") { return .FR }
        if code.hasPrefix("de") { return .DE }
        return .EN
    }

    static func tr(_ key: String, _ lang: AppLanguage) -> String {
        let r = resolved(lang)
        return table[r]?[key] ?? table[.JA]?[key] ?? key
    }

    private static let table: [AppLanguage: [String: String]] = [
        .JA: [
            "documents": "書類",
            "new_ellipsis": "新規...",
            "new_note": "新規ノート",
            "add_folder": "新規フォルダ",
            "import_pdf": "アップロード",
            "sort_date": "日付",
            "sort_name": "名前",
            "sort_type": "タイプ",
            "search_placeholder": "ノート・PDF・手書き文字を検索...",
            "folder": "フォルダ",
            "change_folder_color": "フォルダの色",
            "create": "作成",
            "cancel": "キャンセル",
            "close": "閉じる",
            "delete": "削除",
            "rename": "名前を変更",
            "pin": "お気に入り",
            "cover": "表紙",
            "no_cover": "表紙なし",
            "paper": "用紙",
            "size": "サイズ",
            "color": "カラー",
            "none": "なし",
            "settings": "設定",
            "cloud_sync": "クラウド同期",
            "language": "言語",
            "dark_mode": "ダークモード",
            "export": "書き出し",
            "undo": "戻す",
            "redo": "進む",
            "zoom_box": "拡大筆記",
            "dual_view": "2画面分割",
            "read_only": "閲覧専用",
            "presentation": "プレゼン",
            "ocr_search": "文字認識",
            "update": "アップデート",
            "tool_PEN": "ペン",
            "tool_HIGHLIGHTER": "マーカー",
            "tool_SHAPE": "図形",
            "tool_ERASER": "消しゴム",
            "tool_LASSO": "投げ縄",
            "tool_TEXT": "テキスト",
            "tool_TAPE": "暗記シート",
            "tool_LASER": "レーザー",
            "tool_HAND": "移動",
            "pen_FOUNTAIN": "万年筆",
            "pen_BALLPOINT": "ボールペン",
            "pen_BRUSH": "筆ペン",
            "pen_PENCIL": "えんぴつ",
            "pen_HIGHLIGHTER": "蛍光マーカー",
        ],
        .EN: [
            "documents": "Documents",
            "new_ellipsis": "New...",
            "new_note": "New Notebook",
            "add_folder": "New Folder",
            "import_pdf": "Upload",
            "sort_date": "Date",
            "sort_name": "Name",
            "sort_type": "Type",
            "search_placeholder": "Search notes, PDF & handwriting...",
            "folder": "Folder",
            "change_folder_color": "Folder Color",
            "create": "Create",
            "cancel": "Cancel",
            "close": "Close",
            "delete": "Delete",
            "rename": "Rename",
            "pin": "Favorite",
            "cover": "Cover",
            "no_cover": "No Cover",
            "paper": "Paper",
            "size": "Size",
            "color": "Color",
            "none": "None",
            "settings": "Settings",
            "cloud_sync": "Cloud Sync",
            "language": "Language",
            "dark_mode": "Dark Mode",
            "export": "Export",
            "undo": "Undo",
            "redo": "Redo",
            "zoom_box": "Zoom Box",
            "dual_view": "Split View",
            "read_only": "Read-Only",
            "presentation": "Present",
            "ocr_search": "OCR",
            "update": "Updates",
            "tool_PEN": "Pen",
            "tool_HIGHLIGHTER": "Highlighter",
            "tool_SHAPE": "Shape",
            "tool_ERASER": "Eraser",
            "tool_LASSO": "Lasso",
            "tool_TEXT": "Text",
            "tool_TAPE": "Tape",
            "tool_LASER": "Laser",
            "tool_HAND": "Hand",
            "pen_FOUNTAIN": "Fountain",
            "pen_BALLPOINT": "Ballpoint",
            "pen_BRUSH": "Brush",
            "pen_PENCIL": "Pencil",
            "pen_HIGHLIGHTER": "Highlighter",
        ],
        .ZH_CN: [
            "documents": "文档", "new_ellipsis": "新建...", "new_note": "新建笔记本", "add_folder": "新建文件夹",
            "import_pdf": "上传", "sort_date": "日期", "sort_name": "名称", "sort_type": "类型",
            "search_placeholder": "搜索笔记、PDF和手写文字...", "create": "创建", "cancel": "取消", "close": "关闭",
            "delete": "删除", "settings": "设置", "cloud_sync": "云同步", "cover": "封面", "paper": "纸张",
        ],
        .ZH_TW: [
            "documents": "文件", "new_ellipsis": "新增...", "new_note": "新增筆記本", "add_folder": "新增資料夾",
            "import_pdf": "上傳", "sort_date": "日期", "sort_name": "名稱", "sort_type": "類型",
            "search_placeholder": "搜尋筆記、PDF與手寫文字...", "create": "建立", "cancel": "取消", "close": "關閉",
            "delete": "刪除", "settings": "設定", "cloud_sync": "雲端同步", "cover": "封面", "paper": "紙張",
        ],
        .KO: [
            "documents": "문서", "new_ellipsis": "새로 만들기...", "new_note": "새 노트", "add_folder": "새 폴더",
            "import_pdf": "업로드", "sort_date": "날짜", "sort_name": "이름", "sort_type": "유형",
            "search_placeholder": "노트, PDF, 필기 검색...", "create": "만들기", "cancel": "취소", "close": "닫기",
            "delete": "삭제", "settings": "설정", "cloud_sync": "클라우드 동기화", "cover": "표지", "paper": "용지",
        ],
        .ES: [
            "documents": "Documentos", "new_ellipsis": "Nuevo...", "new_note": "Nuevo cuaderno", "add_folder": "Nueva carpeta",
            "import_pdf": "Subir", "sort_date": "Fecha", "sort_name": "Nombre", "sort_type": "Tipo",
            "search_placeholder": "Buscar notas, PDF y escritura...", "create": "Crear", "cancel": "Cancelar", "close": "Cerrar",
            "delete": "Eliminar", "settings": "Ajustes", "cloud_sync": "Sincronizar", "cover": "Portada", "paper": "Papel",
        ],
        .FR: [
            "documents": "Documents", "new_ellipsis": "Nouveau...", "new_note": "Nouveau cahier", "add_folder": "Nouveau dossier",
            "import_pdf": "Importer", "sort_date": "Date", "sort_name": "Nom", "sort_type": "Type",
            "search_placeholder": "Rechercher notes, PDF...", "create": "Créer", "cancel": "Annuler", "close": "Fermer",
            "delete": "Supprimer", "settings": "Réglages", "cloud_sync": "Synchro", "cover": "Couverture", "paper": "Papier",
        ],
        .DE: [
            "documents": "Dokumente", "new_ellipsis": "Neu...", "new_note": "Neues Notizbuch", "add_folder": "Neuer Ordner",
            "import_pdf": "Hochladen", "sort_date": "Datum", "sort_name": "Name", "sort_type": "Typ",
            "search_placeholder": "Notizen, PDF & Handschrift suchen...", "create": "Erstellen", "cancel": "Abbrechen", "close": "Schließen",
            "delete": "Löschen", "settings": "Einstellungen", "cloud_sync": "Cloud-Sync", "cover": "Einband", "paper": "Papier",
        ],
    ]
}
