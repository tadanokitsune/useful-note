// 100% JSON-compatible with Kotlin Multiplatform :shared models (Android <-> Web seamless sync)

export type ActiveTool =
  | 'PEN'
  | 'HIGHLIGHTER'
  | 'SHAPE'
  | 'ERASER'
  | 'LASSO'
  | 'TEXT'
  | 'TAPE'
  | 'LASER'
  | 'HAND';

export type ShapeToolMode = 'LINE_CURVE_ARROW' | 'CURVE' | 'RECTANGLE' | 'ELLIPSE';
export type ShapeArrowMode = 'NONE' | 'END' | 'BOTH';
export type MathCurvePreset =
  | 'PARABOLA'
  | 'CUBIC'
  | 'QUARTIC'
  | 'SIN'
  | 'COS'
  | 'TAN'
  | 'EXPONENTIAL'
  | 'LOGARITHMIC'
  | 'RECIPROCAL'
  | 'SQRT'
  | 'GAUSSIAN'
  | 'SMOOTH_FREE';

export const MATH_CURVE_PRESETS: { id: MathCurvePreset; shortLabelJa: string; detailJa: string }[] = [
  { id: 'PARABOLA', shortLabelJa: '二次関数 x²', detailJa: '放物線（下に凸 / 上に凸）' },
  { id: 'CUBIC', shortLabelJa: '三次関数 x³', detailJa: 'S字・変曲点あり' },
  { id: 'QUARTIC', shortLabelJa: '四次関数 x⁴', detailJa: 'W字 / M字グラフ' },
  { id: 'SIN', shortLabelJa: 'sin x', detailJa: 'サイン波（1周期）' },
  { id: 'COS', shortLabelJa: 'cos x', detailJa: 'コサイン波（1周期）' },
  { id: 'TAN', shortLabelJa: 'tan x', detailJa: 'タンジェント曲線' },
  { id: 'EXPONENTIAL', shortLabelJa: '指数関数 aˣ', detailJa: '急上昇・減衰カーブ' },
  { id: 'LOGARITHMIC', shortLabelJa: '対数関数 log x', detailJa: '急立ち上がり→緩やか' },
  { id: 'RECIPROCAL', shortLabelJa: '反比例 1/x', detailJa: '双曲線（漸近線）' },
  { id: 'SQRT', shortLabelJa: '平方根 √x', detailJa: '横向き放物線の半枝' },
  { id: 'GAUSSIAN', shortLabelJa: '正規分布', detailJa: '釣鐘型（ガウス曲線）' },
  { id: 'SMOOTH_FREE', shortLabelJa: '自由曲線', detailJa: '手書きを滑らかに補正' },
];
export type HomeItemSize = 'SMALL' | 'MEDIUM' | 'LARGE';

export type PenType = 'FOUNTAIN' | 'BALLPOINT' | 'BRUSH' | 'PENCIL' | 'HIGHLIGHTER';

export type StrokeLineStyle = 'SOLID' | 'DASHED' | 'DOTTED';

export type EraserMode = 'STROKE' | 'PARTIAL_ROUNDED' | 'PARTIAL_EXACT' | 'HIGHLIGHTER_ONLY';

export type LassoMode = 'FREEHAND' | 'RECTANGLE';

export type InputMode = 'AUTO' | 'FINGER' | 'STYLUS';

export type FingerRole =
  | 'SCROLL_ONLY'
  | 'SCROLL_AND_LONG_PRESS_TEXT'
  | 'LASSO_SELECT'
  | 'DRAW';

export type StabilizationLevel = 'OFF' | 'LOW' | 'MEDIUM' | 'HIGH' | 'MAX' | 'CUSTOM';

export type WritingGuideStyle = 'NONE' | 'QUAD_BOX' | 'HORIZONTAL_LINE' | 'VERTICAL_LINE';

export type PaperSize = 'A4' | 'B5' | 'A5' | 'LETTER' | 'SQUARE';
export type PaperOrientation = 'PORTRAIT' | 'LANDSCAPE';
export type PaperTemplate = 'BLANK' | 'RULED_7MM' | 'GRID_5MM' | 'DOT_5MM' | 'CORNELL';
export type PaperBackgroundColor = 'WHITE' | 'CREAM' | 'DARK' | 'WARM_GRID';

