import type { AppLanguage } from '../types/models';

export const APP_LANGUAGE_LIST: { id: AppLanguage; label: string }[] = [
  { id: 'SYSTEM', label: 'システム設定 / Auto' },
  { id: 'JA', label: '日本語' },
  { id: 'EN', label: 'English' },
  { id: 'ZH_CN', label: '简体中文' },
  { id: 'ZH_TW', label: '繁體中文' },
  { id: 'KO', label: '한국어' },
  { id: 'ES', label: 'Español' },
  { id: 'FR', label: 'Français' },
  { id: 'DE', label: 'Deutsch' },
];

type EffectiveLang = Exclude<AppLanguage, 'SYSTEM'>;

export function resolveLanguage(pref: AppLanguage | undefined): EffectiveLang {
  if (pref && pref !== 'SYSTEM') return pref;
  const nav = (typeof navigator !== 'undefined' ? navigator.language : 'ja').toLowerCase();
  if (nav.startsWith('ja')) return 'JA';
  if (nav.startsWith('zh-tw') || nav.startsWith('zh-hk') || nav.startsWith('zh-hant')) return 'ZH_TW';
  if (nav.startsWith('zh')) return 'ZH_CN';
  if (nav.startsWith('ko')) return 'KO';
  if (nav.startsWith('es')) return 'ES';
  if (nav.startsWith('fr')) return 'FR';
  if (nav.startsWith('de')) return 'DE';
  return 'EN';
}

const DICT: Record<EffectiveLang, Record<string, string>> = {
  JA: {
    newNote: '新規ノート',
    importPdf: 'PDF読込',
    cloudSync: 'クラウド同期',
    backup: 'バックアップ',
    restore: '復元',
    searchPlaceholder: 'ノート名・PDF内テキスト・テキストボックスを一括検索...',
    all: 'すべて',
    addFolder: 'フォルダ追加',
    language: '言語 / Language',
    close: '閉じる',
    cancel: 'キャンセル',
    save: '保存',
  },
  EN: {
    newNote: 'New Note',
    importPdf: 'Import PDF',
    cloudSync: 'Cloud Sync',
    backup: 'Backup',
    restore: 'Restore',
    searchPlaceholder: 'Search titles, PDF text, and text boxes...',
    all: 'All',
    addFolder: 'Add Folder',
    language: 'Language',
    close: 'Close',
    cancel: 'Cancel',
    save: 'Save',
  },
  ZH_CN: {
    newNote: '新建笔记',
    importPdf: '导入PDF',
    cloudSync: '云同步',
    backup: '备份',
    restore: '恢复',
    searchPlaceholder: '搜索笔记标题、PDF文字、文本框...',
    all: '全部',
    addFolder: '新建文件夹',
    language: '语言 / Language',
    close: '关闭',
    cancel: '取消',
    save: '保存',
  },
  ZH_TW: {
    newNote: '新增筆記',
    importPdf: '匯入PDF',
    cloudSync: '雲端同步',
    backup: '備份',
    restore: '還原',
    searchPlaceholder: '搜尋筆記標題、PDF文字、文字方塊...',
    all: '全部',
    addFolder: '新增資料夾',
    language: '語言 / Language',
    close: '關閉',
    cancel: '取消',
    save: '儲存',
  },
  KO: {
    newNote: '새 노트',
    importPdf: 'PDF 가져오기',
    cloudSync: '클라우드 동기화',
    backup: '백업',
    restore: '복원',
    searchPlaceholder: '노트 제목, PDF 텍스트, 텍스트 상자 검색...',
    all: '전체',
    addFolder: '폴더 추가',
    language: '언어 / Language',
    close: '닫기',
    cancel: '취소',
    save: '저장',
  },
  ES: {
    newNote: 'Nueva nota',
    importPdf: 'Importar PDF',
    cloudSync: 'Sincronizar',
    backup: 'Respaldo',
    restore: 'Restaurar',
    searchPlaceholder: 'Buscar títulos, texto PDF y cuadros de texto...',
    all: 'Todos',
    addFolder: 'Nueva carpeta',
    language: 'Idioma',
    close: 'Cerrar',
    cancel: 'Cancelar',
    save: 'Guardar',
  },
  FR: {
    newNote: 'Nouvelle note',
    importPdf: 'Importer PDF',
    cloudSync: 'Synchro Cloud',
    backup: 'Sauvegarde',
    restore: 'Restaurer',
    searchPlaceholder: 'Rechercher titres, texte PDF et zones de texte...',
    all: 'Tout',
    addFolder: 'Nouveau dossier',
    language: 'Langue',
    close: 'Fermer',
    cancel: 'Annuler',
    save: 'Enregistrer',
  },
  DE: {
    newNote: 'Neue Notiz',
    importPdf: 'PDF importieren',
    cloudSync: 'Cloud-Sync',
    backup: 'Sicherung',
    restore: 'Wiederherstellen',
    searchPlaceholder: 'Titel, PDF-Text und Textfelder durchsuchen...',
    all: 'Alle',
    addFolder: 'Neuer Ordner',
    language: 'Sprache',
    close: 'Schließen',
    cancel: 'Abbrechen',
    save: 'Speichern',
  },
};

export function tr(pref: AppLanguage | undefined, key: string): string {
  const lang = resolveLanguage(pref);
  return DICT[lang]?.[key] ?? DICT.JA[key] ?? key;
}