export interface StrokePoint {
  x: number;
  y: number;
  pressure: number;
  width: number;
  timestampMs: number;
}

export interface RectBounds {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

export interface Stroke {
  id: string;
  penType: PenType;
  colorArgb: number;
  baseWidth: number;
  alpha: number;
  points: StrokePoint[];
  isShapeSnapped?: boolean;
  shapeLabel?: string | null;
  groupId?: string | null;
  lineStyle?: StrokeLineStyle;
  fillAlpha?: number;
}

export interface PastedImage {
  id: string;
  fileName: string;
  x: number;
  y: number;
  width: number;
  height: number;
  rotationDeg?: number;
  groupId?: string | null;
  zIndex?: number;
  dataUrl?: string; // Web convenience cache (stripped or kept alongside blob store)
}

export interface TextStyleSpan {
  start: number;
  end: number;
  fontFamily?: 'SYSTEM' | 'SERIF' | 'ROUNDED' | 'MONOSPACE';
  fontSizePt?: number;
  colorArgb?: number;
  isBold?: boolean;
  isItalic?: boolean;
  isUnderline?: boolean;
}

export interface TextBoxItem {
  id: string;
  text: string;
  x: number;
  y: number;
  fontSizePt: number;
  colorArgb: number;
  maxWidthPt?: number;
  fontFamily?: 'SYSTEM' | 'SERIF' | 'ROUNDED' | 'MONOSPACE';
  isBold?: boolean;
  isItalic?: boolean;
  isUnderline?: boolean;
  textAlign?: 'LEFT' | 'CENTER' | 'RIGHT';
  listStyle?: 'NONE' | 'BULLET' | 'NUMBERED' | 'CHECKLIST';
  spans?: TextStyleSpan[];
  isVertical?: boolean;
  linkUrl?: string | null;
  groupId?: string | null;
  zIndex?: number;
}

export interface MaskTapeItem {
  id: string;
  x: number;
  y: number;
  width: number;
  height: number;
  colorArgb?: number;
  isRevealed?: boolean;
}

export interface PageData {
  id: string;
  widthPt: number;
  heightPt: number;
  template: PaperTemplate;
  backgroundColor: PaperBackgroundColor;
  pdfFileName?: string | null;
  pdfPageIndex?: number | null;
  strokes: Stroke[];
  images: PastedImage[];
  textBoxes: TextBoxItem[];
  maskTapes: MaskTapeItem[];
  bookmarkLabel?: string | null;
  recognizedText?: string | null;
}

export type CoverTemplate =
  | 'KRAFT_BLUE'
  | 'CLASSIC_NAVY'
  | 'SAGE_MINIMAL'
  | 'BLUSH_CORAL'
  | 'MIDNIGHT_SLATE'
  | 'SKY_BLUE'
  | 'WARM_CREAM'
  | 'LAVENDER_SOFT';

export const COVER_TEMPLATES: Record<
  CoverTemplate,
  { labelJa: string; baseHex: string; spineHex: string; accentHex: string; isDark: boolean }
> = {
  KRAFT_BLUE: { labelJa: 'クラフト', baseHex: '#b09e88', spineHex: '#7cb7f2', accentHex: '#8c7b67', isDark: false },
  CLASSIC_NAVY: { labelJa: 'ネイビー', baseHex: '#1e3a5f', spineHex: '#132640', accentHex: '#d4af37', isDark: true },
  SAGE_MINIMAL: { labelJa: 'セージ', baseHex: '#8fa998', spineHex: '#6b8574', accentHex: '#f4f1ea', isDark: false },
  BLUSH_CORAL: { labelJa: 'コーラル', baseHex: '#e6a4a0', spineHex: '#d17d78', accentHex: '#fff5f5', isDark: false },
  MIDNIGHT_SLATE: { labelJa: 'ミッドナイト', baseHex: '#232732', spineHex: '#12151c', accentHex: '#94a3b8', isDark: true },
  SKY_BLUE: { labelJa: 'スカイブルー', baseHex: '#93c5fd', spineHex: '#3b82f6', accentHex: '#ffffff', isDark: false },
  WARM_CREAM: { labelJa: 'クリーム', baseHex: '#f5efe6', spineHex: '#d97757', accentHex: '#b08968', isDark: false },
  LAVENDER_SOFT: { labelJa: 'ラベンダー', baseHex: '#c4b5fd', spineHex: '#7c3aed', accentHex: '#f5f3ff', isDark: false },
};

export interface Notebook {
  id: string;
  title: string;
  createdAt: number;
  updatedAt: number;
  defaultPaperSize: PaperSize;
  defaultOrientation: PaperOrientation;
  defaultTemplate: PaperTemplate;
  defaultBackgroundColor: PaperBackgroundColor;
  folderName: string;
  isPinned: boolean;
  coverTemplate?: CoverTemplate | null;
  coverImageFileName?: string | null;
  pages: PageData[];
}

export interface StickerItem {
  id: string;
  name: string;
  category: string;
  widthPt: number;
  heightPt: number;
  strokes: Stroke[];
  textBoxes: TextBoxItem[];
  createdAt: number;
}

export interface StabilizationConfig {
  level: StabilizationLevel;
  smoothingStrength: number;
  jitterFilterStrength: number;
  tailFlickCorrection: boolean;
  tailFlickStrength: number;
  cornerPreservation: number;
  velocityWidthDynamics: number;
  pressureSensitivity?: number;
}

export interface PenQuickBarConfig {
  widthPresets: number[];
  selectedWidthIndex: number;
  paletteColors: number[];
  presetColors?: (number | null)[];
  presetLineStyles?: StrokeLineStyle[];
}

export interface PenSettings {
  penType: PenType;
  colorArgb: number;
  widthPt: number;
  alpha: number;
  lineStyle: StrokeLineStyle;
}

export interface HighlighterSettings {
  colorArgb: number;
  widthPt: number;
  alpha: number;
  straightLineMode: boolean;
}

export type AppLanguage =
  | 'SYSTEM'
  | 'JA'
  | 'EN'
  | 'ZH_CN'
  | 'ZH_TW'
  | 'KO'
  | 'ES'
  | 'FR'
  | 'DE';

export type GestureAction =
  | 'NONE'
  | 'UNDO'
  | 'REDO'
  | 'FIT_ZOOM'
  | 'TOGGLE_ERASER'
  | 'TOGGLE_LASSO';

export interface AppPreferences {
  appLanguage?: AppLanguage;
  inputMode: InputMode;
  fingerRole: FingerRole;
  zoomLockEnabled: boolean;
  stabilization: StabilizationConfig;
  penStabilizations: Partial<Record<PenType, StabilizationConfig>>;
  holdToSnapEnabled: boolean;
  holdToSnapDelayMs: number;
  scratchToEraseEnabled?: boolean;
  autoFillClosedShapes: boolean;
  lassoRequireFullEnclosure?: boolean;
  homeItemSize?: HomeItemSize;
  twoFingerTapAction?: GestureAction;
  threeFingerTapAction?: GestureAction;
  threeFingerSwipeLeftAction?: GestureAction;
  threeFingerSwipeRightAction?: GestureAction;
  darkMode: boolean;
  bottomToolbarMode: boolean;
  pageScrollDirection?: 'VERTICAL' | 'HORIZONTAL' | 'SINGLE';
  toolOrder: ActiveTool[];
  hiddenTools?: ActiveTool[];
  customFolders: string[];
  notebookOrder?: string[];
  folderColors?: Record<string, number>;
  deletedNotebookIds?: Record<string, number>;
  cloudSyncFolderName?: string;
  lastCloudSyncAt?: number;
  lastCloudSyncSummary?: string;
  defaultPaperSize: PaperSize;
  defaultPaperTemplate: PaperTemplate;
  defaultPaperBg: PaperBackgroundColor;
  customColors: number[];
  penBarConfigs: Partial<Record<PenType, PenQuickBarConfig>>;
}

export const FOLDER_COLOR_PALETTE: { labelJa: string; argb: number; topHex: string; bottomHex: string }[] = [
  { labelJa: 'スカイブルー', argb: 0xff39b8f5 | 0, topHex: '#5fd0ff', bottomHex: '#39b8f5' },
  { labelJa: 'ブルー', argb: 0xff3b82f6 | 0, topHex: '#60a5fa', bottomHex: '#2563eb' },
  { labelJa: 'ミント', argb: 0xff10b981 | 0, topHex: '#34d399', bottomHex: '#059669' },
  { labelJa: 'イエロー', argb: 0xfff59e0b | 0, topHex: '#fcd34d', bottomHex: '#f59e0b' },
  { labelJa: 'コーラル', argb: 0xfff43f5e | 0, topHex: '#fda4af', bottomHex: '#fb7185' },
  { labelJa: 'ラベンダー', argb: 0xff8b5cf6 | 0, topHex: '#c4b5fd', bottomHex: '#8b5cf6' },
  { labelJa: 'オレンジ', argb: 0xfff97316 | 0, topHex: '#fdba74', bottomHex: '#f97316' },
  { labelJa: 'スレート', argb: 0xff64748b | 0, topHex: '#94a3b8', bottomHex: '#64748b' },
];

export interface RecognizedShapeDto {
  kind: string;
  labelJa: string;
  isClosed: boolean;
  points: StrokePoint[];
  vertices: { x: number; y: number }[];
  startX: number;
  startY: number;
  controlX: number;
  controlY: number;
  baseWidth: number;
  originalEndX: number;
  originalEndY: number;
  basePoints: StrokePoint[];
}

export interface LassoSelectionDto {
  strokeIds: string[];
  imageIds: string[];
  textBoxIds: string[];
  bounds?: RectBounds | null;
  regionBounds?: RectBounds | null;
}

export const PEN_META: Record<
  PenType,
  { labelJa: string; minW: number; maxW: number; defaultW: number; defaultAlpha: number }
> = {
  FOUNTAIN: { labelJa: '万年筆', minW: 0.5, maxW: 12, defaultW: 2.0, defaultAlpha: 1.0 },
  BALLPOINT: { labelJa: 'ボールペン', minW: 0.5, maxW: 12, defaultW: 1.6, defaultAlpha: 1.0 },
  BRUSH: { labelJa: '筆ペン', minW: 1.0, maxW: 20, defaultW: 4.5, defaultAlpha: 1.0 },
  PENCIL: { labelJa: 'えんぴつ', minW: 0.5, maxW: 10, defaultW: 1.8, defaultAlpha: 0.78 },
  HIGHLIGHTER: { labelJa: '蛍光マーカー', minW: 6, maxW: 36, defaultW: 15, defaultAlpha: 0.45 },
};

export const ERASER_META: Record<EraserMode, { labelJa: string; descJa: string }> = {
  STROKE: { labelJa: 'スクロール消しゴム', descJa: '触れた線ごと一気に消去' },
  PARTIAL_ROUNDED: { labelJa: '普通の消しゴム', descJa: '円の少し外側まで丸く自然に消去' },
  PARTIAL_EXACT: { labelJa: '精密な消しゴム', descJa: '円の内部だけ正確に切り取り消去' },
  HIGHLIGHTER_ONLY: { labelJa: 'マーカーのみ', descJa: '蛍光マーカーだけを消去' },
};

export function stabilizationToPercent(cfg: StabilizationConfig): number {
  if (cfg.level === 'OFF' || cfg.smoothingStrength <= 0.001) return 0;
  if (cfg.level === 'MAX') return 100;
  return Math.max(0, Math.min(100, Math.round((cfg.smoothingStrength / 0.88) * 100)));
}

export function stabilizationFromPercent(percent: number, keepTailFlick?: boolean): StabilizationConfig {
  const p = Math.max(0, Math.min(100, Math.round(percent)));
  if (p === 0) return { ...STAB_PRESETS.OFF.cfg };
  const t = p / 100;
  const level: StabilizationLevel = p <= 30 ? 'LOW' : p <= 60 ? 'MEDIUM' : p <= 85 ? 'HIGH' : 'MAX';
  return {
    level,
    smoothingStrength: t * 0.88,
    jitterFilterStrength: t * 0.72,
    tailFlickCorrection: keepTailFlick ?? true,
    tailFlickStrength: t * 0.85,
    cornerPreservation: 1.0 - t * 0.55,
    velocityWidthDynamics: 0.65,
  };
}

export const STAB_PRESETS: Record<
  Exclude<StabilizationLevel, 'CUSTOM'>,
  { labelJa: string; cfg: StabilizationConfig }
> = {
  OFF: {
    labelJa: 'OFF',
    cfg: {
      level: 'OFF',
      smoothingStrength: 0,
      jitterFilterStrength: 0,
      tailFlickCorrection: false,
      tailFlickStrength: 0,
      cornerPreservation: 1,
      velocityWidthDynamics: 0.65,
    },
  },
  LOW: {
    labelJa: '弱',
    cfg: {
      level: 'LOW',
      smoothingStrength: 0.25,
      jitterFilterStrength: 0.22,
      tailFlickCorrection: false,
      tailFlickStrength: 0.2,
      cornerPreservation: 0.88,
      velocityWidthDynamics: 0.65,
    },
  },
  MEDIUM: {
    labelJa: '中',
    cfg: {
      level: 'MEDIUM',
      smoothingStrength: 0.5,
      jitterFilterStrength: 0.45,
      tailFlickCorrection: true,
      tailFlickStrength: 0.5,
      cornerPreservation: 0.78,
      velocityWidthDynamics: 0.65,
    },
  },
  HIGH: {
    labelJa: '強',
    cfg: {
      level: 'HIGH',
      smoothingStrength: 0.75,
      jitterFilterStrength: 0.72,
      tailFlickCorrection: true,
      tailFlickStrength: 0.8,
      cornerPreservation: 0.68,
      velocityWidthDynamics: 0.65,
    },
  },
  MAX: {
    labelJa: 'MAX',
    cfg: {
      level: 'MAX',
      smoothingStrength: 0.94,
      jitterFilterStrength: 0.92,
      tailFlickCorrection: true,
      tailFlickStrength: 0.96,
      cornerPreservation: 0.62,
      velocityWidthDynamics: 0.65,
    },
  },
};

export const PAPER_SIZES: Record<PaperSize, { labelJa: string; w: number; h: number }> = {
  A4: { labelJa: 'A4', w: 595, h: 842 },
  B5: { labelJa: 'B5', w: 516, h: 729 },
  A5: { labelJa: 'A5', w: 420, h: 595 },
  LETTER: { labelJa: 'Letter', w: 612, h: 792 },
  SQUARE: { labelJa: '正方形', w: 640, h: 640 },
};

export const PAPER_TEMPLATES: Record<PaperTemplate, string> = {
  BLANK: '白紙',
  RULED_7MM: '横罫 (7mm)',
  GRID_5MM: '方眼 (5mm)',
  DOT_5MM: 'ドット方眼',
  CORNELL: 'コーネル式',
};

export const PAPER_BG_COLORS: Record<PaperBackgroundColor, { labelJa: string; hex: string; lineHex: string; dark?: boolean }> = {
  WHITE: { labelJa: '白紙', hex: '#ffffff', lineHex: '#d7e0ec' },
  CREAM: { labelJa: 'クリーム', hex: '#fbf7ec', lineHex: '#dfd4bc' },
  WARM_GRID: { labelJa: 'アイボリー', hex: '#f7f4eb', lineHex: '#cfd7e3' },
  DARK: { labelJa: 'ダーク紙', hex: '#1a1e26', lineHex: '#2f3746', dark: true },
};

export function argbToRgba(argb: number, overrideAlpha?: number): string {
  const u = argb >>> 0;
  const a = overrideAlpha !== undefined ? overrideAlpha : ((u >>> 24) & 0xff) / 255;
  const r = (u >>> 16) & 0xff;
  const g = (u >>> 8) & 0xff;
  const b = u & 0xff;
  return `rgba(${r}, ${g}, ${b}, ${a})`;
}

export function argbToHex(argb: number): string {
  const u = argb >>> 0;
  return '#' + (u & 0xffffff).toString(16).padStart(6, '0').toUpperCase();
}

export function hexToArgb(hex: string): number {
  const clean = hex.replace('#', '');
  const rgb = parseInt(clean.length === 6 ? clean : '1A1C20', 16);
  return (0xff000000 | rgb) | 0;
}

export function uid(): string {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID();
  return 'id-' + Math.random().toString(36).slice(2) + Date.now().toString(36);
}
