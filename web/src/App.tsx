import React, { useEffect, useState, useRef, useCallback, useMemo } from 'react';
import {
  ArrowLeft,
  Cloud,
  CloudOff,
  Columns2,
  Copy,
  Download,
  Eraser,
  Eye,
  EyeOff,
  FilePlus2,
  FolderSync,
  RefreshCw,
  Grid,
  Hand,
  Highlighter,
  Image as ImageIcon,
  Info,
  Lasso,
  Link2,
  Maximize2,
  PanelLeft,
  PenTool,
  Pin,
  Plus,
  Presentation,
  Redo2,
  Ruler,
  Search,
  Settings,
  Sliders,
  Sparkles,
  Square,
  Sticker,
  Trash2,
  Type,
  Undo2,
  Upload,
  ZoomIn,
  Camera,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Printer,
  Monitor,
  FileText,
  Shapes,
  Circle,
  ArrowRight,
  ArrowLeftRight,
  Minus,
  GripVertical,
  FolderPlus,
  Star,
  BookOpen,
  Edit3,
  Moon,
  Sun,
  X,
  Timer,
  Expand,
  ClipboardPaste,
  Crop,
  Layers,
  ScanText,
  RotateCw,
  Group,
  Ungroup,
  Globe,
  Activity,
} from 'lucide-react';
import type {
  ActiveTool,
  AppLanguage,
  AppPreferences,
  CoverTemplate,
  EraserMode,
  HighlighterSettings,
  LassoMode,
  LassoSelectionDto,
  MathCurvePreset,
  Notebook,
  PageData,
  PaperBackgroundColor,
  PaperOrientation,
  PaperSize,
  PaperTemplate,
  PenSettings,
  PenType,
  RectBounds,
  ShapeToolMode,
  StabilizationLevel,
  StickerItem,
  Stroke,
  StrokeLineStyle,
  TextBoxItem,
  WritingGuideStyle,
} from './types/models';
import {
  argbToHex,
  COVER_TEMPLATES,
  FOLDER_COLOR_PALETTE,
  hexToArgb,
  MATH_CURVE_PRESETS,
  PAPER_BG_COLORS,
  PAPER_SIZES,
  PAPER_TEMPLATES,
  PEN_META,
  STAB_PRESETS,
  uid,
} from './types/models';
import { SharedEngine } from './engine/SharedBridge';
import { NoteStorage } from './storage/db';
import { extractPdfTextInRegion } from './engine/PdfEngine';
import { importDocumentFile } from './engine/DocumentImporter';
import { recognizeCanvasText } from './engine/OcrEngine';
import {
  captureLassoRegionHiRes,
  exportPagesAsPdf,
  printNotebookPages,
  renderPageToHiResCanvas,
  triggerDownload,
} from './engine/ExportEngine';
import { NoteCanvas } from './components/NoteCanvas';
import { createZipBlob } from './engine/ZipBuilder';
import { FloatingPenBar } from './components/FloatingPenBar';
import { SettingsModal } from './components/SettingsModal';
import { ZoomWritingBox } from './components/ZoomWritingBox';
import { StudyTimer } from './components/StudyTimer';
import { ImageCropModal } from './components/ImageCropModal';
import { MarginExpandModal } from './components/MarginExpandModal';
import { APP_LANGUAGE_LIST, getTranslator } from './i18n/translations';

interface OpenTab {
  notebookId: string;
  title: string;
  pageIndex: number;
}

export default function App() {
  const [notebooks, setNotebooks] = useState<Notebook[]>([]);
  const [preferences, setPreferences] = useState<AppPreferences>(() => SharedEngine.defaultPreferences());
  const [stickers, setStickers] = useState<StickerItem[]>([]);
  const [currentNotebook, setCurrentNotebook] = useState<Notebook | null>(null);
  const [currentPageIdx, setCurrentPageIdx] = useState(0);
  const [openTabs, setOpenTabs] = useState<OpenTab[]>([]);

  // Home state (Documents-grid unified Documents grid)
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedFolder, setSelectedFolder] = useState<string>('ALL');
  const [homeSort, setHomeSort] = useState<'DATE' | 'NAME' | 'TYPE'>('DATE');
  const [showNewMenu, setShowNewMenu] = useState(false);
  const [openItemMenuId, setOpenItemMenuId] = useState<string | null>(null);
  const [showNewNoteModal, setShowNewNoteModal] = useState(false);
  const [newNoteActiveTab, setNewNoteActiveTab] = useState<'COVER' | 'PAPER'>('PAPER');
  const [newTitle, setNewTitle] = useState('');
  const [newSize, setNewSize] = useState<PaperSize>('A4');
  const [newOrient, setNewOrient] = useState<PaperOrientation>('PORTRAIT');
  const [newTemplate, setNewTemplate] = useState<PaperTemplate>('GRID_5MM');
  const [newBg, setNewBg] = useState<PaperBackgroundColor>('WHITE');
  const [newFolder, setNewFolder] = useState('');
  const [newHasCover, setNewHasCover] = useState(true);
  const [newCover, setNewCover] = useState<CoverTemplate>('KRAFT_BLUE');
  const [newCustomCoverDataUrl, setNewCustomCoverDataUrl] = useState<string | null>(null);
  const [coverDataUrlMap, setCoverDataUrlMap] = useState<Record<string, string>>({});
  const [coverEditTarget, setCoverEditTarget] = useState<Notebook | null>(null);
  const [showNewFolderModal, setShowNewFolderModal] = useState(false);
  const [newFolderNameInput, setNewFolderNameInput] = useState('');
  const [newFolderColorArgb, setNewFolderColorArgb] = useState<number>(FOLDER_COLOR_PALETTE[0].argb);
  const [isCloudSyncing, setIsCloudSyncing] = useState(false);
  const [cloudSyncError, setCloudSyncError] = useState<string | null>(null);
  const [showCloudMenu, setShowCloudMenu] = useState(false);
  const [showLegalModal, setShowLegalModal] = useState(false);

  // Editor Tool State
  const [activeTool, setActiveTool] = useState<ActiveTool>('PEN');
  const [prevToolBeforeEraser, setPrevToolBeforeEraser] = useState<ActiveTool>('PEN');
  const [lassoMode, setLassoMode] = useState<LassoMode>('FREEHAND');
  const [showLassoPopover, setShowLassoPopover] = useState(false);
  const [penSettings, setPenSettings] = useState<PenSettings>({
    penType: 'FOUNTAIN',
    colorArgb: 0xff1a1c20 | 0,
    widthPt: 2.0,
    alpha: 1.0,
    lineStyle: 'SOLID',
  });
  const [highlighterSettings, setHighlighterSettings] = useState<HighlighterSettings>({
    colorArgb: 0xfffff026 | 0,
    widthPt: 15.0,
    alpha: 0.45,
    straightLineMode: false,
  });
  const [eraserMode, setEraserMode] = useState<EraserMode>('STROKE');
  const [eraserRadiusPt, setEraserRadiusPt] = useState(14);
  const [writingGuide, setWritingGuide] = useState<WritingGuideStyle>('NONE');
  const [rulerVisible, setRulerVisible] = useState(false);
  const [isZoomBoxOpen, setIsZoomBoxOpen] = useState(false);
  const [zoomTargetRect, setZoomTargetRect] = useState<RectBounds>({ left: 24, top: 48, right: 120, bottom: 96 });
  const [isDualView, setIsDualView] = useState(false);
  const [secondaryPageIdx, setSecondaryPageIdx] = useState(0);
  const [isPresentation, setIsPresentation] = useState(false);
  const [presentationMirrorMode, setPresentationMirrorMode] = useState<'FULL_SCREEN' | 'PRESENTER_PAGE' | 'FULL_PAGE'>('PRESENTER_PAGE');
  const [showPresentationModal, setShowPresentationModal] = useState(false);
  const hideEditorChrome = isPresentation && presentationMirrorMode !== 'FULL_SCREEN';
  const [shapeToolMode, setShapeToolMode] = useState<ShapeToolMode>('LINE_CURVE_ARROW');
  const [shapeArrowMode, setShapeArrowMode] = useState<'NONE' | 'END' | 'BOTH'>('NONE');
  const [shapeCurvePreset, setShapeCurvePreset] = useState<MathCurvePreset>('PARABOLA');
  const [showShapeSettingsPopover, setShowShapeSettingsPopover] = useState(false);
  const [showCurvePresetPopover, setShowCurvePresetPopover] = useState(false);
  const [showShapeWidthPopover, setShowShapeWidthPopover] = useState(false);
  const [shapeBarPos, setShapeBarPos] = useState({ x: 0, y: 0 });
  const [undoBarPos, setUndoBarPos] = useState({ x: 0, y: 0 });
  const [isReadOnly, setIsReadOnly] = useState(false);
  const [isEyedropper, setIsEyedropper] = useState(false);
  const [fitTrigger, setFitTrigger] = useState(0);
  const [zoomPercent, setZoomPercent] = useState(100);

  // Overlays & Modals
  const [settingsTab, setSettingsTab] = useState<'pen' | 'input' | null>(null);
  const [showSidebar, setShowSidebar] = useState(false);
  const [showTabDropdown, setShowTabDropdown] = useState(false);
  const [showExportModal, setShowExportModal] = useState(false);
  const [exportStep, setExportStep] = useState<'menu' | 'detail'>('menu');
  const [exportFormat, setExportFormat] = useState<'PDF' | 'PNG' | 'JPEG'>('PDF');
  const [exportScope, setExportScope] = useState<'CURRENT' | 'ALL'>('ALL');
  const [exportFileName, setExportFileName] = useState('');
  const [exportPdfFlattened, setExportPdfFlattened] = useState(true);
  const [exportPdfSearchableOcr, setExportPdfSearchableOcr] = useState(true);
  const [exportShowOptions, setExportShowOptions] = useState(true);
  const [exportIncludeBg, setExportIncludeBg] = useState(true);
  const [exportIncludeAnnotations, setExportIncludeAnnotations] = useState(true);
  const [exportAsZip, setExportAsZip] = useState(false);
  const [showStickerModal, setShowStickerModal] = useState(false);
  const [showTextPopover, setShowTextPopover] = useState(false);
  const [textStyle, setTextStyle] = useState<{
    fontFamily: 'SYSTEM' | 'SERIF' | 'MONOSPACE' | 'ROUNDED';
    fontSizePt: number;
    colorArgb: number;
    isBold: boolean;
    isItalic: boolean;
    isUnderline: boolean;
    isVertical: boolean;
    listStyle: 'NONE' | 'BULLET' | 'NUMBERED' | 'CHECKLIST';
  }>({
    fontFamily: 'SYSTEM',
    fontSizePt: 16,
    colorArgb: 0xff1a1c20 | 0,
    isBold: false,
    isItalic: false,
    isUnderline: false,
    isVertical: false,
    listStyle: 'NONE',
  });
  const [editingText, setEditingText] = useState<{
    existing?: TextBoxItem;
    x: number;
    y: number;
    maxWidthPt?: number;
    viewX?: number;
    viewY?: number;
    text: string;
    fontSizePt: number;
    colorArgb: number;
    fontFamily: 'SYSTEM' | 'SERIF' | 'MONOSPACE' | 'ROUNDED';
    isBold: boolean;
    isItalic: boolean;
    isUnderline: boolean;
    isVertical: boolean;
    listStyle: 'NONE' | 'BULLET' | 'NUMBERED' | 'CHECKLIST';
    spans: import('./types/models').TextStyleSpan[];
    linkUrl: string;
  } | null>(null);
  const [textSelection, setTextSelection] = useState<{ start: number; end: number }>({ start: 0, end: 0 });
  const [canvasTransform, setCanvasTransform] = useState<{ panX: number; panY: number; scale: number }>({ panX: 0, panY: 0, scale: 1 });
  const [textBarOffset, setTextBarOffset] = useState<{ x: number; y: number }>({ x: 0, y: 0 });
  const [emptyLongPressMenu, setEmptyLongPressMenu] = useState<{
    viewX: number;
    viewY: number;
    pageX: number;
    pageY: number;
  } | null>(null);
  const [lassoSelection, setLassoSelection] = useState<LassoSelectionDto | null>(null);
  const [lassoViewRect, setLassoViewRect] = useState<{ left: number; top: number; right: number; bottom: number } | null>(null);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);
  const [showStudyTimer, setShowStudyTimer] = useState(false);
  const [showMarginModal, setShowMarginModal] = useState(false);
  const [cropTarget, setCropTarget] = useState<{ imageId: string; src: string } | null>(null);
  const [ocrResultModal, setOcrResultModal] = useState<{ text: string; bounds?: RectBounds | null } | null>(null);
  const [pdfGesture, setPdfGesture] = useState<{ region: RectBounds; text: string } | null>(null);
  const [sidebarSelectMode, setSidebarSelectMode] = useState(false);
  const [selectedPageIndices, setSelectedPageIndices] = useState<Set<number>>(new Set());
  const [showLangMenu, setShowLangMenu] = useState(false);

  const t = useMemo(() => getTranslator(preferences.appLanguage), [preferences.appLanguage]);

  // Undo / Redo stacks per active page
  const undoStackRef = useRef<PageData[]>([]);
  const redoStackRef = useRef<PageData[]>([]);
  const [undoCount, setUndoCount] = useState(0);
  const [redoCount, setRedoCount] = useState(0);

  // Loaded HTMLImageElement map for pasted images
  const [imageMap, setImageMap] = useState<Map<string, HTMLImageElement>>(new Map());
  const pdfInputRef = useRef<HTMLInputElement | null>(null);
  const imgInputRef = useRef<HTMLInputElement | null>(null);
  const backupInputRef = useRef<HTMLInputElement | null>(null);
  const bannerTimerRef = useRef<number | null>(null);

  const showBanner = useCallback((msg: string) => {
    setStatusBanner(msg);
    if (bannerTimerRef.current) window.clearTimeout(bannerTimerRef.current);
    bannerTimerRef.current = window.setTimeout(() => setStatusBanner(null), 2600);
  }, []);

  // Load initial data from IndexedDB
  useEffect(() => {
    Promise.all([
      NoteStorage.listNotebooks(),
      NoteStorage.loadPreferences(),
      NoteStorage.loadStickers(),
    ]).then(([nbs, prefs, stks]) => {
      setNotebooks(nbs);
      setPreferences(prefs);
      setStickers(stks);
    });
  }, []);

  // Apply dark mode theme attribute
  useEffect(() => {
    document.documentElement.setAttribute('data-theme', preferences.darkMode ? 'dark' : 'light');
  }, [preferences.darkMode]);

  const currentPage = currentNotebook?.pages[currentPageIdx] ?? null;
  const secondaryPage = currentNotebook?.pages[secondaryPageIdx] ?? null;

  // Hydrate pasted images for current notebook
  useEffect(() => {
    if (!currentNotebook) return;
    const needed = new Set<string>();
    for (const pg of currentNotebook.pages) {
      for (const im of pg.images) needed.add(im.fileName);
    }
    needed.forEach((fn) => {
      if (imageMap.has(fn)) return;
      NoteStorage.getBlob(fn).then((data) => {
        if (typeof data === 'string') {
          const img = new Image();
          img.onload = () => {
            setImageMap((prev) => {
              const next = new Map(prev);
              next.set(fn, img);
              return next;
            });
          };
          img.src = data;
        }
      });
    });
  }, [currentNotebook, imageMap]);

  // Hydrate custom cover images for Home cards
  useEffect(() => {
    for (const nb of notebooks) {
      const fn = nb.coverImageFileName;
      if (!fn || coverDataUrlMap[fn]) continue;
      NoteStorage.getBlob(fn).then((data) => {
        if (typeof data === 'string') {
          setCoverDataUrlMap((prev) => (prev[fn] ? prev : { ...prev, [fn]: data }));
        }
      });
    }
  }, [notebooks, coverDataUrlMap]);

  const updatePrefs = useCallback((patch: Partial<AppPreferences>) => {
    setPreferences((prev) => {
      const next = { ...prev, ...patch };
      NoteStorage.savePreferences(next);
      return next;
    });
  }, []);

  const currentBarPenType: PenType = activeTool === 'HIGHLIGHTER' ? 'HIGHLIGHTER' : penSettings.penType;
  const currentStabilization = useMemo(
    () => preferences.penStabilizations?.[currentBarPenType] ?? preferences.stabilization,
    [preferences, currentBarPenType]
  );

  const persistNotebook = useCallback((updated: Notebook) => {
    setCurrentNotebook(updated);
    NoteStorage.saveNotebook(updated).then(() => {
      NoteStorage.listNotebooks().then(setNotebooks);
    });
  }, []);

  const openNotebook = useCallback((nb: Notebook, pageIdx = 0) => {
    const safeIdx = Math.max(0, Math.min(nb.pages.length - 1, pageIdx));
    undoStackRef.current = [];
    redoStackRef.current = [];
    setUndoCount(0);
    setRedoCount(0);
    setCurrentNotebook(nb);
    setCurrentPageIdx(safeIdx);
    setSecondaryPageIdx(Math.min(nb.pages.length - 1, safeIdx + 1));
    setLassoSelection(null);
    setOpenTabs((prev) => {
      const exists = prev.some((t) => t.notebookId === nb.id);
      if (exists) return prev.map((t) => (t.notebookId === nb.id ? { ...t, title: nb.title, pageIndex: safeIdx } : t));
      return [...prev, { notebookId: nb.id, title: nb.title, pageIndex: safeIdx }];
    });
  }, []);

  const mutatePage = useCallback(
    (pageIndex: number, mutator: (p: PageData) => PageData, recordUndo = true) => {
      setCurrentNotebook((prev) => {
        if (!prev) return prev;
        const target = prev.pages[pageIndex];
        if (!target) return prev;
        if (recordUndo && pageIndex === currentPageIdx) {
          undoStackRef.current = [...undoStackRef.current.slice(-59), target];
          redoStackRef.current = [];
          setUndoCount(undoStackRef.current.length);
          setRedoCount(0);
        }
        const newPages = prev.pages.map((pg, idx) => (idx === pageIndex ? mutator(pg) : pg));
        const nextNb = { ...prev, updatedAt: Date.now(), pages: newPages };
        NoteStorage.saveNotebook(nextNb);
        return nextNb;
      });
    },
    [currentPageIdx]
  );

  const handleUndo = useCallback(() => {
    if (!currentNotebook || undoStackRef.current.length === 0) return;
    const prevPage = undoStackRef.current.pop()!;
    const cur = currentNotebook.pages[currentPageIdx];
    if (cur) redoStackRef.current.push(cur);
    setUndoCount(undoStackRef.current.length);
    setRedoCount(redoStackRef.current.length);
    const newPages = currentNotebook.pages.map((pg, idx) => (idx === currentPageIdx ? prevPage : pg));
    persistNotebook({ ...currentNotebook, pages: newPages });
    setLassoSelection(null);
  }, [currentNotebook, currentPageIdx, persistNotebook]);

  const handleRedo = useCallback(() => {
    if (!currentNotebook || redoStackRef.current.length === 0) return;
    const nextPage = redoStackRef.current.pop()!;
    const cur = currentNotebook.pages[currentPageIdx];
    if (cur) undoStackRef.current.push(cur);
    setUndoCount(undoStackRef.current.length);
    setRedoCount(redoStackRef.current.length);
    const newPages = currentNotebook.pages.map((pg, idx) => (idx === currentPageIdx ? nextPage : pg));
    persistNotebook({ ...currentNotebook, pages: newPages });
    setLassoSelection(null);
  }, [currentNotebook, currentPageIdx, persistNotebook]);

  // Keyboard shortcuts (Ctrl+Z / Ctrl+Y)
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!currentNotebook) return;
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') {
        e.preventDefault();
        if (e.shiftKey) handleRedo();
        else handleUndo();
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') {
        e.preventDefault();
        handleRedo();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [currentNotebook, handleUndo, handleRedo]);

  // Pen type & Quick Bar Preset operations
  const handleSelectPenType = useCallback(
    (pt: PenType) => {
      if (pt === 'HIGHLIGHTER') {
        setActiveTool('HIGHLIGHTER');
        return;
      }
      const cfg = preferences.penBarConfigs[pt];
      const idx = cfg?.selectedWidthIndex ?? 1;
      const w = cfg?.widthPresets?.[idx] ?? PEN_META[pt].defaultW;
      const col = cfg?.presetColors?.[idx];
      const style = cfg?.presetLineStyles?.[idx] ?? 'SOLID';
      setActiveTool('PEN');
      setPenSettings((prev) => ({
        ...prev,
        penType: pt,
        widthPt: w,
        colorArgb: col ?? prev.colorArgb,
        lineStyle: style,
        alpha: PEN_META[pt].defaultAlpha,
      }));
    },
    [preferences]
  );

  const handleSelectQuickSlot = useCallback(
    (idx: number) => {
      const pt = currentBarPenType;
      const cfg = preferences.penBarConfigs[pt];
      if (!cfg) return;
      const w = cfg.widthPresets[idx] ?? PEN_META[pt].defaultW;
      const col = cfg.presetColors?.[idx];
      const st = pt === 'HIGHLIGHTER' ? 'SOLID' : (cfg.presetLineStyles?.[idx] ?? 'SOLID');
      updatePrefs({
        penBarConfigs: {
          ...preferences.penBarConfigs,
          [pt]: { ...cfg, selectedWidthIndex: idx },
        },
      });
      if (pt === 'HIGHLIGHTER') {
        setHighlighterSettings((prev) => ({ ...prev, widthPt: w, colorArgb: col ?? prev.colorArgb }));
      } else {
        setPenSettings((prev) => ({
          ...prev,
          widthPt: w,
          colorArgb: col ?? prev.colorArgb,
          lineStyle: st,
        }));
      }
    },
    [currentBarPenType, preferences, updatePrefs]
  );

  const handleUpdateQuickSlot = useCallback(
    (idx: number, widthPt: number, colorArgb: number | null, lineStyle: StrokeLineStyle) => {
      const pt = currentBarPenType;
      const existing = preferences.penBarConfigs[pt] ?? {
        widthPresets: [PEN_META[pt].minW + 0.5, PEN_META[pt].defaultW, PEN_META[pt].defaultW * 2],
        selectedWidthIndex: 1,
        paletteColors: [0xff1a1c20 | 0, 0xff1d4ed8 | 0, 0xffdc2626 | 0, 0xff15803d | 0],
      };
      const widths = [...existing.widthPresets];
      widths[idx] = widthPt;
      const colors: (number | null)[] = [0, 1, 2].map((i) => existing.presetColors?.[i] ?? null);
      colors[idx] = colorArgb;
      const styles: StrokeLineStyle[] = [0, 1, 2].map((i) => existing.presetLineStyles?.[i] ?? 'SOLID');
      styles[idx] = pt === 'HIGHLIGHTER' ? 'SOLID' : lineStyle;

      updatePrefs({
        penBarConfigs: {
          ...preferences.penBarConfigs,
          [pt]: {
            ...existing,
            widthPresets: widths,
            selectedWidthIndex: idx,
            presetColors: colors,
            presetLineStyles: styles,
          },
        },
      });
      if (pt === 'HIGHLIGHTER') {
        setHighlighterSettings((prev) => ({ ...prev, widthPt, colorArgb: colorArgb ?? prev.colorArgb }));
      } else {
        setPenSettings((prev) => ({
          ...prev,
          widthPt,
          colorArgb: colorArgb ?? prev.colorArgb,
          lineStyle: styles[idx],
        }));
      }
    },
    [currentBarPenType, preferences, updatePrefs]
  );

  const handleSaveCurrentToSlot = useCallback(
    (idx: number) => {
      const pt = currentBarPenType;
      const w = pt === 'HIGHLIGHTER' ? highlighterSettings.widthPt : penSettings.widthPt;
      const col = pt === 'HIGHLIGHTER' ? highlighterSettings.colorArgb : penSettings.colorArgb;
      const st = pt === 'HIGHLIGHTER' ? 'SOLID' : penSettings.lineStyle;
      handleUpdateQuickSlot(idx, w, col, st);
      showBanner(`${PEN_META[pt].labelJa} プリセット${idx + 1}に保存しました`);
    },
    [currentBarPenType, highlighterSettings, penSettings, handleUpdateQuickSlot, showBanner]
  );

  const [homeDragItem, setHomeDragItem] = useState<{ type: 'nb' | 'folder'; id: string } | null>(null);
  const [homeDropOverKey, setHomeDropOverKey] = useState<string | null>(null);

  const handleReorderNotebook = useCallback(
    (fromId: string, toId: string) => {
      if (fromId === toId) return;
      const existing = (preferences.notebookOrder || []).filter((id) => notebooks.some((n) => n.id === id));
      const order = [...existing];
      [...notebooks]
        .sort((a, b) => b.updatedAt - a.updatedAt)
        .forEach((n) => {
          if (!order.includes(n.id)) order.push(n.id);
        });
      const fromIdx = order.indexOf(fromId);
      const toIdx = order.indexOf(toId);
      if (fromIdx < 0 || toIdx < 0 || fromIdx === toIdx) return;
      const [moved] = order.splice(fromIdx, 1);
      order.splice(toIdx, 0, moved);
      updatePrefs({ notebookOrder: order });
    },
    [notebooks, preferences.notebookOrder, updatePrefs]
  );

  const handleReorderFolder = useCallback(
    (fromName: string, toName: string) => {
      if (fromName === toName) return;
      const order = [...(preferences.customFolders || [])];
      notebooks.forEach((n) => {
        if (n.folderName && !order.includes(n.folderName)) order.push(n.folderName);
      });
      const fromIdx = order.indexOf(fromName);
      const toIdx = order.indexOf(toName);
      if (fromIdx < 0 || toIdx < 0 || fromIdx === toIdx) return;
      const [moved] = order.splice(fromIdx, 1);
      order.splice(toIdx, 0, moved);
      updatePrefs({ customFolders: order });
    },
    [notebooks, preferences.customFolders, updatePrefs]
  );

  const handleMoveNotebookToFolder = useCallback(
    async (nbId: string, folderName: string) => {
      const target = notebooks.find((n) => n.id === nbId);
      if (!target || target.folderName === folderName) return;
      const updated = { ...target, folderName, updatedAt: Date.now() };
      await NoteStorage.saveNotebook(updated);
      setNotebooks(await NoteStorage.listNotebooks());
      showBanner(folderName ? `「${folderName}」フォルダへ移動しました` : 'フォルダから取り出しました');
    },
    [notebooks, showBanner]
  );

  // Filtered notebooks for Home search
  const folders = useMemo(() => {
    const s = new Set<string>(preferences.customFolders || []);
    notebooks.forEach((n) => {
      if (n.folderName) s.add(n.folderName);
    });
    return Array.from(s);
  }, [notebooks, preferences.customFolders]);

  const filteredNotebooks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = notebooks.filter((nb) => {
      if (q) {
        if (nb.title.toLowerCase().includes(q) || nb.folderName.toLowerCase().includes(q)) return true;
        return nb.pages.some(
          (pg) =>
            (pg.recognizedText || '').toLowerCase().includes(q) ||
            pg.textBoxes.some((tb) => tb.text.toLowerCase().includes(q))
        );
      }
      if (selectedFolder === 'ALL') {
        // Root Goodnotes view: folders are shown as cards, so root shows unfiled notebooks
        return !nb.folderName;
      }
      return nb.folderName === selectedFolder;
    });
    const orderIdx = new Map<string, number>((preferences.notebookOrder || []).map((id, i) => [id, i]));
    return [...list].sort((a, b) => {
      if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
      if (homeSort === 'NAME') return a.title.localeCompare(b.title);
      if (homeSort === 'TYPE') {
        const aPdf = a.pages[0]?.pdfFileName ? 1 : 0;
        const bPdf = b.pages[0]?.pdfFileName ? 1 : 0;
        if (aPdf !== bPdf) return aPdf - bPdf;
      }
      const ia = orderIdx.has(a.id) ? orderIdx.get(a.id)! : Number.MAX_SAFE_INTEGER;
      const ib = orderIdx.has(b.id) ? orderIdx.get(b.id)! : Number.MAX_SAFE_INTEGER;
      if (ia !== ib) return ia - ib;
      return b.updatedAt - a.updatedAt;
    });
  }, [notebooks, preferences.notebookOrder, searchQuery, selectedFolder, homeSort]);

  const sortedFolders = useMemo(() => {
    if (selectedFolder !== 'ALL' || searchQuery.trim()) return [];
    const folderInfos = folders.map((name) => {
      const members = notebooks.filter((n) => n.folderName === name);
      const latest = members.reduce((m, n) => Math.max(m, n.updatedAt), 0);
      return { name, count: members.length, updatedAt: latest };
    });
    if (homeSort === 'NAME') {
      return folderInfos.sort((a, b) => a.name.localeCompare(b.name));
    }
    return folderInfos;
  }, [folders, notebooks, selectedFolder, searchQuery, homeSort]);

  const formatShortDate = (ts: number) => {
    if (!ts) return '';
    const d = new Date(ts);
    const now = new Date();
    const isToday =
      d.getFullYear() === now.getFullYear() &&
      d.getMonth() === now.getMonth() &&
      d.getDate() === now.getDate();
    const hm = d.toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' });
    if (isToday) {
      const lang = preferences.appLanguage || 'SYSTEM';
      const isJa = lang === 'JA' || (lang === 'SYSTEM' && (navigator.language || '').toLowerCase().startsWith('ja'));
      return isJa ? `今日 ${hm}` : `Today ${hm}`;
    }
    return `${d.toLocaleDateString(undefined, { month: 'short', day: 'numeric' })} ${hm}`;
  };

  // Create new notebook
  const handleCreateNotebook = async () => {
    const nb = SharedEngine.createNewNotebook(
      newTitle.trim() || t('untitled_note'),
      newSize,
      newOrient,
      newTemplate,
      newBg,
      newFolder
    );
    let coverImageFileName: string | null = null;
    if (newHasCover && newCustomCoverDataUrl) {
      const fn = `cover_${nb.id}_${Date.now()}.jpg`;
      await NoteStorage.saveBlob(fn, newCustomCoverDataUrl);
      setCoverDataUrlMap((prev) => ({ ...prev, [fn]: newCustomCoverDataUrl }));
      coverImageFileName = fn;
    }
    const withCover: Notebook = {
      ...nb,
      coverTemplate: newHasCover && !coverImageFileName ? newCover : null,
      coverImageFileName,
    };
    await NoteStorage.saveNotebook(withCover);
    const list = await NoteStorage.listNotebooks();
    setNotebooks(list);
    setShowNewNoteModal(false);
    setNewTitle('');
    setNewCustomCoverDataUrl(null);
    openNotebook(withCover, 0);
  };

  const handleSetNotebookCover = async (
    nb: Notebook,
    template: CoverTemplate | null,
    customDataUrl: string | null
  ) => {
    let coverImageFileName: string | null = null;
    if (customDataUrl) {
      const fn = `cover_${nb.id}_${Date.now()}.jpg`;
      await NoteStorage.saveBlob(fn, customDataUrl);
      setCoverDataUrlMap((prev) => ({ ...prev, [fn]: customDataUrl }));
      coverImageFileName = fn;
    }
    const updated: Notebook = {
      ...nb,
      coverTemplate: coverImageFileName ? null : template,
      coverImageFileName,
      updatedAt: Date.now(),
    };
    await NoteStorage.saveNotebook(updated);
    setNotebooks(await NoteStorage.listNotebooks());
    if (currentNotebook?.id === nb.id) {
      setCurrentNotebook(updated);
    }
    setCoverEditTarget(null);
    showBanner('表紙を更新しました');
  };

  // Upload PDF / Image / PPTX / DOCX
  const handleImportPdf = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    showBanner(`${file.name} をアップロードしています...`);
    try {
      const nb = await importDocumentFile(file, selectedFolder === 'ALL' ? '' : selectedFolder);
      setNotebooks(await NoteStorage.listNotebooks());
      openNotebook(nb, 0);
      showBanner(`${nb.title} (${nb.pages.length}P) を読み込みました`);
    } catch (err) {
      showBanner(`アップロード失敗: ${(err as Error).message}`);
    }
  };

  // Insert Image into current page
  const handleInsertImage = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !currentPage) return;
    const reader = new FileReader();
    reader.onload = async () => {
      const dataUrl = reader.result as string;
      const fn = `img_${uid()}.png`;
      await NoteStorage.saveBlob(fn, dataUrl);
      const img = new Image();
      img.onload = () => {
        setImageMap((prev) => new Map(prev).set(fn, img));
        const maxW = currentPage.widthPt * 0.55;
        const ratio = img.height / Math.max(1, img.width);
        const w = Math.min(maxW, img.width * 0.5);
        const h = w * ratio;
        mutatePage(currentPageIdx, (pg) => ({
          ...pg,
          images: [
            ...pg.images,
            {
              id: uid(),
              fileName: fn,
              x: (pg.widthPt - w) * 0.5,
              y: (pg.heightPt - h) * 0.35,
              width: w,
              height: h,
              rotationDeg: 0,
              zIndex: pg.images.length,
            },
          ],
        }));
        showBanner('画像を挿入しました');
      };
      img.src = dataUrl;
    };
    reader.readAsDataURL(file);
  };

  const preparePageForExport = (pg: PageData): PageData => {
    let out = pg;
    if (!exportIncludeBg) {
      out = { ...out, template: 'BLANK', backgroundColor: 'WHITE' };
    }
    if (!exportIncludeAnnotations) {
      out = { ...out, strokes: [], images: [], textBoxes: [], maskTapes: [] };
    }
    return out;
  };

  // Export handler (PDF / PNG / JPEG, current or all pages, optional ZIP, paper & annotations toggles)
  const handleExport = async () => {
    if (!currentNotebook || !currentPage) return;
    showBanner('高画質で書き出しています...');
    try {
      const targetIndices =
        exportScope === 'ALL' && currentNotebook.pages.length > 1
          ? currentNotebook.pages.map((_, i) => i)
          : [currentPageIdx];
      const baseName = (exportFileName.trim() || currentNotebook.title).replace(/[/\\:*?"<>|]/g, '_');

      if (exportFormat === 'PDF') {
        const preparedNb: Notebook = {
          ...currentNotebook,
          pages: currentNotebook.pages.map(preparePageForExport),
        };
        const bytes = await exportPagesAsPdf(preparedNb, targetIndices, imageMap, exportIncludeBg, {
          flattened: exportPdfFlattened,
          includeSearchableOcr: exportPdfSearchableOcr,
          title: baseName,
        });
        const pdfName = baseName.toLowerCase().endsWith('.pdf') ? baseName : `${baseName}.pdf`;
        triggerDownload(
          new Blob([bytes as unknown as BlobPart], { type: 'application/pdf' }),
          pdfName
        );
      } else {
        const mime = exportFormat === 'PNG' ? 'image/png' : 'image/jpeg';
        const ext = exportFormat === 'PNG' ? 'png' : 'jpg';
        const includePaper = exportIncludeBg || exportFormat === 'JPEG';

        if (targetIndices.length > 1 && exportAsZip) {
          const zipEntries: { name: string; data: Uint8Array }[] = [];
          for (const idx of targetIndices) {
            const pg = preparePageForExport(currentNotebook.pages[idx]);
            const hiRes = await renderPageToHiResCanvas(pg, imageMap, includePaper, 2.5);
            const blob = await new Promise<Blob | null>((res) => hiRes.toBlob(res, mime, 0.94));
            if (blob) {
              const buf = new Uint8Array(await blob.arrayBuffer());
              const num = String(idx + 1).padStart(2, '0');
              zipEntries.push({ name: `${baseName}_P${num}.${ext}`, data: buf });
            }
          }
          if (zipEntries.length > 0) {
            const zipBlob = createZipBlob(zipEntries);
            triggerDownload(zipBlob, `${baseName}_images.zip`);
          }
        } else {
          for (const idx of targetIndices) {
            const pg = preparePageForExport(currentNotebook.pages[idx]);
            const hiRes = await renderPageToHiResCanvas(pg, imageMap, includePaper, targetIndices.length > 1 ? 2.5 : 3.5);
            const blob = await new Promise<Blob | null>((res) => hiRes.toBlob(res, mime, 0.95));
            if (blob) {
              const fileName =
                targetIndices.length === 1
                  ? `${baseName}.${ext}`
                  : `${baseName}_P${String(idx + 1).padStart(2, '0')}.${ext}`;
              triggerDownload(blob, fileName);
            }
          }
        }
      }
      setShowExportModal(false);
      showBanner('書き出しが完了しました');
    } catch (err) {
      showBanner(`書き出しエラー: ${(err as Error).message}`);
    }
  };

  const handlePrint = async () => {
    if (!currentNotebook) return;
    setShowExportModal(false);
    showBanner('印刷の準備をしています...');
    try {
      const preparedNb: Notebook = {
        ...currentNotebook,
        pages: currentNotebook.pages.map(preparePageForExport),
      };
      const indices = currentNotebook.pages.map((_, i) => i);
      await printNotebookPages(preparedNb, indices, imageMap, exportIncludeBg);
    } catch (err) {
      showBanner(`印刷エラー: ${(err as Error).message}`);
    }
  };

  const handleCopyExportImage = async () => {
    if (!currentNotebook || !currentPage) return;
    try {
      const pg = preparePageForExport(currentPage);
      const hiRes = await renderPageToHiResCanvas(pg, imageMap, exportIncludeBg, 3.0);
      const blob = await new Promise<Blob | null>((res) => hiRes.toBlob(res, 'image/png', 0.98));
      if (blob && navigator.clipboard && 'ClipboardItem' in window) {
        await navigator.clipboard.write([new ClipboardItem({ 'image/png': blob })]);
        setShowExportModal(false);
        showBanner('現在のページ画像をクリップボードにコピーしました');
      } else {
        showBanner('このブラウザは画像コピーに対応していません（ダウンロードをご利用ください）');
      }
    } catch {
      showBanner('クリップボードへのコピーに失敗しました');
    }
  };

  // Cloud folder bidirectional sync (100% Android UsefulNoteSync compatible)
  const handleCloudSync = async (forcePickFolder = false) => {
    if (isCloudSyncing) return;
    setIsCloudSyncing(true);
    setCloudSyncError(null);
    try {
      const res = await NoteStorage.syncWithCloudFolder(forcePickFolder);
      const updatedList = await NoteStorage.listNotebooks();
      const validIds = new Set(updatedList.map((n) => n.id));
      setNotebooks(updatedList);
      setOpenTabs((prev) => prev.filter((tab) => validIds.has(tab.notebookId)));
      setCurrentNotebook((cur) => (cur && validIds.has(cur.id) ? updatedList.find((n) => n.id === cur.id) || cur : null));
      setPreferences(await NoteStorage.loadPreferences());
      showBanner(`同期完了 (${res.folderName}): ${res.summary}`);
    } catch (err) {
      const e = err as Error;
      if (e.name !== 'AbortError') {
        setCloudSyncError(e.message || '同期に失敗しました');
        showBanner(e.message);
      }
    } finally {
      setIsCloudSyncing(false);
    }
  };

  // Single-file sync (UfulNoteSync.json) for Google Drive / OneDrive cross-platform with iPad & Android
  const handleCloudSingleFileSync = async (mode: 'open' | 'create') => {
    if (isCloudSyncing) return;
    setIsCloudSyncing(true);
    setCloudSyncError(null);
    try {
      const res = await NoteStorage.syncWithSingleFile(mode);
      const updatedList = await NoteStorage.listNotebooks();
      const validIds = new Set(updatedList.map((n) => n.id));
      setNotebooks(updatedList);
      setOpenTabs((prev) => prev.filter((tab) => validIds.has(tab.notebookId)));
      setCurrentNotebook((cur) => (cur && validIds.has(cur.id) ? updatedList.find((n) => n.id === cur.id) || cur : null));
      setPreferences(await NoteStorage.loadPreferences());
      showBanner(`同期完了 (${res.folderName}): ${res.summary}`);
    } catch (err) {
      const e = err as Error;
      if (e.name !== 'AbortError') {
        setCloudSyncError(e.message || '同期に失敗しました');
        showBanner(e.message);
      }
    } finally {
      setIsCloudSyncing(false);
    }
  };

  const hasUnsyncedChanges = useMemo(() => {
    const lastSync = preferences.lastCloudSyncAt;
    if (!lastSync) return false;
    const newestNbUpdate = notebooks.reduce((max, n) => Math.max(max, n.updatedAt || 0), 0);
    const newestDelete = Object.values(preferences.deletedNotebookIds || {}).reduce(
      (max, ts) => Math.max(max, ts || 0),
      0
    );
    return Math.max(newestNbUpdate, newestDelete) > lastSync + 1500;
  }, [notebooks, preferences.lastCloudSyncAt, preferences.deletedNotebookIds]);

  const cloudStatusKind: 'syncing' | 'error' | 'synced' | 'unsynced' | 'idle' = isCloudSyncing
    ? 'syncing'
    : cloudSyncError
    ? 'error'
    : preferences.lastCloudSyncAt
    ? hasUnsyncedChanges
      ? 'unsynced'
      : 'synced'
    : 'idle';

  const formatSyncTime = (ts?: number) => {
    if (!ts) return '';
    const d = new Date(ts);
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const dd = String(d.getDate()).padStart(2, '0');
    const hh = String(d.getHours()).padStart(2, '0');
    const min = String(d.getMinutes()).padStart(2, '0');
    return `${mm}/${dd} ${hh}:${min}`;
  };

  const renderCloudStatusWidget = () => {
    const iconColor =
      cloudStatusKind === 'syncing'
        ? '#2563eb'
        : cloudStatusKind === 'error'
        ? '#ef4444'
        : cloudStatusKind === 'synced'
        ? '#059669'
        : cloudStatusKind === 'unsynced'
        ? '#d97706'
        : 'currentColor';

    const statusLabel =
      cloudStatusKind === 'syncing'
        ? '同期中...'
        : cloudStatusKind === 'error'
        ? '同期エラー'
        : cloudStatusKind === 'synced'
        ? '同期済み'
        : cloudStatusKind === 'unsynced'
        ? '未同期の変更あり'
        : 'クラウド未連携';

    return (
      <div style={{ position: 'relative' }} onClick={(e) => e.stopPropagation()}>
        <button
          className="icon-btn cloud-status-btn"
          onClick={() => setShowCloudMenu((v) => !v)}
          title={`${t('cloud_sync')} — ${statusLabel}`}
          style={{ color: iconColor }}
        >
          {cloudStatusKind === 'syncing' ? (
            <RefreshCw size={18} className="cloud-spin" />
          ) : cloudStatusKind === 'error' ? (
            <CloudOff size={18} />
          ) : (
            <Cloud size={18} />
          )}
          {cloudStatusKind !== 'idle' && (
            <span className={`cloud-status-badge ${cloudStatusKind}`}>
              {cloudStatusKind === 'synced' ? '✓' : cloudStatusKind === 'error' ? '!' : ''}
            </span>
          )}
        </button>

        {showCloudMenu && (
          <div className="cloud-popover" onClick={(e) => e.stopPropagation()}>
            <div className="row-between">
              <strong style={{ fontSize: 14 }}>{t('cloud_sync')}</strong>
              <span className={`cloud-status-pill ${cloudStatusKind}`}>{statusLabel}</span>
            </div>

            {preferences.cloudSyncFolderName ? (
              <div style={{ fontSize: 12, color: 'var(--text)', display: 'flex', flexDirection: 'column', gap: 3 }}>
                <div>
                  <span className="muted">同期先: </span>
                  <strong>{preferences.cloudSyncFolderName}</strong>
                </div>
                {preferences.lastCloudSyncAt && (
                  <div>
                    <span className="muted">最終同期: </span>
                    <span>{formatSyncTime(preferences.lastCloudSyncAt)}</span>
                  </div>
                )}
                {preferences.lastCloudSyncSummary && (
                  <div className="muted" style={{ marginTop: 2 }}>
                    {preferences.lastCloudSyncSummary}
                  </div>
                )}
              </div>
            ) : (
              <div className="muted" style={{ lineHeight: 1.5 }}>
                Google Drive・OneDrive 上の同期ファイル（UfulNoteSync.json）または同期フォルダを選ぶと、iPad版・Android版と双方向同期できます。
              </div>
            )}

            {cloudSyncError && (
              <div
                style={{
                  fontSize: 12,
                  color: '#dc2626',
                  background: 'rgba(239, 68, 68, 0.08)',
                  padding: '6px 8px',
                  borderRadius: 8,
                }}
              >
                {cloudSyncError}
              </div>
            )}

            {preferences.cloudSyncFolderName && (
              <div className="row-gap" style={{ marginTop: 2 }}>
                <button
                  className="btn-primary"
                  style={{ flex: 1, justifyContent: 'center' }}
                  disabled={isCloudSyncing}
                  onClick={() => {
                    setShowCloudMenu(false);
                    handleCloudSync(false);
                  }}
                >
                  <RefreshCw size={14} className={isCloudSyncing ? 'cloud-spin' : ''} />
                  <span>今すぐ同期</span>
                </button>
              </div>
            )}

            <button
              className="btn-secondary"
              style={{ width: '100%', justifyContent: 'center' }}
              disabled={isCloudSyncing}
              onClick={() => {
                setShowCloudMenu(false);
                handleCloudSingleFileSync('create');
              }}
            >
              <span>Google Drive / OneDrive 同期ファイル作成</span>
            </button>
            <button
              className="btn-secondary"
              style={{ width: '100%', justifyContent: 'center' }}
              disabled={isCloudSyncing}
              onClick={() => {
                setShowCloudMenu(false);
                handleCloudSingleFileSync('open');
              }}
            >
              <span>同期ファイルを選択 (iPad/Android互換)</span>
            </button>
            <button
              className="btn-secondary"
              style={{ width: '100%', justifyContent: 'center' }}
              disabled={isCloudSyncing}
              onClick={() => {
                setShowCloudMenu(false);
                handleCloudSync(true);
              }}
            >
              <FolderSync size={14} />
              <span>{preferences.cloudSyncFolderName ? '同期フォルダを選択・変更' : 'フォルダを選択して同期'}</span>
            </button>
          </div>
        )}
      </div>
    );
  };

  // Backup export / import (Android JSON compatible!)
  const handleExportBackup = async () => {
    const json = await NoteStorage.exportBackupJson();
    triggerDownload(new Blob([json], { type: 'application/json' }), `UfulNote_Backup_${Date.now()}.json`);
    showBanner('Android版互換バックアップを保存しました');
  };

  const handleImportBackup = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const count = await NoteStorage.importBackupJson(await file.text());
      setNotebooks(await NoteStorage.listNotebooks());
      setPreferences(await NoteStorage.loadPreferences());
      setStickers(await NoteStorage.loadStickers());
      showBanner(`${count}件のノートを復元しました`);
    } catch (err) {
      showBanner(`復元に失敗: ${(err as Error).message}`);
    }
  };

  // Lasso actions
  const handleLassoScreenshot = async () => {
    if (!currentPage || !lassoSelection) return;
    const b = lassoSelection.bounds || lassoSelection.regionBounds;
    if (!b) return;
    const url = await captureLassoRegionHiRes(currentPage, b, imageMap, true);
    const res = await fetch(url);
    const blob = await res.blob();
    try {
      await navigator.clipboard.write([new ClipboardItem({ 'image/png': blob })]);
      showBanner('高画質スクショをクリップボードにコピーしました');
    } catch {
      triggerDownload(blob, `screenshot_${Date.now()}.png`);
      showBanner('高画質スクショをダウンロードしました');
    }
  };

  const handleDeleteSelection = () => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    const iSet = new Set(lassoSelection.imageIds);
    const tSet = new Set(lassoSelection.textBoxIds);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.filter((s) => !sSet.has(s.id)),
      images: pg.images.filter((im) => !iSet.has(im.id)),
      textBoxes: pg.textBoxes.filter((tb) => !tSet.has(tb.id)),
    }));
    setLassoSelection(null);
  };

  const handleDuplicateSelection = () => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: [
        ...pg.strokes,
        ...pg.strokes
          .filter((s) => sSet.has(s.id))
          .map((s) => ({
            ...s,
            id: uid(),
            points: s.points.map((pt) => ({ ...pt, x: pt.x + 18, y: pt.y + 18 })),
          })),
      ],
    }));
    setLassoSelection(null);
    showBanner('選択範囲を複製しました');
  };

  const handleRecolorSelection = (colorArgb: number) => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.map((s) => (sSet.has(s.id) ? { ...s, colorArgb } : s)),
    }));
  };

  const handleSaveSelectionAsSticker = async () => {
    if (!currentPage || !lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    const picked = currentPage.strokes.filter((s) => sSet.has(s.id));
    if (picked.length === 0) return;
    const b = lassoSelection.bounds;
    const ox = b?.left ?? 0;
    const oy = b?.top ?? 0;
    const normStrokes = picked.map((s) => ({
      ...s,
      id: uid(),
      points: s.points.map((pt) => ({ ...pt, x: pt.x - ox, y: pt.y - oy })),
    }));
    const item: StickerItem = {
      id: uid(),
      name: `マイステッカー ${stickers.length + 1}`,
      category: 'マイステッカー',
      widthPt: Math.max(24, (b?.right ?? 80) - ox),
      heightPt: Math.max(24, (b?.bottom ?? 40) - oy),
      strokes: normStrokes,
      textBoxes: [],
      createdAt: Date.now(),
    };
    const next = [item, ...stickers];
    setStickers(next);
    await NoteStorage.saveStickers(next);
    setLassoSelection(null);
    showBanner('マイステッカーに保存しました');
  };

  const handleInsertSticker = (st: StickerItem) => {
    if (!currentPage) return;
    const cx = currentPage.widthPt * 0.45 - st.widthPt * 0.5;
    const cy = currentPage.heightPt * 0.35 - st.heightPt * 0.5;
    const gid = uid();
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: [
        ...pg.strokes,
        ...st.strokes.map((s) => ({
          ...s,
          id: uid(),
          groupId: gid,
          points: s.points.map((pt) => ({ ...pt, x: pt.x + cx, y: pt.y + cy })),
        })),
      ],
      textBoxes: [
        ...pg.textBoxes,
        ...st.textBoxes.map((tb) => ({
          ...tb,
          id: uid(),
          groupId: gid,
          x: tb.x + cx,
          y: tb.y + cy,
        })),
      ],
    }));
    setShowStickerModal(false);
    showBanner(`「${st.name}」を貼り付けました`);
  };

  // === Lasso Scale / Rotate / Restyle Width / Group / Layer Order ===
  const handleSelectionScaledXY = (
    pivotX: number,
    pivotY: number,
    scaleX: number,
    scaleY: number,
    preserveStrokeWidth: boolean
  ) => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    const iSet = new Set(lassoSelection.imageIds);
    const tSet = new Set(lassoSelection.textBoxIds);
    const avgScale = (scaleX + scaleY) * 0.5;
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.map((s) =>
        sSet.has(s.id)
          ? {
              ...s,
              baseWidth: preserveStrokeWidth ? s.baseWidth : Math.max(0.4, s.baseWidth * avgScale),
              points: s.points.map((pt) => ({
                ...pt,
                x: pivotX + (pt.x - pivotX) * scaleX,
                y: pivotY + (pt.y - pivotY) * scaleY,
                width: preserveStrokeWidth ? pt.width : Math.max(0.4, pt.width * avgScale),
              })),
            }
          : s
      ),
      images: pg.images.map((im) =>
        iSet.has(im.id)
          ? {
              ...im,
              x: pivotX + (im.x - pivotX) * scaleX,
              y: pivotY + (im.y - pivotY) * scaleY,
              width: Math.max(12, im.width * scaleX),
              height: Math.max(12, im.height * scaleY),
            }
          : im
      ),
      textBoxes: pg.textBoxes.map((tb) =>
        tSet.has(tb.id)
          ? {
              ...tb,
              x: pivotX + (tb.x - pivotX) * scaleX,
              y: pivotY + (tb.y - pivotY) * scaleY,
              fontSizePt: Math.max(8, Math.min(72, Math.round(tb.fontSizePt * avgScale))),
            }
          : tb
      ),
    }));
    setLassoSelection((prev) => {
      if (!prev?.bounds) return prev;
      const b = prev.bounds;
      return {
        ...prev,
        bounds: {
          left: pivotX + (b.left - pivotX) * scaleX,
          top: pivotY + (b.top - pivotY) * scaleY,
          right: pivotX + (b.right - pivotX) * scaleX,
          bottom: pivotY + (b.bottom - pivotY) * scaleY,
        },
      };
    });
  };

  const handleSelectionRotated = (pivotX: number, pivotY: number, angleDeg: number) => {
    if (!lassoSelection) return;
    const rad = (angleDeg * Math.PI) / 180;
    const cosA = Math.cos(rad);
    const sinA = Math.sin(rad);
    const rotPt = (x: number, y: number) => ({
      x: pivotX + (x - pivotX) * cosA - (y - pivotY) * sinA,
      y: pivotY + (x - pivotX) * sinA + (y - pivotY) * cosA,
    });
    const sSet = new Set(lassoSelection.strokeIds);
    const iSet = new Set(lassoSelection.imageIds);
    const tSet = new Set(lassoSelection.textBoxIds);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.map((s) =>
        sSet.has(s.id)
          ? { ...s, points: s.points.map((pt) => ({ ...pt, ...rotPt(pt.x, pt.y) })) }
          : s
      ),
      images: pg.images.map((im) => {
        if (!iSet.has(im.id)) return im;
        const c = rotPt(im.x + im.width * 0.5, im.y + im.height * 0.5);
        return {
          ...im,
          x: c.x - im.width * 0.5,
          y: c.y - im.height * 0.5,
          rotationDeg: ((im.rotationDeg || 0) + angleDeg) % 360,
        };
      }),
      textBoxes: pg.textBoxes.map((tb) => (tSet.has(tb.id) ? { ...tb, ...rotPt(tb.x, tb.y) } : tb)),
    }));
  };

  const handleRestyleSelectionWidth = (delta: number) => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.map((s) => {
        if (!sSet.has(s.id)) return s;
        const nextW = Math.max(0.5, Math.min(24, s.baseWidth + delta));
        const ratio = nextW / Math.max(0.2, s.baseWidth);
        return {
          ...s,
          baseWidth: nextW,
          points: s.points.map((pt) => ({ ...pt, width: Math.max(0.4, pt.width * ratio) })),
        };
      }),
    }));
  };

  const handleGroupSelection = (ungroup: boolean) => {
    if (!lassoSelection) return;
    const sSet = new Set(lassoSelection.strokeIds);
    const iSet = new Set(lassoSelection.imageIds);
    const tSet = new Set(lassoSelection.textBoxIds);
    const gid = ungroup ? null : uid();
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      strokes: pg.strokes.map((s) => (sSet.has(s.id) ? { ...s, groupId: gid } : s)),
      images: pg.images.map((im) => (iSet.has(im.id) ? { ...im, groupId: gid } : im)),
      textBoxes: pg.textBoxes.map((tb) => (tSet.has(tb.id) ? { ...tb, groupId: gid } : tb)),
    }));
    showBanner(ungroup ? 'グループ化を解除しました' : '選択範囲をグループ化しました');
  };

  const handleReorderLayer = (toFront: boolean) => {
    if (!lassoSelection || !currentPage) return;
    const iSet = new Set(lassoSelection.imageIds);
    const tSet = new Set(lassoSelection.textBoxIds);
    const allZ = [
      ...currentPage.images.map((i) => i.zIndex ?? 0),
      ...currentPage.textBoxes.map((t) => t.zIndex ?? 0),
    ];
    const targetZ = toFront ? (allZ.length ? Math.max(...allZ) + 1 : 1) : (allZ.length ? Math.min(...allZ) - 1 : -1);
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      images: pg.images.map((im) => (iSet.has(im.id) ? { ...im, zIndex: targetZ } : im)),
      textBoxes: pg.textBoxes.map((tb) => (tSet.has(tb.id) ? { ...tb, zIndex: targetZ } : tb)),
    }));
    showBanner(toFront ? '最前面へ移動しました' : '最背面へ移動しました');
  };

  // === OCR Handwriting Recognition ===
  const handleOcrLassoSelection = async () => {
    if (!currentPage || !lassoSelection) return;
    const b = lassoSelection.bounds || lassoSelection.regionBounds;
    if (!b) return;
    try {
      const dataUrl = await captureLassoRegionHiRes(currentPage, b, imageMap, true);
      const text = await recognizeCanvasText(dataUrl, preferences.appLanguage || 'SYSTEM', showBanner);
      if (!text) {
        showBanner('文字を認識できませんでした');
        return;
      }
      setOcrResultModal({ text, bounds: b });
    } catch (err) {
      showBanner(`OCRエラー: ${(err as Error).message}`);
    }
  };

  const handleOcrCurrentPageIndex = async () => {
    if (!currentPage) return;
    try {
      const hiRes = await renderPageToHiResCanvas(currentPage, imageMap, true, 2.0);
      const text = await recognizeCanvasText(hiRes, preferences.appLanguage || 'SYSTEM', showBanner);
      if (text) {
        mutatePage(
          currentPageIdx,
          (pg) => ({ ...pg, recognizedText: [pg.recognizedText, text].filter(Boolean).join('\n') }),
          false
        );
        showBanner('ページの文字を認識して検索登録しました');
      } else {
        showBanner('認識できる文字が見つかりませんでした');
      }
    } catch (err) {
      showBanner(`OCRエラー: ${(err as Error).message}`);
    }
  };

  const adjustWebTextSpans = (
    oldText: string,
    newText: string,
    spans: import('./types/models').TextStyleSpan[]
  ): import('./types/models').TextStyleSpan[] => {
    if (!spans.length) return [];
    const oldLen = oldText.length;
    const newLen = newText.length;
    const delta = newLen - oldLen;
    let prefix = 0;
    const minLen = Math.min(oldLen, newLen);
    while (prefix < minLen && oldText[prefix] === newText[prefix]) prefix++;
    let oldEnd = oldLen;
    let newEnd = newLen;
    while (oldEnd > prefix && newEnd > prefix && oldText[oldEnd - 1] === newText[newEnd - 1]) {
      oldEnd--;
      newEnd--;
    }
    const out: import('./types/models').TextStyleSpan[] = [];
    for (const sp of spans) {
      let s = sp.start;
      let e = sp.end;
      if (e <= prefix) {
        // before edit
      } else if (s >= oldEnd) {
        s += delta;
        e += delta;
      } else {
        if (s > prefix) s = Math.min(newEnd, s);
        if (e >= oldEnd) e += delta;
        else e = Math.min(newEnd, e);
      }
      s = Math.max(0, Math.min(newLen, s));
      e = Math.max(0, Math.min(newLen, e));
      if (e > s) out.push({ ...sp, start: s, end: e });
    }
    return out;
  };

  const applyTextStylePatch = (patch: Partial<typeof textStyle>) => {
    setTextStyle((prev) => ({ ...prev, ...patch }));
    const hasCharChange =
      patch.fontFamily !== undefined ||
      patch.fontSizePt !== undefined ||
      patch.colorArgb !== undefined ||
      patch.isBold !== undefined ||
      patch.isItalic !== undefined ||
      patch.isUnderline !== undefined;
    if (
      !editingText &&
      lassoSelection &&
      lassoSelection.textBoxIds.length === 1 &&
      lassoSelection.strokeIds.length === 0 &&
      lassoSelection.imageIds.length === 0
    ) {
      const selId = lassoSelection.textBoxIds[0];
      mutatePage(currentPageIdx, (pg) => ({
        ...pg,
        textBoxes: pg.textBoxes.map((tb) => (tb.id === selId ? { ...tb, ...patch } : tb)),
      }));
      return;
    }
    setEditingText((prev) => {
      if (!prev) return prev;
      const selStart = Math.max(0, Math.min(prev.text.length, textSelection.start));
      const selEnd = Math.max(selStart, Math.min(prev.text.length, textSelection.end));
      if (selEnd > selStart && hasCharChange) {
        const span: import('./types/models').TextStyleSpan = {
          start: selStart,
          end: selEnd,
          ...(patch.fontFamily !== undefined ? { fontFamily: patch.fontFamily } : {}),
          ...(patch.fontSizePt !== undefined ? { fontSizePt: patch.fontSizePt } : {}),
          ...(patch.colorArgb !== undefined ? { colorArgb: patch.colorArgb } : {}),
          ...(patch.isBold !== undefined ? { isBold: patch.isBold } : {}),
          ...(patch.isItalic !== undefined ? { isItalic: patch.isItalic } : {}),
          ...(patch.isUnderline !== undefined ? { isUnderline: patch.isUnderline } : {}),
        };
        return { ...prev, spans: [...prev.spans, span] };
      }
      // No range selected -> apply to entire text box and clear conflicting span overrides
      const cleanedSpans = hasCharChange
        ? prev.spans
            .map((sp) => {
              const next = { ...sp };
              if (patch.fontFamily !== undefined) delete next.fontFamily;
              if (patch.fontSizePt !== undefined) delete next.fontSizePt;
              if (patch.colorArgb !== undefined) delete next.colorArgb;
              if (patch.isBold !== undefined) delete next.isBold;
              if (patch.isItalic !== undefined) delete next.isItalic;
              if (patch.isUnderline !== undefined) delete next.isUnderline;
              return next;
            })
            .filter(
              (s) =>
                s.fontFamily !== undefined ||
                s.fontSizePt !== undefined ||
                s.colorArgb !== undefined ||
                s.isBold !== undefined ||
                s.isItalic !== undefined ||
                s.isUnderline !== undefined
            )
        : prev.spans;
      return { ...prev, ...patch, spans: cleanedSpans };
    });
  };

  const commitInlineText = () => {
    if (!editingText) return;
    const target = editingText;
    setEditingText(null);
    setTextSelection({ start: 0, end: 0 });
    const trimmed = target.text.trim();
    if (!trimmed) {
      if (target.existing) {
        const delId = target.existing.id;
        mutatePage(currentPageIdx, (pg) => ({
          ...pg,
          textBoxes: pg.textBoxes.filter((tb) => tb.id !== delId),
        }));
      }
      return;
    }
    if (target.existing) {
      const id = target.existing.id;
      mutatePage(currentPageIdx, (pg) => ({
        ...pg,
        textBoxes: pg.textBoxes.map((tb) =>
          tb.id === id
            ? {
                ...tb,
                text: trimmed,
                x: target.x,
                y: target.y,
                maxWidthPt: target.maxWidthPt ?? tb.maxWidthPt,
                fontSizePt: target.fontSizePt,
                colorArgb: target.colorArgb,
                fontFamily: target.fontFamily,
                isBold: target.isBold,
                isItalic: target.isItalic,
                isUnderline: target.isUnderline,
                isVertical: target.isVertical,
                listStyle: target.listStyle,
                spans: target.spans,
                linkUrl: target.linkUrl.trim() || null,
              }
            : tb
        ),
      }));
    } else {
      mutatePage(currentPageIdx, (pg) => ({
        ...pg,
        textBoxes: [
          ...pg.textBoxes,
          {
            id: uid(),
            text: trimmed,
            x: target.x,
            y: target.y,
            maxWidthPt: target.maxWidthPt ?? 220,
            fontSizePt: target.fontSizePt,
            colorArgb: target.colorArgb,
            fontFamily: target.fontFamily,
            isBold: target.isBold,
            isItalic: target.isItalic,
            isUnderline: target.isUnderline,
            isVertical: target.isVertical,
            listStyle: target.listStyle,
            spans: target.spans,
            linkUrl: target.linkUrl.trim() || null,
          },
        ],
      }));
    }
  };

  // === Smart Paste (Auto-link selected text or create URL card) ===
  const handleSmartPaste = async () => {
    if (!currentPage) return;
    try {
      const clip = (await navigator.clipboard.readText()).trim();
      if (!clip) {
        showBanner('クリップボードにテキストがありません');
        return;
      }
      const isUrl = /^https?:\/\/\S+$/i.test(clip);
      if (isUrl && lassoSelection && lassoSelection.textBoxIds.length > 0) {
        const tSet = new Set(lassoSelection.textBoxIds);
        mutatePage(currentPageIdx, (pg) => ({
          ...pg,
          textBoxes: pg.textBoxes.map((tb) => (tSet.has(tb.id) ? { ...tb, linkUrl: clip } : tb)),
        }));
        showBanner('選択テキストを自動でハイパーリンク化しました');
      } else {
        let label = clip;
        if (isUrl) {
          try {
            const u = new URL(clip);
            label = `🔗 ${u.hostname}${u.pathname !== '/' ? u.pathname.slice(0, 28) : ''}`;
          } catch {
            label = `🔗 ${clip}`;
          }
        }
        mutatePage(currentPageIdx, (pg) => ({
          ...pg,
          textBoxes: [
            ...pg.textBoxes,
            {
              id: uid(),
              text: label,
              x: pg.widthPt * 0.2,
              y: pg.heightPt * 0.25,
              fontSizePt: 15,
              colorArgb: penSettings.colorArgb,
              linkUrl: isUrl ? clip : null,
            },
          ],
        }));
        showBanner(isUrl ? 'URLリンクカードを貼り付けました' : 'テキストを貼り付けました');
      }
    } catch {
      showBanner('クリップボードの読み取りが許可されていません');
    }
  };

  // === Margin Expansion ===
  const handleExpandMargins = (topPt: number, bottomPt: number, leftPt: number, rightPt: number) => {
    mutatePage(currentPageIdx, (pg) => ({
      ...pg,
      widthPt: pg.widthPt + leftPt + rightPt,
      heightPt: pg.heightPt + topPt + bottomPt,
      strokes: pg.strokes.map((s) => ({
        ...s,
        points: s.points.map((pt) => ({ ...pt, x: pt.x + leftPt, y: pt.y + topPt })),
      })),
      images: pg.images.map((im) => ({ ...im, x: im.x + leftPt, y: im.y + topPt })),
      textBoxes: pg.textBoxes.map((tb) => ({ ...tb, x: tb.x + leftPt, y: tb.y + topPt })),
      maskTapes: pg.maskTapes.map((t) => ({ ...t, x: t.x + leftPt, y: t.y + topPt })),
    }));
    setShowMarginModal(false);
    showBanner('ページの余白を拡張しました');
  };

  // === Pen-mode PDF Gesture Annotation ===
  const handlePdfRegionSelected = async (region: RectBounds) => {
    if (!currentPage?.pdfFileName || currentPage.pdfPageIndex == null) return;
    const text = await extractPdfTextInRegion(currentPage.pdfFileName, currentPage.pdfPageIndex, region);
    setPdfGesture({ region, text });
  };

  const applyPdfGestureStroke = (isHighlight: boolean) => {
    if (!pdfGesture) return;
    const r = pdfGesture.region;
    const y = isHighlight ? (r.top + r.bottom) * 0.5 : r.bottom;
    const width = isHighlight ? Math.max(10, Math.min(28, r.bottom - r.top)) : 1.8;
    const pts = SharedEngine.generateLinePoints(r.left, y, r.right, y, width);
    const stroke: Stroke = {
      id: uid(),
      penType: isHighlight ? 'HIGHLIGHTER' : 'BALLPOINT',
      colorArgb: isHighlight ? highlighterSettings.colorArgb : penSettings.colorArgb,
      baseWidth: width,
      alpha: isHighlight ? highlighterSettings.alpha : 1,
      points: pts,
      isShapeSnapped: true,
      shapeLabel: isHighlight ? 'ハイライト' : '下線',
    };
    mutatePage(currentPageIdx, (pg) => ({ ...pg, strokes: [...pg.strokes, stroke] }));
    setPdfGesture(null);
    showBanner(isHighlight ? 'PDFにハイライトを引きました' : 'PDFに下線を引きました');
  };

  // === Sidebar Multi-Select Batch Operations ===
  const handleBatchRotatePages = () => {
    if (!currentNotebook || selectedPageIndices.size === 0) return;
    const pages = currentNotebook.pages.map((pg, idx) => {
      if (!selectedPageIndices.has(idx)) return pg;
      const oldH = pg.heightPt;
      return {
        ...pg,
        widthPt: oldH,
        heightPt: pg.widthPt,
        strokes: pg.strokes.map((s) => ({
          ...s,
          points: s.points.map((pt) => ({ ...pt, x: oldH - pt.y, y: pt.x })),
        })),
        images: pg.images.map((im) => ({
          ...im,
          x: oldH - (im.y + im.height),
          y: im.x,
          rotationDeg: ((im.rotationDeg || 0) + 90) % 360,
        })),
        textBoxes: pg.textBoxes.map((tb) => ({ ...tb, x: oldH - tb.y, y: tb.x })),
      };
    });
    persistNotebook({ ...currentNotebook, pages });
    showBanner(`${selectedPageIndices.size}ページを90°回転しました`);
  };

  const handleBatchExportSelectedPages = async () => {
    if (!currentNotebook || selectedPageIndices.size === 0) return;
    const indices = Array.from(selectedPageIndices).sort((a, b) => a - b);
    showBanner('選択ページをPDFに書き出しています...');
    const bytes = await exportPagesAsPdf(currentNotebook, indices, imageMap, exportIncludeBg);
    triggerDownload(
      new Blob([bytes as unknown as BlobPart], { type: 'application/pdf' }),
      `${currentNotebook.title}_selected.pdf`
    );
    showBanner(`${indices.length}ページをPDF出力しました`);
  };

  const handleBatchDeletePages = () => {
    if (!currentNotebook || selectedPageIndices.size === 0) return;
    const remaining = currentNotebook.pages.filter((_, i) => !selectedPageIndices.has(i));
    if (remaining.length === 0) {
      showBanner('最低1ページは残す必要があります');
      return;
    }
    persistNotebook({ ...currentNotebook, pages: remaining });
    setCurrentPageIdx((c) => Math.min(c, remaining.length - 1));
    setSelectedPageIndices(new Set());
    setSidebarSelectMode(false);
    showBanner('選択ページを削除しました');
  };

  return (
    <div className="app-shell">
      <input
        ref={pdfInputRef}
        type="file"
        accept=".pdf,image/*,.pptx,.docx,application/pdf,application/vnd.openxmlformats-officedocument.presentationml.presentation,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        hidden
        onChange={handleImportPdf}
      />
      <input ref={imgInputRef} type="file" accept="image/*" hidden onChange={handleInsertImage} />
      <input ref={backupInputRef} type="file" accept="application/json" hidden onChange={handleImportBackup} />

      {statusBanner && <div className="status-banner">{statusBanner}</div>}

      {!currentNotebook ? (
        /* ==================== HOME SCREEN ==================== */
        <>
          <header className="home-header">
            <div className="brand">
              <PenTool size={22} color="#2563eb" />
              <span>UfulNote</span>
              <span className="brand-badge">Web + KMP Engine</span>
            </div>
            <div className="row-gap" style={{ flexWrap: 'wrap' }}>
              {renderCloudStatusWidget()}
              <button className="btn-secondary" onClick={handleExportBackup}>
                <Download size={15} /> {t('backup')}
              </button>
              <button className="btn-secondary" onClick={() => backupInputRef.current?.click()}>
                <Upload size={15} /> {t('restore')}
              </button>
              <button
                className="icon-btn"
                onClick={() => pdfInputRef.current?.click()}
                title={t('import_pdf')}
              >
                <Upload size={18} />
              </button>
              <button className="btn-primary" onClick={() => setShowNewNoteModal(true)}>
                <FilePlus2 size={15} /> {t('new_note')}
              </button>
              <div style={{ position: 'relative' }}>
                <button
                  className="btn-secondary"
                  onClick={() => setShowLangMenu((v) => !v)}
                  title={t('language')}
                >
                  <Globe size={15} />
                  <span>
                    {APP_LANGUAGE_LIST.find((l) => l.id === (preferences.appLanguage || 'SYSTEM'))?.label || 'Auto'}
                  </span>
                </button>
                {showLangMenu && (
                  <div
                    style={{
                      position: 'absolute',
                      right: 0,
                      top: 38,
                      minWidth: 168,
                      background: 'var(--surface)',
                      border: '1px solid var(--border)',
                      borderRadius: 12,
                      boxShadow: 'var(--shadow)',
                      zIndex: 60,
                      padding: 6,
                    }}
                  >
                    {APP_LANGUAGE_LIST.map((l) => (
                      <div
                        key={l.id}
                        className={`page-item ${(preferences.appLanguage || 'SYSTEM') === l.id ? 'active' : ''}`}
                        style={{ marginBottom: 4 }}
                        onClick={() => {
                          updatePrefs({ appLanguage: l.id as AppLanguage });
                          setShowLangMenu(false);
                        }}
                      >
                        <span>{l.label}</span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
              <button
                className="icon-btn"
                onClick={() => updatePrefs({ darkMode: !preferences.darkMode })}
                title={t('dark_mode')}
              >
                {preferences.darkMode ? <Sun size={18} /> : <Moon size={18} />}
              </button>
              <button
                className="icon-btn"
                onClick={() => setShowLegalModal(true)}
                title="プライバシー・OSSライセンス・権利表記"
              >
                <Info size={18} />
              </button>
            </div>
          </header>

          <main
            className="home-body"
            onClick={() => {
              if (showNewMenu) setShowNewMenu(false);
              if (openItemMenuId) setOpenItemMenuId(null);
              if (showCloudMenu) setShowCloudMenu(false);
            }}
          >
            {/* Documents-grid Title Bar + Date/Name/Type Segmented Sort */}
            <div className="gn-title-bar">
              <div className="gn-page-title">
                {selectedFolder !== 'ALL' && (
                  <button
                    className="icon-btn"
                    onClick={() => setSelectedFolder('ALL')}
                    title={t('back')}
                  >
                    <ArrowLeft size={22} />
                  </button>
                )}
                <span>{selectedFolder === 'ALL' ? t('documents') : selectedFolder}</span>
              </div>

              <div className="gn-segmented">
                <button
                  className={`gn-seg-btn ${homeSort === 'DATE' ? 'active' : ''}`}
                  onClick={() => setHomeSort('DATE')}
                >
                  {t('sort_date')}
                </button>
                <button
                  className={`gn-seg-btn ${homeSort === 'NAME' ? 'active' : ''}`}
                  onClick={() => setHomeSort('NAME')}
                >
                  {t('sort_name')}
                </button>
                <button
                  className={`gn-seg-btn ${homeSort === 'TYPE' ? 'active' : ''}`}
                  onClick={() => setHomeSort('TYPE')}
                >
                  {t('sort_type')}
                </button>
              </div>
            </div>

            <div className="search-bar">
              <Search size={16} color="#64748b" />
              <input
                type="text"
                placeholder={t('search_placeholder')}
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
              {searchQuery && (
                <button className="icon-btn" onClick={() => setSearchQuery('')}>
                  <X size={15} />
                </button>
              )}
            </div>

            {/* Unified Unified Grid: + New... + Folders + Notebooks */}
            <div style={{ display: 'flex', justifyContent: 'flex-end', padding: '0 20px 8px', gap: 6 }}>
              {([
                ['SMALL', '小'],
                ['MEDIUM', '中'],
                ['LARGE', '大'],
              ] as const).map(([val, lbl]) => (
                <button
                  key={val}
                  className={`chip ${(preferences.homeItemSize ?? 'MEDIUM') === val ? 'active' : ''}`}
                  style={{ padding: '3px 10px', fontSize: 12 }}
                  onClick={() => updatePrefs({ homeItemSize: val })}
                >
                  {lbl}
                </button>
              ))}
            </div>
            <div
              className="gn-grid"
              style={{
                gridTemplateColumns:
                  (preferences.homeItemSize ?? 'MEDIUM') === 'SMALL'
                    ? 'repeat(auto-fill, minmax(112px, 1fr))'
                    : (preferences.homeItemSize ?? 'MEDIUM') === 'LARGE'
                    ? 'repeat(auto-fill, minmax(220px, 1fr))'
                    : undefined,
                gap: (preferences.homeItemSize ?? 'MEDIUM') === 'SMALL' ? 14 : undefined,
              }}
            >
              {/* 1. Dashed "+ New..." Card */}
              <div
                className="gn-item"
                onClick={(e) => {
                  e.stopPropagation();
                  setOpenItemMenuId(null);
                  setShowNewMenu((v) => !v);
                }}
              >
                <div className="gn-thumb-wrap">
                  <div className="gn-new-box">
                    <Plus size={34} strokeWidth={1.8} />
                  </div>
                </div>
                <div className="gn-item-label">
                  <span>{t('new_ellipsis')}</span>
                </div>
                {showNewMenu && (
                  <div className="gn-dropdown" onClick={(e) => e.stopPropagation()}>
                    <button
                      className="gn-dropdown-item"
                      onClick={() => {
                        setShowNewMenu(false);
                        setNewFolder(selectedFolder === 'ALL' ? '' : selectedFolder);
                        setShowNewNoteModal(true);
                      }}
                    >
                      <BookOpen size={15} color="#2563eb" />
                      <span>{t('new_note')}</span>
                    </button>
                    {selectedFolder === 'ALL' && (
                      <button
                        className="gn-dropdown-item"
                        onClick={() => {
                          setShowNewMenu(false);
                          setNewFolderNameInput('');
                          setNewFolderColorArgb(FOLDER_COLOR_PALETTE[0].argb);
                          setShowNewFolderModal(true);
                        }}
                      >
                        <FolderPlus size={15} color="#0ea5e9" />
                        <span>{t('add_folder')}</span>
                      </button>
                    )}
                    <button
                      className="gn-dropdown-item"
                      onClick={() => {
                        setShowNewMenu(false);
                        pdfInputRef.current?.click();
                      }}
                    >
                      <Upload size={15} color="#7c3aed" />
                      <span>{t('import_pdf')}</span>
                    </button>
                  </div>
                )}
              </div>

              {/* 2. Customizable-Color 3D Folder Cards (coexist in root Documents view) */}
              {sortedFolders.map((folder) => {
                const menuKey = `folder:${folder.name}`;
                const savedArgb = preferences.folderColors?.[folder.name];
                const matchedSwatch =
                  FOLDER_COLOR_PALETTE.find((fc) => fc.argb === savedArgb) || FOLDER_COLOR_PALETTE[0];
                const isDropHover = homeDropOverKey === menuKey;
                const isNbOverFolder = isDropHover && homeDragItem?.type === 'nb';
                return (
                  <div
                    key={menuKey}
                    className="gn-item"
                    draggable
                    style={{
                      outline: isDropHover ? '2.5px solid var(--accent)' : undefined,
                      borderRadius: 14,
                      transform: isDropHover ? 'scale(1.04)' : undefined,
                      transition: 'transform 0.14s ease',
                      opacity: homeDragItem?.type === 'folder' && homeDragItem.id === folder.name ? 0.5 : 1,
                    }}
                    onDragStart={(e) => {
                      setHomeDragItem({ type: 'folder', id: folder.name });
                      e.dataTransfer.effectAllowed = 'move';
                      e.dataTransfer.setData('text/plain', menuKey);
                    }}
                    onDragOver={(e) => {
                      e.preventDefault();
                      if (homeDragItem && (homeDragItem.type === 'nb' || homeDragItem.id !== folder.name)) {
                        setHomeDropOverKey(menuKey);
                      }
                    }}
                    onDragLeave={() => {
                      if (homeDropOverKey === menuKey) setHomeDropOverKey(null);
                    }}
                    onDrop={(e) => {
                      e.preventDefault();
                      setHomeDropOverKey(null);
                      const dragged = homeDragItem;
                      setHomeDragItem(null);
                      if (!dragged) return;
                      if (dragged.type === 'nb') {
                        handleMoveNotebookToFolder(dragged.id, folder.name);
                      } else if (dragged.type === 'folder' && dragged.id !== folder.name) {
                        handleReorderFolder(dragged.id, folder.name);
                      }
                    }}
                    onDragEnd={() => {
                      setHomeDragItem(null);
                      setHomeDropOverKey(null);
                    }}
                    onClick={() => setSelectedFolder(folder.name)}
                  >
                    <div className="gn-thumb-wrap" style={{ position: 'relative' }}>
                      {isNbOverFolder && (
                        <div
                          style={{
                            position: 'absolute',
                            top: -6,
                            left: '50%',
                            transform: 'translateX(-50%)',
                            zIndex: 4,
                            background: 'var(--accent)',
                            color: '#fff',
                            fontSize: 10,
                            fontWeight: 700,
                            padding: '2px 8px',
                            borderRadius: 999,
                            whiteSpace: 'nowrap',
                          }}
                        >
                          フォルダへ移動
                        </div>
                      )}
                      <div
                        className="gn-folder"
                        style={
                          {
                            '--folder-top': matchedSwatch.topHex,
                            '--folder-bottom': matchedSwatch.bottomHex,
                          } as React.CSSProperties
                        }
                      >
                        <span className="gn-folder-count">{folder.count}</span>
                      </div>
                    </div>
                    <div
                      className="gn-item-label"
                      onClick={(e) => {
                        e.stopPropagation();
                        setShowNewMenu(false);
                        setOpenItemMenuId(openItemMenuId === menuKey ? null : menuKey);
                      }}
                    >
                      <span className="gn-item-label-text">{folder.name}</span>
                      <ChevronDown size={14} />
                    </div>
                    <div className="gn-item-date">
                      {folder.updatedAt ? formatShortDate(folder.updatedAt) : `${folder.count}`}
                    </div>
                    {openItemMenuId === menuKey && (
                      <div className="gn-dropdown" onClick={(e) => e.stopPropagation()}>
                        <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--muted)', padding: '4px 10px 2px' }}>
                          {t('change_folder_color')}
                        </div>
                        <div className="gn-folder-swatch-row">
                          {FOLDER_COLOR_PALETTE.map((fc) => (
                            <button
                              key={fc.argb}
                              className={`gn-folder-swatch ${matchedSwatch.argb === fc.argb ? 'active' : ''}`}
                              style={{ background: fc.bottomHex }}
                              title={fc.labelJa}
                              onClick={() => {
                                updatePrefs({
                                  folderColors: { ...(preferences.folderColors || {}), [folder.name]: fc.argb },
                                });
                              }}
                            />
                          ))}
                        </div>
                        <button
                          className="gn-dropdown-item"
                          onClick={async () => {
                            setOpenItemMenuId(null);
                            const renamed = window.prompt(t('new_folder_prompt'), folder.name);
                            const trimmed = renamed?.trim();
                            if (!trimmed || trimmed === folder.name) return;
                            const updatedFolders = Array.from(
                              new Set((preferences.customFolders || []).map((f) => (f === folder.name ? trimmed : f)).concat(trimmed))
                            );
                            const nextColors = { ...(preferences.folderColors || {}) };
                            if (nextColors[folder.name] !== undefined) {
                              nextColors[trimmed] = nextColors[folder.name];
                              delete nextColors[folder.name];
                            }
                            updatePrefs({ customFolders: updatedFolders, folderColors: nextColors });
                            for (const nb of notebooks.filter((n) => n.folderName === folder.name)) {
                              await NoteStorage.saveNotebook({ ...nb, folderName: trimmed });
                            }
                            setNotebooks(await NoteStorage.listNotebooks());
                          }}
                        >
                          <Edit3 size={14} />
                          <span>{t('sort_name')}</span>
                        </button>
                        <button
                          className="gn-dropdown-item danger"
                          onClick={async () => {
                            setOpenItemMenuId(null);
                            if (!window.confirm(`${folder.name}${t('delete_confirm')}`)) return;
                            updatePrefs({
                              customFolders: (preferences.customFolders || []).filter((f) => f !== folder.name),
                            });
                            for (const nb of notebooks.filter((n) => n.folderName === folder.name)) {
                              await NoteStorage.saveNotebook({ ...nb, folderName: '' });
                            }
                            setNotebooks(await NoteStorage.listNotebooks());
                          }}
                        >
                          <Trash2 size={14} />
                          <span>{t('delete')}</span>
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}

              {/* 3. Notebook Cards (Custom Cover OR Cover Template OR 1st Page Thumbnail in actual aspect ratio) */}
              {filteredNotebooks.map((nb) => {
                const customCoverUrl = nb.coverImageFileName ? coverDataUrlMap[nb.coverImageFileName] : null;
                const cover = !customCoverUrl && nb.coverTemplate ? COVER_TEMPLATES[nb.coverTemplate] : null;
                const paperBg = PAPER_BG_COLORS[nb.defaultBackgroundColor] || PAPER_BG_COLORS.WHITE;
                const p0 = nb.pages[0];
                const pageRatio =
                  p0 && p0.widthPt > 1 && p0.heightPt > 1
                    ? Math.max(0.58, Math.min(1.55, p0.widthPt / p0.heightPt))
                    : nb.defaultOrientation === 'LANDSCAPE'
                    ? 1.41
                    : 0.72;
                const menuKey = `nb:${nb.id}`;
                const isDropHover = homeDropOverKey === menuKey;
                return (
                  <div
                    key={nb.id}
                    className="gn-item"
                    draggable
                    style={{
                      outline: isDropHover ? '2.5px solid var(--accent)' : undefined,
                      borderRadius: 14,
                      transform: isDropHover ? 'scale(1.03)' : undefined,
                      transition: 'transform 0.14s ease',
                      opacity: homeDragItem?.type === 'nb' && homeDragItem.id === nb.id ? 0.5 : 1,
                    }}
                    onDragStart={(e) => {
                      setHomeDragItem({ type: 'nb', id: nb.id });
                      e.dataTransfer.effectAllowed = 'move';
                      e.dataTransfer.setData('text/plain', menuKey);
                    }}
                    onDragOver={(e) => {
                      if (homeDragItem?.type === 'nb' && homeDragItem.id !== nb.id) {
                        e.preventDefault();
                        setHomeDropOverKey(menuKey);
                      }
                    }}
                    onDragLeave={() => {
                      if (homeDropOverKey === menuKey) setHomeDropOverKey(null);
                    }}
                    onDrop={(e) => {
                      e.preventDefault();
                      setHomeDropOverKey(null);
                      const dragged = homeDragItem;
                      setHomeDragItem(null);
                      if (dragged?.type === 'nb' && dragged.id !== nb.id) {
                        handleReorderNotebook(dragged.id, nb.id);
                      }
                    }}
                    onDragEnd={() => {
                      setHomeDragItem(null);
                      setHomeDropOverKey(null);
                    }}
                    onClick={() => openNotebook(nb, 0)}
                  >
                    <div
                      className="gn-thumb-wrap"
                      style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'center' }}
                    >
                      <div
                        style={{
                          width: pageRatio >= 0.76 ? '100%' : `${Math.round((pageRatio / 0.76) * 100)}%`,
                          aspectRatio: `${pageRatio}`,
                          maxHeight: '100%',
                          position: 'relative',
                        }}
                      >
                        {customCoverUrl ? (
                          <div
                            className="gn-book"
                            style={{
                              width: '100%',
                              height: '100%',
                              background: '#0f172a',
                              overflow: 'hidden',
                              position: 'relative',
                            }}
                          >
                            <img
                              src={customCoverUrl}
                              alt={nb.title}
                              style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
                            />
                            <button
                              className="gn-star-btn"
                              title={t('pin')}
                              onClick={async (e) => {
                                e.stopPropagation();
                                await NoteStorage.saveNotebook({ ...nb, isPinned: !nb.isPinned });
                                setNotebooks(await NoteStorage.listNotebooks());
                              }}
                            >
                              <Star
                                size={15}
                                fill={nb.isPinned ? '#f59e0b' : 'none'}
                                color={nb.isPinned ? '#f59e0b' : '#475569'}
                              />
                            </button>
                          </div>
                        ) : cover ? (
                          <div className="gn-book" style={{ width: '100%', height: '100%', background: cover.baseHex }}>
                            <div className="gn-book-spine" style={{ background: cover.spineHex }} />
                            <div
                              className="gn-book-body"
                              style={{ color: cover.isDark ? '#f8fafc' : cover.accentHex }}
                            >
                              <div
                                style={{
                                  fontSize: 12,
                                  fontWeight: 700,
                                  color: cover.isDark ? '#f8fafc' : 'rgba(15,23,42,0.78)',
                                  paddingRight: 24,
                                  lineHeight: 1.3,
                                  overflow: 'hidden',
                                  display: '-webkit-box',
                                  WebkitLineClamp: 3,
                                  WebkitBoxOrient: 'vertical',
                                }}
                              >
                                {nb.title}
                              </div>
                              <div className="gn-book-lines">
                                <span />
                                <span />
                                <span />
                              </div>
                            </div>
                            <button
                              className="gn-star-btn"
                              title={t('pin')}
                              onClick={async (e) => {
                                e.stopPropagation();
                                await NoteStorage.saveNotebook({ ...nb, isPinned: !nb.isPinned });
                                setNotebooks(await NoteStorage.listNotebooks());
                              }}
                            >
                              <Star
                                size={15}
                                fill={nb.isPinned ? '#f59e0b' : 'none'}
                                color={nb.isPinned ? '#f59e0b' : cover.isDark ? '#e2e8f0' : '#475569'}
                              />
                            </button>
                          </div>
                        ) : (
                          <div
                            className="gn-book-paper"
                            style={{
                              width: '100%',
                              height: '100%',
                              background: paperBg.hex,
                              backgroundImage:
                                nb.defaultTemplate === 'GRID_5MM'
                                  ? `linear-gradient(${paperBg.lineHex} 1px, transparent 1px), linear-gradient(90deg, ${paperBg.lineHex} 1px, transparent 1px)`
                                  : nb.defaultTemplate === 'RULED_7MM'
                                  ? `linear-gradient(${paperBg.lineHex} 1px, transparent 1px)`
                                  : 'none',
                              backgroundSize: nb.defaultTemplate === 'GRID_5MM' ? '14px 14px' : '100% 18px',
                            }}
                          >
                            <button
                              className="gn-star-btn"
                              title={t('pin')}
                              onClick={async (e) => {
                                e.stopPropagation();
                                await NoteStorage.saveNotebook({ ...nb, isPinned: !nb.isPinned });
                                setNotebooks(await NoteStorage.listNotebooks());
                              }}
                            >
                              <Star
                                size={15}
                                fill={nb.isPinned ? '#f59e0b' : 'none'}
                                color={nb.isPinned ? '#f59e0b' : '#64748b'}
                              />
                            </button>
                            <span
                              style={{
                                fontSize: 10,
                                fontWeight: 700,
                                color: paperBg.dark ? '#cbd5e1' : '#64748b',
                                background: paperBg.dark ? 'rgba(0,0,0,0.35)' : 'rgba(255,255,255,0.82)',
                                padding: '2px 6px',
                                borderRadius: 6,
                                alignSelf: 'flex-start',
                              }}
                            >
                              {nb.pages[0]?.pdfFileName ? 'PDF ' : ''}
                              {nb.pages.length}P
                            </span>
                          </div>
                        )}
                      </div>
                    </div>

                    <div
                      className="gn-item-label"
                      onClick={(e) => {
                        e.stopPropagation();
                        setShowNewMenu(false);
                        setOpenItemMenuId(openItemMenuId === menuKey ? null : menuKey);
                      }}
                    >
                      <span className="gn-item-label-text">{nb.title}</span>
                      <ChevronDown size={14} />
                    </div>
                    <div className="gn-item-date">{formatShortDate(nb.updatedAt)}</div>

                    {openItemMenuId === menuKey && (
                      <div className="gn-dropdown" onClick={(e) => e.stopPropagation()}>
                        <button
                          className="gn-dropdown-item"
                          onClick={() => {
                            setOpenItemMenuId(null);
                            setCoverEditTarget(nb);
                          }}
                        >
                          <ImageIcon size={14} />
                          <span>表紙を変更</span>
                        </button>
                        <button
                          className="gn-dropdown-item"
                          onClick={async () => {
                            setOpenItemMenuId(null);
                            const renamed = window.prompt(t('title'), nb.title);
                            if (renamed && renamed.trim()) {
                              await NoteStorage.saveNotebook({ ...nb, title: renamed.trim(), updatedAt: Date.now() });
                              setNotebooks(await NoteStorage.listNotebooks());
                            }
                          }}
                        >
                          <Edit3 size={14} />
                          <span>{t('title')}</span>
                        </button>
                        {folders.length > 0 && (
                          <div style={{ padding: '4px 10px' }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--muted)', marginBottom: 4 }}>
                              {t('folder')}
                            </div>
                            <select
                              style={{
                                width: '100%',
                                padding: '5px 6px',
                                borderRadius: 6,
                                border: '1px solid var(--border)',
                                background: 'var(--surface-2)',
                                color: 'var(--text)',
                                fontSize: 12,
                              }}
                              value={nb.folderName}
                              onChange={async (e) => {
                                const targetFolder = e.target.value;
                                setOpenItemMenuId(null);
                                await NoteStorage.saveNotebook({ ...nb, folderName: targetFolder, updatedAt: Date.now() });
                                setNotebooks(await NoteStorage.listNotebooks());
                              }}
                            >
                              <option value="">{t('none')}</option>
                              {folders.map((f) => (
                                <option key={f} value={f}>
                                  {f}
                                </option>
                              ))}
                            </select>
                          </div>
                        )}
                        <button
                          className="gn-dropdown-item"
                          onClick={async () => {
                            setOpenItemMenuId(null);
                            await NoteStorage.saveNotebook({ ...nb, isPinned: !nb.isPinned });
                            setNotebooks(await NoteStorage.listNotebooks());
                          }}
                        >
                          <Pin size={14} />
                          <span>{t('pin')}</span>
                        </button>
                        <button
                          className="gn-dropdown-item danger"
                          onClick={async () => {
                            setOpenItemMenuId(null);
                            if (!window.confirm(`${nb.title}${t('delete_confirm')}`)) return;
                            await NoteStorage.deleteNotebook(nb.id);
                            setOpenTabs((prev) => prev.filter((tab) => tab.notebookId !== nb.id));
                            setNotebooks(await NoteStorage.listNotebooks());
                            setPreferences(await NoteStorage.loadPreferences());
                          }}
                        >
                          <Trash2 size={14} />
                          <span>{t('delete')}</span>
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </main>
        </>
      ) : (
        /* ==================== EDITOR SCREEN ==================== */
        <>
          {!hideEditorChrome && (
            <>
              <header className="editor-header">
                <div className="row-gap">
                  <button
                    className="icon-btn"
                    onClick={() => {
                      NoteStorage.listNotebooks().then(setNotebooks);
                      setCurrentNotebook(null);
                      setShowSidebar(false);
                    }}
                    title="ホームに戻る"
                  >
                    <ArrowLeft size={18} />
                  </button>
                  <div style={{ position: 'relative' }}>
                    <button
                      className="btn-secondary small"
                      onClick={() => setShowTabDropdown((v) => !v)}
                      title="開いているタブを切替"
                    >
                      <strong style={{ maxWidth: 160, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {currentNotebook.title}
                      </strong>
                      {openTabs.length > 1 && <span className="muted">({openTabs.length})</span>}
                    </button>
                    {showTabDropdown && (
                      <div
                        style={{
                          position: 'absolute',
                          top: 34,
                          left: 0,
                          minWidth: 220,
                          background: 'var(--surface)',
                          border: '1px solid var(--border)',
                          borderRadius: 12,
                          boxShadow: 'var(--shadow)',
                          zIndex: 50,
                          padding: 6,
                        }}
                      >
                        {openTabs.map((t) => (
                          <div
                            key={t.notebookId}
                            className={`page-item ${t.notebookId === currentNotebook.id ? 'active' : ''}`}
                            style={{ marginBottom: 4 }}
                            onClick={() => {
                              const found = notebooks.find((n) => n.id === t.notebookId);
                              if (found) openNotebook(found, t.pageIndex);
                              setShowTabDropdown(false);
                            }}
                          >
                            <span>{t.title}</span>
                            <span className="muted">P.{t.pageIndex + 1}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </div>

                <div className="row-gap">
                  <span className="muted" style={{ fontSize: 12, margin: '0 2px' }}>
                    {currentPageIdx + 1}/{currentNotebook.pages.length} ({zoomPercent}%)
                  </span>
                  <button
                    className="icon-btn"
                    disabled={currentPageIdx <= 0}
                    onClick={() => setCurrentPageIdx((i) => Math.max(0, i - 1))}
                    title="前のページ"
                  >
                    <ChevronLeft size={16} />
                  </button>
                  <button
                    className="icon-btn"
                    disabled={currentPageIdx >= currentNotebook.pages.length - 1}
                    onClick={() => setCurrentPageIdx((i) => Math.min(currentNotebook.pages.length - 1, i + 1))}
                    title="次のページ"
                  >
                    <ChevronRight size={16} />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() => {
                      const sz = PAPER_SIZES[currentNotebook.defaultPaperSize] || PAPER_SIZES.A4;
                      const w = currentNotebook.defaultOrientation === 'LANDSCAPE' ? sz.h : sz.w;
                      const h = currentNotebook.defaultOrientation === 'LANDSCAPE' ? sz.w : sz.h;
                      const newPg: PageData = {
                        id: uid(),
                        widthPt: w,
                        heightPt: h,
                        template: currentNotebook.defaultTemplate,
                        backgroundColor: currentNotebook.defaultBackgroundColor,
                        strokes: [],
                        images: [],
                        textBoxes: [],
                        maskTapes: [],
                      };
                      const next = { ...currentNotebook, pages: [...currentNotebook.pages, newPg] };
                      persistNotebook(next);
                      setCurrentPageIdx(next.pages.length - 1);
                    }}
                    title="新しいページを追加"
                  >
                    <Plus size={16} />
                  </button>

                  <button
                    className={`icon-btn ${isDualView ? 'active' : ''}`}
                    onClick={() => setIsDualView((d) => !d)}
                    title={t('dual_view')}
                  >
                    <Columns2 size={17} />
                  </button>
                  <button
                    className={`icon-btn ${isReadOnly ? 'active' : ''}`}
                    onClick={() => setIsReadOnly((r) => !r)}
                    title={t('read_only')}
                  >
                    <Eye size={17} />
                  </button>
                  <button
                    className={`icon-btn ${isPresentation ? 'active' : ''}`}
                    onClick={() => setShowPresentationModal(true)}
                    title={t('presentation')}
                  >
                    <Presentation size={17} />
                  </button>
                  {renderCloudStatusWidget()}
                  <button
                    className="icon-btn"
                    onClick={() => {
                      setExportStep('menu');
                      setShowExportModal(true);
                    }}
                    title={t('export')}
                  >
                    <Download size={17} />
                  </button>
                  <div style={{ position: 'relative' }}>
                    <button
                      className="icon-btn"
                      onClick={() => setShowLangMenu((v) => !v)}
                      title={t('language')}
                    >
                      <Globe size={17} />
                    </button>
                    {showLangMenu && (
                      <div
                        style={{
                          position: 'absolute',
                          right: 0,
                          top: 38,
                          minWidth: 168,
                          background: 'var(--surface)',
                          border: '1px solid var(--border)',
                          borderRadius: 12,
                          boxShadow: 'var(--shadow)',
                          zIndex: 200,
                          padding: 6,
                        }}
                      >
                        {APP_LANGUAGE_LIST.map((l) => (
                          <div
                            key={l.id}
                            className={`page-item ${(preferences.appLanguage || 'SYSTEM') === l.id ? 'active' : ''}`}
                            style={{ marginBottom: 4 }}
                            onClick={() => {
                              updatePrefs({ appLanguage: l.id as AppLanguage });
                              setShowLangMenu(false);
                            }}
                          >
                            <span>{l.label}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
              </header>

              {!preferences.bottomToolbarMode && (
                <div className="editor-toolbar">
                  {(preferences.toolOrder?.length
                    ? [
                        ...preferences.toolOrder,
                        ...(['PEN', 'HIGHLIGHTER', 'SHAPE', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'] as ActiveTool[]).filter(
                          (x) => !preferences.toolOrder.includes(x)
                        ),
                      ]
                    : (['PEN', 'HIGHLIGHTER', 'SHAPE', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'] as ActiveTool[])
                  )
                    .filter((tool) => tool === 'PEN' || !(preferences.hiddenTools || []).includes(tool))
                    .map((tool) => {
                    if (tool === 'PEN') {
                      return (
                        <button
                          key="PEN"
                          className={`tool-btn ${activeTool === 'PEN' ? 'active' : ''}`}
                          onClick={() => (activeTool === 'PEN' ? setSettingsTab('pen') : setActiveTool('PEN'))}
                        >
                          <PenTool size={15} />
                          {activeTool === 'PEN' && <span>{t(`pen_${penSettings.penType}`)}</span>}
                        </button>
                      );
                    }
                    if (tool === 'HIGHLIGHTER') {
                      return (
                        <button
                          key="HIGHLIGHTER"
                          className={`tool-btn ${activeTool === 'HIGHLIGHTER' ? 'active' : ''}`}
                          onClick={() =>
                            activeTool === 'HIGHLIGHTER' ? setSettingsTab('pen') : setActiveTool('HIGHLIGHTER')
                          }
                        >
                          <Highlighter size={15} />
                          {activeTool === 'HIGHLIGHTER' && <span>{t('tool_HIGHLIGHTER')}</span>}
                        </button>
                      );
                    }
                    if (tool === 'SHAPE') {
                      return (
                        <button
                          key="SHAPE"
                          className={`tool-btn ${activeTool === 'SHAPE' ? 'active' : ''}`}
                          onClick={() =>
                            activeTool === 'SHAPE' ? setShowShapeSettingsPopover((v) => !v) : setActiveTool('SHAPE')
                          }
                        >
                          <Shapes size={15} />
                          {activeTool === 'SHAPE' && <span>図形</span>}
                        </button>
                      );
                    }
                    if (tool === 'ERASER') {
                      return (
                        <button
                          key="ERASER"
                          className={`tool-btn ${activeTool === 'ERASER' ? 'active' : ''}`}
                          onClick={() => {
                            if (activeTool === 'ERASER') setSettingsTab('pen');
                            else {
                              setPrevToolBeforeEraser(activeTool);
                              setActiveTool('ERASER');
                            }
                          }}
                        >
                          <Eraser size={15} />
                          {activeTool === 'ERASER' && <span>{t('tool_ERASER')}</span>}
                        </button>
                      );
                    }
                    if (tool === 'LASSO') {
                      const fullEnc = !!preferences.lassoRequireFullEnclosure;
                      return (
                        <div key="LASSO" style={{ position: 'relative', display: 'inline-flex' }}>
                          <button
                            className={`tool-btn ${activeTool === 'LASSO' ? 'active' : ''}`}
                            onClick={() => {
                              if (activeTool === 'LASSO') {
                                setShowLassoPopover((v) => !v);
                              } else {
                                setShowLassoPopover(false);
                                setActiveTool('LASSO');
                              }
                            }}
                          >
                            <Lasso size={15} />
                            {activeTool === 'LASSO' && <span>{lassoMode === 'RECTANGLE' ? t('tool_LASSO_RECT') : t('tool_LASSO')}</span>}
                          </button>
                          {activeTool === 'LASSO' && showLassoPopover && (
                            <div
                              style={{
                                position: 'absolute',
                                top: 38,
                                left: 0,
                                minWidth: 230,
                                background: 'var(--surface)',
                                border: '1px solid var(--border)',
                                borderRadius: 14,
                                boxShadow: 'var(--shadow)',
                                padding: 12,
                                zIndex: 250,
                                display: 'flex',
                                flexDirection: 'column',
                                gap: 10,
                              }}
                              onClick={(e) => e.stopPropagation()}
                            >
                              <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--accent)' }}>投げ縄設定</div>
                              <div className="chip-row">
                                <button
                                  className={`chip ${lassoMode === 'FREEHAND' ? 'active' : ''}`}
                                  onClick={() => setLassoMode('FREEHAND')}
                                >
                                  フリーハンド
                                </button>
                                <button
                                  className={`chip ${lassoMode === 'RECTANGLE' ? 'active' : ''}`}
                                  onClick={() => setLassoMode('RECTANGLE')}
                                >
                                  四角形
                                </button>
                              </div>
                              <label className="switch-row" style={{ margin: 0, padding: '6px 8px' }}>
                                <span style={{ fontSize: 12 }}>全体を囲んだもののみ選択</span>
                                <input
                                  type="checkbox"
                                  checked={fullEnc}
                                  onChange={(e) => {
                                    updatePrefs({ lassoRequireFullEnclosure: e.target.checked });
                                    showBanner(e.target.checked ? '投げ縄: 全体を囲んだもののみ選択' : '投げ縄: 一部囲いでも選択');
                                  }}
                                />
                              </label>
                            </div>
                          )}
                        </div>
                      );
                    }
                    if (tool === 'TEXT') {
                      return (
                        <div key="TEXT" style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
                          <button
                            className={`tool-btn ${activeTool === 'TEXT' ? 'active' : ''}`}
                            onClick={() => {
                              if (activeTool === 'TEXT') {
                                setShowTextPopover((v) => !v);
                              } else {
                                setActiveTool('TEXT');
                                setShowTextPopover(false);
                              }
                            }}
                          >
                            <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                              <path d="M2.5 4v3h5v12h3V7h5V4h-13zm19 5h-9v3h3v7h3v-7h3V9z" />
                            </svg>
                            {activeTool === 'TEXT' && <span>{t('tool_TEXT')}</span>}
                          </button>
                          {showTextPopover && activeTool === 'TEXT' && (
                            <div
                              style={{
                                position: 'absolute',
                                top: 'calc(100% + 6px)',
                                left: 0,
                                zIndex: 90,
                                minWidth: 256,
                                padding: 12,
                                borderRadius: 12,
                                background: 'var(--panel-bg, #ffffff)',
                                border: '1px solid var(--border, #e2e8f0)',
                                boxShadow: '0 8px 24px rgba(15,23,42,0.16)',
                                display: 'flex',
                                flexDirection: 'column',
                                gap: 10,
                              }}
                              onClick={(e) => e.stopPropagation()}
                            >
                              <div style={{ fontSize: 12, fontWeight: 700, opacity: 0.75 }}>テキスト設定</div>
                              <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
                                {([
                                  ['SYSTEM', 'ゴシック'],
                                  ['SERIF', '明朝'],
                                  ['MONOSPACE', '等幅'],
                                  ['ROUNDED', '丸'],
                                ] as const).map(([key, lbl]) => (
                                  <button
                                    key={key}
                                    className={`chip-btn ${textStyle.fontFamily === key ? 'active' : ''}`}
                                    style={{ fontSize: 11, padding: '3px 8px' }}
                                    onClick={() => applyTextStylePatch({ fontFamily: key })}
                                  >
                                    {lbl}
                                  </button>
                                ))}
                              </div>
                              <div>
                                <div style={{ fontSize: 11, marginBottom: 4 }}>サイズ: {textStyle.fontSizePt} pt</div>
                                <input
                                  type="range"
                                  min={8}
                                  max={40}
                                  value={textStyle.fontSizePt}
                                  onChange={(e) => applyTextStylePatch({ fontSizePt: parseInt(e.target.value, 10) })}
                                  style={{ width: '100%' }}
                                />
                              </div>
                              <div style={{ display: 'flex', gap: 4 }}>
                                <button
                                  className={`chip-btn ${textStyle.isBold ? 'active' : ''}`}
                                  style={{ fontWeight: 700, padding: '3px 9px' }}
                                  onClick={() => applyTextStylePatch({ isBold: !textStyle.isBold })}
                                >
                                  B
                                </button>
                                <button
                                  className={`chip-btn ${textStyle.isItalic ? 'active' : ''}`}
                                  style={{ fontStyle: 'italic', padding: '3px 9px' }}
                                  onClick={() => applyTextStylePatch({ isItalic: !textStyle.isItalic })}
                                >
                                  I
                                </button>
                                <button
                                  className={`chip-btn ${textStyle.isUnderline ? 'active' : ''}`}
                                  style={{ textDecoration: 'underline', padding: '3px 9px' }}
                                  onClick={() => applyTextStylePatch({ isUnderline: !textStyle.isUnderline })}
                                >
                                  U
                                </button>
                                <button
                                  className={`chip-btn ${textStyle.isVertical ? 'active' : ''}`}
                                  style={{ fontSize: 11, padding: '3px 8px' }}
                                  onClick={() => applyTextStylePatch({ isVertical: !textStyle.isVertical })}
                                >
                                  縦書き
                                </button>
                              </div>
                              <div style={{ display: 'flex', gap: 4 }}>
                                {([
                                  ['NONE', 'なし'],
                                  ['BULLET', '• 点'],
                                  ['NUMBERED', '1. 数字'],
                                  ['CHECKLIST', '☐'],
                                ] as const).map(([key, lbl]) => (
                                  <button
                                    key={key}
                                    className={`chip-btn ${textStyle.listStyle === key ? 'active' : ''}`}
                                    style={{ fontSize: 11, padding: '3px 7px' }}
                                    onClick={() => applyTextStylePatch({ listStyle: key })}
                                  >
                                    {lbl}
                                  </button>
                                ))}
                              </div>
                              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                                {[0xff1a1c20 | 0, 0xff1d4ed8 | 0, 0xffdc2626 | 0, 0xff15803d | 0, 0xff7c3aed | 0, 0xffea580c | 0].map((argb) => (
                                  <button
                                    key={argb}
                                    style={{
                                      width: 22,
                                      height: 22,
                                      borderRadius: '50%',
                                      background: argbToHex(argb),
                                      border: textStyle.colorArgb === argb ? '2.5px solid #2563eb' : '1px solid rgba(0,0,0,0.25)',
                                      cursor: 'pointer',
                                    }}
                                    onClick={() => applyTextStylePatch({ colorArgb: argb })}
                                  />
                                ))}
                              </div>
                            </div>
                          )}
                        </div>
                      );
                    }
                    if (tool === 'TAPE') {
                      return (
                        <button
                          key="TAPE"
                          className={`tool-btn ${activeTool === 'TAPE' ? 'active' : ''}`}
                          onClick={() => setActiveTool('TAPE')}
                        >
                          <EyeOff size={15} />
                          {activeTool === 'TAPE' && <span>{t('tool_TAPE')}</span>}
                        </button>
                      );
                    }
                    if (tool === 'LASER') {
                      return (
                        <button
                          key="LASER"
                          className={`tool-btn ${activeTool === 'LASER' ? 'active' : ''}`}
                          onClick={() => setActiveTool('LASER')}
                        >
                          <Sliders size={15} />
                          {activeTool === 'LASER' && <span>{t('tool_LASER')}</span>}
                        </button>
                      );
                    }
                    return (
                      <button
                        key="HAND"
                        className={`tool-btn ${activeTool === 'HAND' ? 'active' : ''}`}
                        onClick={() => setActiveTool('HAND')}
                      >
                        <Hand size={15} />
                        {activeTool === 'HAND' && <span>{t('tool_HAND')}</span>}
                      </button>
                    );
                  })}

                  <div className="fpb-divider-v" />

                  <button className="tool-btn" onClick={() => setSettingsTab('input')}>
                    <Settings size={14} /> {t('stabilizer_badge')}:{t(`stab_${currentStabilization.level}`)}
                  </button>
                  <button
                    className={`tool-btn ${isZoomBoxOpen ? 'active' : ''}`}
                    onClick={() => setIsZoomBoxOpen((z) => !z)}
                  >
                    <ZoomIn size={14} /> {t('zoom_box')}
                  </button>
                  <button
                    className={`tool-btn ${writingGuide !== 'NONE' ? 'active' : ''}`}
                    onClick={() => {
                      const order: WritingGuideStyle[] = ['NONE', 'QUAD_BOX', 'HORIZONTAL_LINE', 'VERTICAL_LINE'];
                      setWritingGuide(order[(order.indexOf(writingGuide) + 1) % order.length]);
                    }}
                  >
                    <Grid size={14} /> {t('guide')}
                  </button>
                  <button
                    className={`tool-btn ${rulerVisible ? 'active' : ''}`}
                    onClick={() => setRulerVisible((r) => !r)}
                  >
                    <Ruler size={14} /> {t('ruler')}
                  </button>
                  <button
                    className={`tool-btn ${showStudyTimer ? 'active' : ''}`}
                    onClick={() => setShowStudyTimer((t) => !t)}
                  >
                    <Timer size={14} /> {t('timer')}
                  </button>
                  <button className="tool-btn" onClick={() => setShowMarginModal(true)}>
                    <Expand size={14} /> {t('margin_expand')}
                  </button>
                  <button className="tool-btn" onClick={handleSmartPaste}>
                    <ClipboardPaste size={14} /> {t('smart_paste')}
                  </button>
                  <button className="tool-btn" onClick={handleOcrCurrentPageIndex}>
                    <ScanText size={14} /> {t('ocr')}
                  </button>
                  <button className="tool-btn" onClick={() => imgInputRef.current?.click()}>
                    <ImageIcon size={14} /> {t('image')}
                  </button>
                  <button className="tool-btn" onClick={() => setShowStickerModal(true)}>
                    <Sticker size={14} /> {t('sticker')}
                  </button>
                  <button className="tool-btn" onClick={() => setFitTrigger((v) => v + 1)}>
                    <Maximize2 size={14} /> {t('fit_screen')}
                  </button>
                </div>
              )}
            </>
          )}

          <div className="canvas-stage">
            {showStudyTimer && !isPresentation && <StudyTimer onClose={() => setShowStudyTimer(false)} />}

            {/* Circular iOS-style sidebar toggle */}
            {!isPresentation && (
              <button
                className="sidebar-fab"
                onClick={() => setShowSidebar((s) => !s)}
                title={t('pages')}
              >
                <PanelLeft size={18} />
              </button>
            )}

            {/* Page List Sidebar with Multi-Select Batch Actions */}
            {showSidebar && (
              <aside className="page-sidebar">
                <div className="page-sidebar-header">
                  <span>{t('pages')} ({currentNotebook.pages.length})</span>
                  <div className="row-gap">
                    <button
                      className={`btn-secondary small ${sidebarSelectMode ? 'active' : ''}`}
                      onClick={() => {
                        setSidebarSelectMode((m) => !m);
                        setSelectedPageIndices(new Set());
                      }}
                    >
                      {sidebarSelectMode ? t('done') : t('select')}
                    </button>
                    <button className="icon-btn" onClick={() => setShowSidebar(false)}>
                      <X size={16} />
                    </button>
                  </div>
                </div>
                {sidebarSelectMode && selectedPageIndices.size > 0 && (
                  <div
                    className="row-gap"
                    style={{
                      padding: '6px 8px',
                      borderBottom: '1px solid var(--border)',
                      flexWrap: 'wrap',
                      background: 'var(--surface-2)',
                    }}
                  >
                    <button className="btn-secondary small" onClick={handleBatchRotatePages}>
                      <RotateCw size={12} /> {t('rotate_90')}
                    </button>
                    <button className="btn-secondary small" onClick={handleBatchExportSelectedPages}>
                      <Download size={12} /> {t('pdf_export')}
                    </button>
                    <button
                      className="btn-danger"
                      style={{ padding: '4px 8px', fontSize: 11 }}
                      onClick={handleBatchDeletePages}
                    >
                      {t('delete')}({selectedPageIndices.size})
                    </button>
                  </div>
                )}
                <div className="page-sidebar-list">
                  {currentNotebook.pages.map((pg, idx) => {
                    const isChecked = selectedPageIndices.has(idx);
                    return (
                      <div
                        key={pg.id}
                        className={`page-item ${idx === currentPageIdx ? 'active' : ''}`}
                        onClick={() => {
                          if (sidebarSelectMode) {
                            setSelectedPageIndices((prev) => {
                              const next = new Set(prev);
                              if (next.has(idx)) next.delete(idx);
                              else next.add(idx);
                              return next;
                            });
                          } else {
                            setCurrentPageIdx(idx);
                          }
                        }}
                      >
                        <div className="row-gap">
                          {sidebarSelectMode && (
                            <input type="checkbox" checked={isChecked} onChange={() => {}} />
                          )}
                          <span>
                            P.{idx + 1} {pg.pdfFileName ? '📄' : ''}
                          </span>
                        </div>
                        {!sidebarSelectMode && (
                          <div className="row-gap" onClick={(e) => e.stopPropagation()}>
                            <button
                              className="icon-btn"
                              title="複製"
                              onClick={() => {
                                const copy: PageData = {
                                  ...pg,
                                  id: uid(),
                                  strokes: pg.strokes.map((s) => ({ ...s, id: uid() })),
                                };
                                const pages = [...currentNotebook.pages];
                                pages.splice(idx + 1, 0, copy);
                                persistNotebook({ ...currentNotebook, pages });
                                showBanner(`P.${idx + 1} を複製しました`);
                              }}
                            >
                              <Copy size={13} />
                            </button>
                            {currentNotebook.pages.length > 1 && (
                              <button
                                className="icon-btn"
                                title="削除"
                                onClick={() => {
                                  const pages = currentNotebook.pages.filter((_, i) => i !== idx);
                                  persistNotebook({ ...currentNotebook, pages });
                                  setCurrentPageIdx((c) => Math.min(c, pages.length - 1));
                                }}
                              >
                                <Trash2 size={13} color="#dc2626" />
                              </button>
                            )}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </aside>
            )}

            {/* Primary Canvas Pane */}
            {currentPage && (
              <div className="canvas-pane">
                <NoteCanvas
                  page={currentPage}
                  pages={currentNotebook.pages}
                  currentPageIndex={currentPageIdx}
                  pageScrollDirection={preferences.pageScrollDirection || 'VERTICAL'}
                  onSelectPage={(idx) => {
                    setCurrentPageIdx(idx);
                    setLassoSelection(null);
                  }}
                  imageMap={imageMap}
                  activeTool={isPresentation ? 'LASER' : activeTool}
                  lassoMode={lassoMode}
                  penSettings={penSettings}
                  highlighterSettings={highlighterSettings}
                  eraserMode={eraserMode}
                  eraserRadiusPt={eraserRadiusPt}
                  inputMode={preferences.inputMode}
                  fingerRole={preferences.fingerRole}
                  zoomLockEnabled={preferences.zoomLockEnabled}
                  stabilizationConfig={currentStabilization}
                  holdToSnapEnabled={preferences.holdToSnapEnabled}
                  holdToSnapDelayMs={preferences.holdToSnapDelayMs}
                  scratchToEraseEnabled={preferences.scratchToEraseEnabled !== false}
                  shapeToolMode={shapeToolMode}
                  shapeArrowMode={shapeArrowMode}
                  shapeCurvePreset={shapeCurvePreset}
                  autoFillClosedShapes={preferences.autoFillClosedShapes}
                  writingGuideStyle={writingGuide}
                  lassoSelection={lassoSelection}
                  zoomBoxTargetRect={isZoomBoxOpen && !isReadOnly ? zoomTargetRect : null}
                  rulerVisible={rulerVisible}
                  isDarkTheme={preferences.darkMode}
                  isReadOnlyMode={isReadOnly}
                  isEyedropperMode={isEyedropper}
                  fitTrigger={fitTrigger}
                  onStrokeCompleted={(st) => {
                    mutatePage(currentPageIdx, (pg) => ({ ...pg, strokes: [...pg.strokes, st] }));
                  }}
                  onStrokeUpdated={(updated) => {
                    mutatePage(
                      currentPageIdx,
                      (pg) => ({
                        ...pg,
                        strokes: pg.strokes.map((s) => (s.id === updated.id ? updated : s)),
                      }),
                      false
                    );
                  }}
                  onScratchEraseStrokes={(b) => {
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      strokes: pg.strokes.filter((s) => {
                        const hit = s.points.some(
                          (pt) => pt.x >= b.left - 4 && pt.x <= b.right + 4 && pt.y >= b.top - 4 && pt.y <= b.bottom + 4
                        );
                        return !hit;
                      }),
                    }));
                    showBanner('スクラッチ消しで消去しました');
                  }}
                  onEraseAt={(x, y, r, mode) => {
                    mutatePage(
                      currentPageIdx,
                      (pg) => {
                        const newStrokes = SharedEngine.eraseAt(pg.strokes, x, y, r, mode);
                        const newMaskTapes =
                          mode === 'HIGHLIGHTER_ONLY'
                            ? pg.maskTapes
                            : pg.maskTapes.filter(
                                (mt) =>
                                  !(
                                    x >= mt.x - r * 0.5 &&
                                    x <= mt.x + mt.width + r * 0.5 &&
                                    y >= mt.y - r * 0.5 &&
                                    y <= mt.y + mt.height + r * 0.5
                                  )
                              );
                        return { ...pg, strokes: newStrokes, maskTapes: newMaskTapes };
                      },
                      false
                    );
                  }}
                  onEraseFinished={() => {
                    // Return to previous tool after 1-shot erase (just like Android app!)
                    if (activeTool === 'ERASER') setActiveTool(prevToolBeforeEraser);
                  }}
                  onLassoPolygonCompleted={(poly) => {
                    const sel = SharedEngine.findLassoPolygon(currentPage, poly, !!preferences.lassoRequireFullEnclosure);
                    setLassoSelection(sel);
                  }}
                  onLassoRectCompleted={(rect) => {
                    const sel = SharedEngine.findLassoRect(currentPage, rect, !!preferences.lassoRequireFullEnclosure);
                    setLassoSelection(sel);
                  }}
                  onSelectionMoved={(dx, dy) => {
                    if (!lassoSelection) return;
                    const sSet = new Set(lassoSelection.strokeIds);
                    const iSet = new Set(lassoSelection.imageIds);
                    const tSet = new Set(lassoSelection.textBoxIds);
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      strokes: pg.strokes.map((s) =>
                        sSet.has(s.id)
                          ? { ...s, points: s.points.map((pt) => ({ ...pt, x: pt.x + dx, y: pt.y + dy })) }
                          : s
                      ),
                      images: pg.images.map((im) => (iSet.has(im.id) ? { ...im, x: im.x + dx, y: im.y + dy } : im)),
                      textBoxes: pg.textBoxes.map((tb) => (tSet.has(tb.id) ? { ...tb, x: tb.x + dx, y: tb.y + dy } : tb)),
                    }));
                    setLassoSelection((prev) =>
                      prev && prev.bounds
                        ? {
                            ...prev,
                            bounds: {
                              left: prev.bounds.left + dx,
                              top: prev.bounds.top + dy,
                              right: prev.bounds.right + dx,
                              bottom: prev.bounds.bottom + dy,
                            },
                          }
                        : prev
                    );
                  }}
                  onSelectionScaledXY={handleSelectionScaledXY}
                  onSelectionRotated={handleSelectionRotated}
                  onSelectionCleared={() => setLassoSelection(null)}
                  onTextTap={(x, y, existing, viewX, viewY) => {
                    if (existing && activeTool !== 'TEXT') {
                      const alreadySelected =
                        lassoSelection &&
                        lassoSelection.textBoxIds.length === 1 &&
                        lassoSelection.textBoxIds[0] === existing.id &&
                        lassoSelection.strokeIds.length === 0 &&
                        lassoSelection.imageIds.length === 0;
                      if (!alreadySelected) {
                        const estW = Math.max(80, Math.min(260, existing.text.length * existing.fontSizePt * 0.75 + 20));
                        const estH = Math.max(28, existing.fontSizePt * 1.8);
                        setLassoSelection({
                          strokeIds: [],
                          imageIds: [],
                          textBoxIds: [existing.id],
                          bounds: {
                            left: existing.x - 4,
                            top: existing.y - 4,
                            right: existing.x + estW,
                            bottom: existing.y + estH,
                          },
                        });
                        return;
                      }
                    }
                    setTextSelection({ start: 0, end: 0 });
                    setEditingText({
                      existing,
                      x: existing ? existing.x : x,
                      y: existing ? existing.y : y,
                      viewX,
                      viewY,
                      text: existing ? existing.text : '',
                      fontSizePt: existing ? existing.fontSizePt : textStyle.fontSizePt,
                      colorArgb: existing ? existing.colorArgb : textStyle.colorArgb,
                      fontFamily: existing?.fontFamily ?? textStyle.fontFamily,
                      isBold: existing?.isBold ?? textStyle.isBold,
                      isItalic: existing?.isItalic ?? textStyle.isItalic,
                      isUnderline: existing?.isUnderline ?? textStyle.isUnderline,
                      isVertical: existing?.isVertical ?? textStyle.isVertical,
                      listStyle: existing?.listStyle ?? textStyle.listStyle,
                      spans: existing?.spans ? [...existing.spans] : [],
                      linkUrl: existing?.linkUrl ?? '',
                    });
                  }}
                  onEmptyAreaLongPress={(viewX, viewY, pageX, pageY) => {
                    setEmptyLongPressMenu({ viewX, viewY, pageX, pageY });
                  }}
                  onHyperlinkTap={(url) => {
                    if (url.toLowerCase().startsWith('page:')) {
                      const num = parseInt(url.slice(5).trim(), 10);
                      if (!isNaN(num) && num >= 1 && num <= currentNotebook.pages.length) {
                        setCurrentPageIdx(num - 1);
                        showBanner(`P.${num} へ移動しました`);
                      }
                    } else {
                      window.open(url.startsWith('http') ? url : `https://${url}`, '_blank', 'noopener');
                    }
                  }}
                  onMaskTapeCreated={(rect) => {
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      maskTapes: [
                        ...pg.maskTapes,
                        { id: uid(), x: rect.left, y: rect.top, width: rect.right - rect.left, height: rect.bottom - rect.top, isRevealed: false },
                      ],
                    }));
                  }}
                  onMaskTapeToggle={(id) => {
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      maskTapes: pg.maskTapes.map((mt) => (mt.id === id ? { ...mt, isRevealed: !mt.isRevealed } : mt)),
                    }));
                  }}
                  onMaskTapeDelete={(id) => {
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      maskTapes: pg.maskTapes.filter((mt) => mt.id !== id),
                    }));
                    showBanner(t('delete'));
                  }}
                  onZoomTargetMoved={setZoomTargetRect}
                  onEyedropperPicked={(argb) => {
                    setIsEyedropper(false);
                    if (activeTool === 'HIGHLIGHTER') setHighlighterSettings((h) => ({ ...h, colorArgb: argb }));
                    else setPenSettings((p) => ({ ...p, colorArgb: argb }));
                    showBanner(`スポイトで ${argbToHex(argb)} を取得しました`);
                  }}
                  onPdfRegionSelected={handlePdfRegionSelected}
                  onStatusFeedback={showBanner}
                  onZoomPercentChanged={setZoomPercent}
                  onViewportTransformChanged={setCanvasTransform}
                  hiddenTextBoxId={editingText?.existing?.id ?? null}
                  onSelectionViewRectChanged={setLassoViewRect}
                  onTwoFingerUndo={() => {
                    const act = preferences.twoFingerTapAction ?? 'UNDO';
                    if (act === 'UNDO') handleUndo();
                    else if (act === 'REDO') handleRedo();
                    else if (act === 'FIT_ZOOM') { setFitTrigger((n) => n + 1); showBanner('表示をリセットしました'); }
                    else if (act === 'TOGGLE_ERASER') setActiveTool((t) => (t === 'ERASER' ? 'PEN' : 'ERASER'));
                    else if (act === 'TOGGLE_LASSO') setActiveTool((t) => (t === 'LASSO' ? 'PEN' : 'LASSO'));
                  }}
                  onThreeFingerRedo={() => {
                    const act = preferences.threeFingerTapAction ?? 'REDO';
                    if (act === 'UNDO') handleUndo();
                    else if (act === 'REDO') handleRedo();
                    else if (act === 'FIT_ZOOM') { setFitTrigger((n) => n + 1); showBanner('表示をリセットしました'); }
                    else if (act === 'TOGGLE_ERASER') setActiveTool((t) => (t === 'ERASER' ? 'PEN' : 'ERASER'));
                    else if (act === 'TOGGLE_LASSO') setActiveTool((t) => (t === 'LASSO' ? 'PEN' : 'LASSO'));
                  }}
                  hasThreeFingerSwipeAction={
                    (preferences.threeFingerSwipeLeftAction ?? 'UNDO') !== 'NONE' ||
                    (preferences.threeFingerSwipeRightAction ?? 'REDO') !== 'NONE'
                  }
                  onThreeFingerSwipeLeft={() => {
                    const act = preferences.threeFingerSwipeLeftAction ?? 'UNDO';
                    if (act === 'UNDO') handleUndo();
                    else if (act === 'REDO') handleRedo();
                    else if (act === 'FIT_ZOOM') { setFitTrigger((n) => n + 1); showBanner('表示をリセットしました'); }
                    else if (act === 'TOGGLE_ERASER') setActiveTool((t) => (t === 'ERASER' ? 'PEN' : 'ERASER'));
                    else if (act === 'TOGGLE_LASSO') setActiveTool((t) => (t === 'LASSO' ? 'PEN' : 'LASSO'));
                  }}
                  onThreeFingerSwipeRight={() => {
                    const act = preferences.threeFingerSwipeRightAction ?? 'REDO';
                    if (act === 'UNDO') handleUndo();
                    else if (act === 'REDO') handleRedo();
                    else if (act === 'FIT_ZOOM') { setFitTrigger((n) => n + 1); showBanner('表示をリセットしました'); }
                    else if (act === 'TOGGLE_ERASER') setActiveTool((t) => (t === 'ERASER' ? 'PEN' : 'ERASER'));
                    else if (act === 'TOGGLE_LASSO') setActiveTool((t) => (t === 'LASSO' ? 'PEN' : 'LASSO'));
                  }}
                />

                {/* Mask Tape Quick Bar (Reveal All / Hide All / Delete All) */}
                {!isPresentation && !isReadOnly && activeTool === 'TAPE' && currentPage.maskTapes.length > 0 && (
                  <div className="lasso-bar">
                    <button
                      className="btn-secondary small"
                      onClick={() => {
                        const allRev = currentPage.maskTapes.every((mt) => mt.isRevealed);
                        mutatePage(currentPageIdx, (pg) => ({
                          ...pg,
                          maskTapes: pg.maskTapes.map((mt) => ({ ...mt, isRevealed: !allRev })),
                        }));
                      }}
                    >
                      <Eye size={13} /> {currentPage.maskTapes.every((mt) => mt.isRevealed) ? 'すべて隠す' : 'すべて表示'}
                    </button>
                    <button
                      className="btn-danger"
                      style={{ padding: '4px 10px', fontSize: 12 }}
                      onClick={() => {
                        mutatePage(currentPageIdx, (pg) => ({ ...pg, maskTapes: [] }));
                      }}
                    >
                      <Trash2 size={13} /> {t('delete')} ({currentPage.maskTapes.length})
                    </button>
                  </div>
                )}

                {/* Movable Floating Undo / Redo Bar (below toolbar, draggable without 6-dot grip, clamped inside canvas) */}
                {!hideEditorChrome && !isReadOnly && (
                  <div
                    onPointerDown={(e) => {
                      if ((e.target as HTMLElement).closest('button')) return;
                      e.stopPropagation();
                      const sx = e.clientX, sy = e.clientY;
                      const bx = undoBarPos.x, by = undoBarPos.y;
                      const onMove = (ev: PointerEvent) =>
                        setUndoBarPos({
                          x: Math.min(0, Math.max(-(window.innerWidth - 110), bx + (ev.clientX - sx))),
                          y: Math.max(0, Math.min(window.innerHeight - 160, by + (ev.clientY - sy))),
                        });
                      const onUp = () => {
                        window.removeEventListener('pointermove', onMove);
                        window.removeEventListener('pointerup', onUp);
                      };
                      window.addEventListener('pointermove', onMove);
                      window.addEventListener('pointerup', onUp);
                    }}
                    style={{
                      position: 'absolute',
                      top: Math.max(0, 10 + undoBarPos.y),
                      right: 12 - Math.min(0, undoBarPos.x),
                      zIndex: 28,
                      display: 'flex',
                      alignItems: 'center',
                      gap: 4,
                      padding: '4px 6px',
                      borderRadius: 999,
                      background: 'var(--surface, #fff)',
                      border: '1px solid var(--border, #e2e8f0)',
                      boxShadow: '0 4px 14px rgba(0,0,0,0.14)',
                      touchAction: 'none',
                      cursor: 'grab',
                    }}
                  >
                    <button className="icon-btn" disabled={undoCount === 0} onClick={handleUndo} title="戻す (Ctrl+Z)">
                      <Undo2 size={16} />
                    </button>
                    <button className="icon-btn" disabled={redoCount === 0} onClick={handleRedo} title="進む (Ctrl+Y)">
                      <Redo2 size={16} />
                    </button>
                  </div>
                )}

                {/* Movable Floating Shape Tool Bar (Line/Curve/Arrow, Rectangle, Circle + re-tap settings, clamped below toolbar) */}
                {!isPresentation && !isReadOnly && activeTool === 'SHAPE' && (
                  <div
                    style={{
                      position: 'absolute',
                      top: Math.max(0, 10 + shapeBarPos.y),
                      left: `calc(50% + ${shapeBarPos.x}px)`,
                      transform: 'translateX(-50%)',
                      zIndex: 28,
                      display: 'flex',
                      flexDirection: 'column',
                      alignItems: 'center',
                      gap: 8,
                    }}
                  >
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: 6,
                        padding: '5px 10px',
                        borderRadius: 999,
                        background: 'var(--surface, #fff)',
                        border: '1px solid var(--border, #e2e8f0)',
                        boxShadow: '0 4px 16px rgba(0,0,0,0.16)',
                        touchAction: 'none',
                      }}
                    >
                      <span
                        style={{ display: 'inline-flex', alignItems: 'center', cursor: 'grab', opacity: 0.55 }}
                        onPointerDown={(e) => {
                          e.stopPropagation();
                          const sx = e.clientX, sy = e.clientY;
                          const bx = shapeBarPos.x, by = shapeBarPos.y;
                          const maxHalf = Math.max(80, window.innerWidth * 0.42);
                          const onMove = (ev: PointerEvent) =>
                            setShapeBarPos({
                              x: Math.max(-maxHalf, Math.min(maxHalf, bx + (ev.clientX - sx))),
                              y: Math.max(0, Math.min(window.innerHeight - 160, by + (ev.clientY - sy))),
                            });
                          const onUp = () => {
                            window.removeEventListener('pointermove', onMove);
                            window.removeEventListener('pointerup', onUp);
                          };
                          window.addEventListener('pointermove', onMove);
                          window.addEventListener('pointerup', onUp);
                        }}
                      >
                        <GripVertical size={14} />
                      </span>
                      <button
                        type="button"
                        className={`icon-btn ${shapeToolMode === 'LINE_CURVE_ARROW' ? 'active' : ''}`}
                        title="直線・曲線・矢印（再タップで設定）"
                        onClick={() => {
                          if (shapeToolMode === 'LINE_CURVE_ARROW') setShowShapeSettingsPopover((v) => !v);
                          else setShapeToolMode('LINE_CURVE_ARROW');
                        }}
                      >
                        {shapeArrowMode === 'NONE' ? <Minus size={16} /> : shapeArrowMode === 'END' ? <ArrowRight size={16} /> : <ArrowLeftRight size={16} />}
                      </button>
                      <button
                        type="button"
                        className={`icon-btn ${shapeToolMode === 'CURVE' ? 'active' : ''}`}
                        title="曲線特化（数学グラフ曲線）"
                        onClick={() => {
                          if (shapeToolMode === 'CURVE') {
                            setShowCurvePresetPopover((v) => !v);
                            setShowShapeSettingsPopover(false);
                            setShowShapeWidthPopover(false);
                          } else {
                            setShapeToolMode('CURVE');
                            setShowShapeSettingsPopover(false);
                          }
                        }}
                      >
                        <Activity size={16} />
                      </button>
                      <button
                        type="button"
                        className={`icon-btn ${shapeToolMode === 'RECTANGLE' ? 'active' : ''}`}
                        title="四角（再タップで設定）"
                        onClick={() => {
                          if (shapeToolMode === 'RECTANGLE') {
                            setShowShapeSettingsPopover((v) => !v);
                            setShowCurvePresetPopover(false);
                            setShowShapeWidthPopover(false);
                          } else {
                            setShapeToolMode('RECTANGLE');
                            setShowCurvePresetPopover(false);
                          }
                        }}
                      >
                        <Square size={16} />
                      </button>
                      <button
                        type="button"
                        className={`icon-btn ${shapeToolMode === 'ELLIPSE' ? 'active' : ''}`}
                        title="円（再タップで設定）"
                        onClick={() => {
                          if (shapeToolMode === 'ELLIPSE') {
                            setShowShapeSettingsPopover((v) => !v);
                            setShowCurvePresetPopover(false);
                            setShowShapeWidthPopover(false);
                          } else {
                            setShapeToolMode('ELLIPSE');
                            setShowCurvePresetPopover(false);
                          }
                        }}
                      >
                        <Circle size={16} />
                      </button>
                      {shapeToolMode === 'CURVE' && (
                        <>
                          <span style={{ width: 1, height: 18, background: 'var(--border, #cbd5e1)' }} />
                          <button
                            type="button"
                            onClick={() => {
                              setShowCurvePresetPopover((v) => !v);
                              setShowShapeSettingsPopover(false);
                              setShowShapeWidthPopover(false);
                            }}
                            style={{
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: 4,
                              padding: '4px 10px',
                              borderRadius: 999,
                              border: 'none',
                              background: 'rgba(37, 99, 235, 0.14)',
                              color: 'var(--accent, #2563eb)',
                              fontSize: 12,
                              fontWeight: 600,
                              cursor: 'pointer',
                              whiteSpace: 'nowrap',
                            }}
                          >
                            {MATH_CURVE_PRESETS.find((c) => c.id === shapeCurvePreset)?.shortLabelJa ?? '二次関数 x²'}
                            <ChevronDown size={12} />
                          </button>
                        </>
                      )}
                      <span style={{ width: 1, height: 18, background: 'var(--border, #cbd5e1)' }} />
                      <button
                        type="button"
                        title="線の太さを調整"
                        onClick={() => {
                          setShowShapeWidthPopover((v) => !v);
                          setShowShapeSettingsPopover(false);
                          setShowCurvePresetPopover(false);
                        }}
                        style={{
                          padding: '4px 8px',
                          borderRadius: 999,
                          border: '1px solid var(--border, #cbd5e1)',
                          background: 'var(--surface-2, #f1f5f9)',
                          color: 'var(--text, #0f172a)',
                          fontSize: 11,
                          fontWeight: 600,
                          fontFamily: 'ui-monospace, SFMono-Regular, Menlo, monospace',
                          cursor: 'pointer',
                          whiteSpace: 'nowrap',
                        }}
                      >
                        {penSettings.widthPt.toFixed(1)}pt
                      </button>
                      {[0xff1a1c20 | 0, 0xff1d4ed8 | 0, 0xffdc2626 | 0, 0xff15803d | 0, 0xffd97706 | 0].map((argb) => {
                        const hex = '#' + (argb & 0xffffff).toString(16).padStart(6, '0');
                        const sel = penSettings.colorArgb === argb;
                        return (
                          <button
                            key={argb}
                            type="button"
                            onClick={() => setPenSettings((p) => ({ ...p, colorArgb: argb }))}
                            style={{
                              width: 20,
                              height: 20,
                              borderRadius: '50%',
                              background: hex,
                              border: sel ? '2.5px solid var(--accent, #2563eb)' : '1px solid rgba(0,0,0,0.2)',
                              cursor: 'pointer',
                              padding: 0,
                            }}
                          />
                        );
                      })}
                    </div>

                    {showCurvePresetPopover && (
                      <div
                        style={{
                          width: 250,
                          maxHeight: 340,
                          overflowY: 'auto',
                          padding: 10,
                          borderRadius: 14,
                          background: 'var(--surface, #fff)',
                          border: '1px solid var(--border, #e2e8f0)',
                          boxShadow: '0 8px 24px rgba(0,0,0,0.18)',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: 4,
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 4 }}>
                          <strong style={{ fontSize: 12 }}>変換する曲線を選択</strong>
                          <button className="icon-btn" onClick={() => setShowCurvePresetPopover(false)}>×</button>
                        </div>
                        {MATH_CURVE_PRESETS.map((preset) => {
                          const isSel = shapeCurvePreset === preset.id;
                          return (
                            <button
                              key={preset.id}
                              type="button"
                              onClick={() => {
                                setShapeCurvePreset(preset.id);
                                setShowCurvePresetPopover(false);
                              }}
                              style={{
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'space-between',
                                padding: '7px 10px',
                                borderRadius: 8,
                                border: 'none',
                                background: isSel ? 'rgba(37, 99, 235, 0.14)' : 'var(--surface-2, #f8fafc)',
                                color: isSel ? 'var(--accent, #2563eb)' : 'var(--text, #0f172a)',
                                textAlign: 'left',
                                cursor: 'pointer',
                              }}
                            >
                              <div>
                                <div style={{ fontSize: 13, fontWeight: 600 }}>{preset.shortLabelJa}</div>
                                <div style={{ fontSize: 10, opacity: 0.7 }}>{preset.detailJa}</div>
                              </div>
                              {isSel && <Check size={14} />}
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {showShapeWidthPopover && (
                      <div
                        style={{
                          width: 235,
                          padding: 12,
                          borderRadius: 14,
                          background: 'var(--surface, #fff)',
                          border: '1px solid var(--border, #e2e8f0)',
                          boxShadow: '0 8px 24px rgba(0,0,0,0.18)',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: 8,
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <strong style={{ fontSize: 12 }}>線の太さ</strong>
                          <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--accent, #2563eb)', fontFamily: 'ui-monospace, monospace' }}>
                            {penSettings.widthPt.toFixed(1)} pt
                          </span>
                        </div>
                        <div
                          style={{
                            width: '100%',
                            height: Math.max(1.5, Math.min(16, penSettings.widthPt)),
                            borderRadius: 999,
                            background: argbToHex(penSettings.colorArgb),
                            margin: '4px 0',
                          }}
                        />
                        <input
                          type="range"
                          min={0.5}
                          max={16}
                          step={0.5}
                          value={Math.max(0.5, Math.min(16, penSettings.widthPt))}
                          onChange={(e) => setPenSettings((p) => ({ ...p, widthPt: parseFloat(e.target.value) }))}
                        />
                        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 10, opacity: 0.65 }}>
                          <span>0.5</span>
                          <span>4</span>
                          <span>8</span>
                          <span>12</span>
                          <span>16pt</span>
                        </div>
                      </div>
                    )}

                    {showShapeSettingsPopover && (
                      <div
                        style={{
                          width: 270,
                          padding: 12,
                          borderRadius: 14,
                          background: 'var(--surface, #fff)',
                          border: '1px solid var(--border, #e2e8f0)',
                          boxShadow: '0 8px 24px rgba(0,0,0,0.18)',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: 10,
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <strong style={{ fontSize: 13 }}>図形ツール設定</strong>
                          <button className="icon-btn" onClick={() => setShowShapeSettingsPopover(false)}>×</button>
                        </div>
                        {shapeToolMode === 'LINE_CURVE_ARROW' && (
                          <div>
                            <div className="muted" style={{ fontSize: 11, marginBottom: 4 }}>矢印</div>
                            <div className="chip-row">
                              {([
                                ['NONE', '矢印なし'],
                                ['END', '終端のみ'],
                                ['BOTH', '両端'],
                              ] as const).map(([val, lbl]) => (
                                <button
                                  key={val}
                                  className={`chip ${shapeArrowMode === val ? 'active' : ''}`}
                                  onClick={() => setShapeArrowMode(val)}
                                >
                                  {lbl}
                                </button>
                              ))}
                            </div>
                          </div>
                        )}
                        <label className="switch-row" style={{ margin: 0 }}>
                          <span style={{ fontSize: 12 }}><strong>閉じた図形を半透明塗りつぶし</strong></span>
                          <input
                            type="checkbox"
                            checked={preferences.autoFillClosedShapes}
                            onChange={(e) => updatePrefs({ autoFillClosedShapes: e.target.checked })}
                          />
                        </label>
                        <div className="chip-row">
                          {([
                            ['SOLID', '実線'],
                            ['DASHED', '破線'],
                            ['DOTTED', '点線'],
                          ] as const).map(([val, lbl]) => (
                            <button
                              key={val}
                              className={`chip ${penSettings.lineStyle === val ? 'active' : ''}`}
                              onClick={() => setPenSettings((p) => ({ ...p, lineStyle: val }))}
                            >
                              {lbl}
                            </button>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>
                )}

                {/* Movable Floating Pen Bar */}
                {!isPresentation && !isReadOnly && (activeTool === 'PEN' || activeTool === 'HIGHLIGHTER') && (
                  <FloatingPenBar
                    penType={currentBarPenType}
                    config={
                      preferences.penBarConfigs[currentBarPenType] ?? {
                        widthPresets: [0.8, 2.0, 4.0],
                        selectedWidthIndex: 1,
                        paletteColors: [0xff1a1c20 | 0, 0xff1d4ed8 | 0, 0xffdc2626 | 0, 0xff15803d | 0],
                      }
                    }
                    currentColorArgb={activeTool === 'HIGHLIGHTER' ? highlighterSettings.colorArgb : penSettings.colorArgb}
                    currentWidthPt={activeTool === 'HIGHLIGHTER' ? highlighterSettings.widthPt : penSettings.widthPt}
                    currentLineStyle={activeTool === 'HIGHLIGHTER' ? 'SOLID' : penSettings.lineStyle}
                    isEyedropperActive={isEyedropper}
                    onToggleEyedropper={() => {
                      setIsEyedropper((v) => !v);
                      showBanner('スポイト：ページ上をタップして色を取得');
                    }}
                    onSelectSlot={handleSelectQuickSlot}
                    onUpdateSlot={handleUpdateQuickSlot}
                    onSelectColor={(argb) => {
                      if (activeTool === 'HIGHLIGHTER') setHighlighterSettings((h) => ({ ...h, colorArgb: argb }));
                      else setPenSettings((p) => ({ ...p, colorArgb: argb }));
                    }}
                    onAddPaletteColor={(argb) => {
                      const cfg = preferences.penBarConfigs[currentBarPenType];
                      if (!cfg) return;
                      const cols = cfg.paletteColors.includes(argb) ? cfg.paletteColors : [...cfg.paletteColors, argb].slice(-12);
                      updatePrefs({
                        penBarConfigs: { ...preferences.penBarConfigs, [currentBarPenType]: { ...cfg, paletteColors: cols } },
                      });
                    }}
                    onRemovePaletteColor={(argb) => {
                      const cfg = preferences.penBarConfigs[currentBarPenType];
                      if (!cfg || cfg.paletteColors.length <= 1) return;
                      updatePrefs({
                        penBarConfigs: {
                          ...preferences.penBarConfigs,
                          [currentBarPenType]: { ...cfg, paletteColors: cfg.paletteColors.filter((c) => c !== argb) },
                        },
                      });
                    }}
                  />
                )}

                {/* Movable Floating Text Formatting Bar (shown in Text tool, inline editing, or when a TextBox is selected) */}
                {!isPresentation && !isReadOnly && (() => {
                  const selectedSingleTb =
                    lassoSelection &&
                    lassoSelection.textBoxIds.length === 1 &&
                    lassoSelection.strokeIds.length === 0 &&
                    lassoSelection.imageIds.length === 0
                      ? currentPage.textBoxes.find((tb) => tb.id === lassoSelection.textBoxIds[0]) ?? null
                      : null;
                  if (activeTool !== 'TEXT' && !editingText && !selectedSingleTb) return null;
                  const activeFont = editingText?.fontFamily ?? selectedSingleTb?.fontFamily ?? textStyle.fontFamily;
                  const activeSize = editingText?.fontSizePt ?? selectedSingleTb?.fontSizePt ?? textStyle.fontSizePt;
                  const activeColor = editingText?.colorArgb ?? selectedSingleTb?.colorArgb ?? textStyle.colorArgb;
                  const activeBold = editingText?.isBold ?? selectedSingleTb?.isBold ?? textStyle.isBold;
                  const activeItalic = editingText?.isItalic ?? selectedSingleTb?.isItalic ?? textStyle.isItalic;
                  const activeUnderline = editingText?.isUnderline ?? selectedSingleTb?.isUnderline ?? textStyle.isUnderline;
                  const activeVertical = editingText?.isVertical ?? selectedSingleTb?.isVertical ?? textStyle.isVertical;
                  const activeList = editingText?.listStyle ?? selectedSingleTb?.listStyle ?? textStyle.listStyle;
                  const fontOrder: Array<'SYSTEM' | 'SERIF' | 'MONOSPACE' | 'ROUNDED'> = ['SYSTEM', 'SERIF', 'MONOSPACE', 'ROUNDED'];
                  const fontLabels: Record<string, string> = { SYSTEM: 'ゴシック', SERIF: '明朝', MONOSPACE: '等幅', ROUNDED: '丸' };
                  const startDragTextBar = (downEv: React.PointerEvent<HTMLDivElement>) => {
                    downEv.stopPropagation();
                    downEv.preventDefault();
                    const sx = downEv.clientX;
                    const sy = downEv.clientY;
                    const ox = textBarOffset.x;
                    const oy = textBarOffset.y;
                    const onMove = (ev: PointerEvent) => {
                      const nx = Math.max(-window.innerWidth * 0.45, Math.min(window.innerWidth * 0.45, ox + (ev.clientX - sx)));
                      const ny = Math.max(0, Math.min(window.innerHeight - 180, oy + (ev.clientY - sy)));
                      setTextBarOffset({ x: nx, y: ny });
                    };
                    const onUp = () => {
                      window.removeEventListener('pointermove', onMove);
                      window.removeEventListener('pointerup', onUp);
                    };
                    window.addEventListener('pointermove', onMove);
                    window.addEventListener('pointerup', onUp);
                  };
                  return (
                    <div
                      style={{
                        position: 'absolute',
                        top: 10 + textBarOffset.y,
                        left: `calc(50% + ${textBarOffset.x}px)`,
                        transform: 'translateX(-50%)',
                        zIndex: 45,
                        display: 'flex',
                        alignItems: 'center',
                        gap: 4,
                        padding: '4px 8px',
                        borderRadius: 22,
                        background: 'var(--panel-bg, rgba(255,255,255,0.96))',
                        border: '1px solid var(--border, #e2e8f0)',
                        boxShadow: '0 4px 16px rgba(15,23,42,0.14)',
                        maxWidth: 'calc(100% - 20px)',
                        overflowX: 'auto',
                      }}
                      onMouseDown={(e) => e.preventDefault()}
                    >
                      <div
                        onPointerDown={startDragTextBar}
                        onDoubleClick={() => setTextBarOffset({ x: 0, y: 0 })}
                        title="ドラッグしてバーを移動（ダブルクリックで戻す）"
                        style={{
                          cursor: 'grab',
                          padding: '2px 4px',
                          fontSize: 13,
                          color: '#64748b',
                          userSelect: 'none',
                          touchAction: 'none',
                        }}
                      >
                        ⠿
                      </div>
                      {!editingText && selectedSingleTb && (
                        <button
                          className="icon-btn"
                          title="テキストを編集"
                          style={{ color: '#2563eb' }}
                          onClick={() => {
                            setTextSelection({ start: 0, end: 0 });
                            setEditingText({
                              existing: selectedSingleTb,
                              x: selectedSingleTb.x,
                              y: selectedSingleTb.y,
                              maxWidthPt: selectedSingleTb.maxWidthPt,
                              text: selectedSingleTb.text,
                              fontSizePt: selectedSingleTb.fontSizePt,
                              colorArgb: selectedSingleTb.colorArgb,
                              fontFamily: selectedSingleTb.fontFamily ?? textStyle.fontFamily,
                              isBold: selectedSingleTb.isBold ?? false,
                              isItalic: selectedSingleTb.isItalic ?? false,
                              isUnderline: selectedSingleTb.isUnderline ?? false,
                              isVertical: selectedSingleTb.isVertical ?? false,
                              listStyle: selectedSingleTb.listStyle ?? 'NONE',
                              spans: selectedSingleTb.spans ? [...selectedSingleTb.spans] : [],
                              linkUrl: selectedSingleTb.linkUrl ?? '',
                            });
                          }}
                        >
                          <Edit3 size={14} />
                        </button>
                      )}
                      <button
                        className="chip-btn"
                        style={{ fontSize: 11, padding: '3px 8px', whiteSpace: 'nowrap' }}
                        title="フォント切替"
                        onClick={() => {
                          const next = fontOrder[(fontOrder.indexOf(activeFont) + 1) % fontOrder.length];
                          applyTextStylePatch({ fontFamily: next });
                        }}
                      >
                        {fontLabels[activeFont] ?? 'ゴシック'}
                      </button>
                      <button
                        className="icon-btn"
                        title="文字を小さく"
                        onClick={() => applyTextStylePatch({ fontSizePt: Math.max(8, activeSize - 2) })}
                      >
                        −
                      </button>
                      <span style={{ fontSize: 12, minWidth: 22, textAlign: 'center', fontWeight: 600 }}>{activeSize}</span>
                      <button
                        className="icon-btn"
                        title="文字を大きく"
                        onClick={() => applyTextStylePatch({ fontSizePt: Math.min(48, activeSize + 2) })}
                      >
                        ＋
                      </button>
                      <button
                        className={`chip-btn ${activeBold ? 'active' : ''}`}
                        style={{ fontWeight: 700, padding: '2px 7px' }}
                        title="太字"
                        onClick={() => applyTextStylePatch({ isBold: !activeBold })}
                      >
                        B
                      </button>
                      <button
                        className={`chip-btn ${activeItalic ? 'active' : ''}`}
                        style={{ fontStyle: 'italic', padding: '2px 7px' }}
                        title="斜体"
                        onClick={() => applyTextStylePatch({ isItalic: !activeItalic })}
                      >
                        I
                      </button>
                      <button
                        className={`chip-btn ${activeUnderline ? 'active' : ''}`}
                        style={{ textDecoration: 'underline', padding: '2px 7px' }}
                        title="下線"
                        onClick={() => applyTextStylePatch({ isUnderline: !activeUnderline })}
                      >
                        U
                      </button>
                      <button
                        className={`chip-btn ${activeVertical ? 'active' : ''}`}
                        style={{ padding: '2px 7px', fontSize: 11 }}
                        title="縦書き切替"
                        onClick={() => applyTextStylePatch({ isVertical: !activeVertical })}
                      >
                        縦
                      </button>
                      {([
                        ['BULLET', '•'],
                        ['NUMBERED', '1.'],
                        ['CHECKLIST', '☐'],
                      ] as const).map(([key, iconTxt]) => (
                        <button
                          key={key}
                          className={`chip-btn ${activeList === key ? 'active' : ''}`}
                          style={{ padding: '2px 7px', fontSize: 12 }}
                          title="箇条書き"
                          onClick={() => applyTextStylePatch({ listStyle: activeList === key ? 'NONE' : key })}
                        >
                          {iconTxt}
                        </button>
                      ))}
                      {[0xff1a1c20 | 0, 0xff1d4ed8 | 0, 0xffdc2626 | 0, 0xff15803d | 0, 0xff7c3aed | 0].map((argb) => (
                        <button
                          key={argb}
                          style={{
                            width: 18,
                            height: 18,
                            minWidth: 18,
                            borderRadius: '50%',
                            background: argbToHex(argb),
                            border: activeColor === argb ? '2px solid #2563eb' : '1px solid rgba(0,0,0,0.25)',
                            cursor: 'pointer',
                          }}
                          onClick={() => applyTextStylePatch({ colorArgb: argb })}
                        />
                      ))}
                      {editingText && textSelection.end > textSelection.start && (
                        <span
                          style={{
                            fontSize: 10,
                            fontWeight: 700,
                            padding: '2px 7px',
                            borderRadius: 10,
                            background: 'rgba(37,99,235,0.14)',
                            color: '#2563eb',
                            whiteSpace: 'nowrap',
                          }}
                        >
                          選択中
                        </span>
                      )}
                      {editingText && editingText.existing && (
                        <button
                          className="icon-btn"
                          title="削除"
                          style={{ color: '#dc2626' }}
                          onClick={() => {
                            const id = editingText.existing!.id;
                            mutatePage(currentPageIdx, (pg) => ({
                              ...pg,
                              textBoxes: pg.textBoxes.filter((tb) => tb.id !== id),
                            }));
                            setEditingText(null);
                            setTextSelection({ start: 0, end: 0 });
                          }}
                        >
                          <Trash2 size={14} />
                        </button>
                      )}
                      {editingText && (
                        <button
                          className="btn-primary small"
                          style={{ padding: '3px 10px', fontSize: 11, whiteSpace: 'nowrap' }}
                          onClick={commitInlineText}
                        >
                          完了
                        </button>
                      )}
                    </div>
                  );
                })()}

                {/* Word-style In-Place TextBox Editor (transparent, exact canvas coordinates & zoom scale!) */}
                {editingText && (() => {
                  const cssFontFor = (fam?: string) =>
                    fam === 'SERIF'
                      ? 'Georgia, "Noto Serif JP", serif'
                      : fam === 'MONOSPACE'
                        ? 'ui-monospace, SFMono-Regular, Menlo, monospace'
                        : fam === 'ROUNDED'
                          ? '"Hiragino Maru Gothic ProN", "M PLUS Rounded 1c", sans-serif'
                          : 'system-ui, -apple-system, sans-serif';
                  const cssFont = cssFontFor(editingText.fontFamily);
                  const sc = Math.max(0.25, canvasTransform.scale);
                  const leftPx = editingText.x * sc + canvasTransform.panX;
                  const topPx = editingText.y * sc + canvasTransform.panY;
                  const widthPt = editingText.maxWidthPt ?? editingText.existing?.maxWidthPt ?? 220;
                  const widthPx = Math.max(76, widthPt * sc);
                  const scaledFontPx = Math.max(10, Math.min(120, editingText.fontSizePt * sc));
                  const lineCount = Math.max(1, editingText.text.split('\n').length);
                  const syncSel = (el: HTMLTextAreaElement) => {
                    const s = el.selectionStart ?? 0;
                    const en = el.selectionEnd ?? 0;
                    setTextSelection((prev) => (prev.start === s && prev.end === en ? prev : { start: s, end: en }));
                  };
                  const startDragMove = (downEvent: React.PointerEvent<HTMLDivElement>) => {
                    downEvent.stopPropagation();
                    downEvent.preventDefault();
                    const startX = downEvent.clientX;
                    const startY = downEvent.clientY;
                    const origX = editingText.x;
                    const origY = editingText.y;
                    const onMove = (ev: PointerEvent) => {
                      const nx = Math.max(0, origX + (ev.clientX - startX) / sc);
                      const ny = Math.max(0, origY + (ev.clientY - startY) / sc);
                      setEditingText((prev) => (prev ? { ...prev, x: nx, y: ny } : prev));
                    };
                    const onUp = () => {
                      window.removeEventListener('pointermove', onMove);
                      window.removeEventListener('pointerup', onUp);
                    };
                    window.addEventListener('pointermove', onMove);
                    window.addEventListener('pointerup', onUp);
                  };
                  const startDragResize = (downEvent: React.PointerEvent<HTMLDivElement>) => {
                    downEvent.stopPropagation();
                    downEvent.preventDefault();
                    const startX = downEvent.clientX;
                    const origW = widthPt;
                    const onMove = (ev: PointerEvent) => {
                      const nw = Math.max(70, Math.min(800, origW + (ev.clientX - startX) / sc));
                      setEditingText((prev) => (prev ? { ...prev, maxWidthPt: nw } : prev));
                    };
                    const onUp = () => {
                      window.removeEventListener('pointermove', onMove);
                      window.removeEventListener('pointerup', onUp);
                    };
                    window.addEventListener('pointermove', onMove);
                    window.addEventListener('pointerup', onUp);
                  };
                  return (
                    <>
                      <div
                        style={{ position: 'absolute', inset: 0, zIndex: 40 }}
                        onClick={commitInlineText}
                      />
                      <div
                        style={{
                          position: 'absolute',
                          left: leftPx,
                          top: topPx,
                          width: widthPx,
                          zIndex: 42,
                          background: 'transparent',
                          border: '1.2px solid #2563eb',
                          padding: 0,
                          boxSizing: 'border-box',
                        }}
                        onClick={(e) => e.stopPropagation()}
                      >
                        {/* Word-style top move grip */}
                        <div
                          onPointerDown={startDragMove}
                          title="ドラッグして移動"
                          style={{
                            position: 'absolute',
                            top: -9,
                            left: '50%',
                            transform: 'translateX(-50%)',
                            width: 28,
                            height: 6,
                            borderRadius: 3,
                            background: '#2563eb',
                            cursor: 'move',
                            touchAction: 'none',
                          }}
                        />
                        {/* Word-style right-edge width resize handle */}
                        <div
                          onPointerDown={startDragResize}
                          title="ドラッグして幅を調整"
                          style={{
                            position: 'absolute',
                            right: -6,
                            top: '50%',
                            transform: 'translateY(-50%)',
                            width: 11,
                            height: 11,
                            borderRadius: '50%',
                            background: '#ffffff',
                            border: '1.5px solid #2563eb',
                            cursor: 'ew-resize',
                            touchAction: 'none',
                          }}
                        />
                        {/* Word-style corner dots */}
                        {[
                          { left: -4, top: -4 },
                          { right: -4, top: -4 },
                          { left: -4, bottom: -4 },
                          { right: -4, bottom: -4 },
                        ].map((pos, i) => (
                          <div
                            key={i}
                            style={{
                              position: 'absolute',
                              ...pos,
                              width: 7,
                              height: 7,
                              borderRadius: '50%',
                              background: '#ffffff',
                              border: '1.2px solid #2563eb',
                              pointerEvents: 'none',
                            }}
                          />
                        ))}

                        <textarea
                          autoFocus
                          rows={lineCount}
                          value={editingText.text}
                          placeholder={
                            editingText.listStyle === 'BULLET'
                              ? '• 入力...'
                              : editingText.listStyle === 'NUMBERED'
                                ? '1. 入力...'
                                : editingText.listStyle === 'CHECKLIST'
                                  ? '☐ 入力...'
                                  : 'テキストを入力...'
                          }
                          onSelect={(e) => syncSel(e.currentTarget)}
                          onKeyUp={(e) => syncSel(e.currentTarget)}
                          onMouseUp={(e) => syncSel(e.currentTarget)}
                          onTouchEnd={(e) => syncSel(e.currentTarget)}
                          onChange={(e) => {
                            const val = e.target.value;
                            const trimmed = val.trim();
                            const isUrl = /^https?:\/\/\S+$/i.test(trimmed);
                            if (isUrl && editingText.text.trim() && !/^https?:\/\/\S+$/i.test(editingText.text.trim())) {
                              setEditingText({ ...editingText, linkUrl: trimmed });
                            } else {
                              const nextSpans = adjustWebTextSpans(editingText.text, val, editingText.spans);
                              setEditingText({ ...editingText, text: val, spans: nextSpans });
                            }
                            syncSel(e.currentTarget);
                          }}
                          style={{
                            width: '100%',
                            minHeight: editingText.isVertical ? Math.max(120, scaledFontPx * 6) : undefined,
                            display: 'block',
                            border: 'none',
                            outline: 'none',
                            resize: 'none',
                            overflow: 'hidden',
                            padding: 0,
                            margin: 0,
                            background: 'transparent',
                            writingMode: editingText.isVertical ? 'vertical-rl' : 'horizontal-tb',
                            fontFamily: cssFont,
                            fontSize: scaledFontPx,
                            fontWeight: editingText.isBold ? 700 : 400,
                            fontStyle: editingText.isItalic ? 'italic' : 'normal',
                            textDecoration: editingText.isUnderline ? 'underline' : 'none',
                            color: editingText.spans.length > 0 ? 'transparent' : argbToHex(editingText.colorArgb),
                            caretColor: argbToHex(editingText.colorArgb),
                            lineHeight: 1.35,
                            position: 'relative',
                            zIndex: 2,
                          }}
                        />
                        {editingText.spans.length > 0 && editingText.text.length > 0 && (
                          <div
                            style={{
                              position: 'absolute',
                              inset: 0,
                              pointerEvents: 'none',
                              writingMode: editingText.isVertical ? 'vertical-rl' : 'horizontal-tb',
                              whiteSpace: 'pre-wrap',
                              wordBreak: 'break-word',
                              lineHeight: 1.35,
                              zIndex: 1,
                            }}
                          >
                            {Array.from(editingText.text).map((ch, idx) => {
                              let fam: string = editingText.fontFamily;
                              let sz = editingText.fontSizePt;
                              let col = editingText.colorArgb;
                              let b = editingText.isBold;
                              let it = editingText.isItalic;
                              let ul = editingText.isUnderline;
                              for (const sp of editingText.spans) {
                                if (idx >= sp.start && idx < sp.end) {
                                  if (sp.fontFamily !== undefined) fam = sp.fontFamily;
                                  if (sp.fontSizePt !== undefined) sz = sp.fontSizePt;
                                  if (sp.colorArgb !== undefined) col = sp.colorArgb;
                                  if (sp.isBold !== undefined) b = sp.isBold;
                                  if (sp.isItalic !== undefined) it = sp.isItalic;
                                  if (sp.isUnderline !== undefined) ul = sp.isUnderline;
                                }
                              }
                              return (
                                <span
                                  key={idx}
                                  style={{
                                    fontFamily: cssFontFor(fam),
                                    fontSize: Math.max(10, Math.min(120, sz * sc)),
                                    color: argbToHex(col),
                                    fontWeight: b ? 700 : 400,
                                    fontStyle: it ? 'italic' : 'normal',
                                    textDecoration: ul ? 'underline' : 'none',
                                  }}
                                >
                                  {ch}
                                </span>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    </>
                  );
                })()}

                {/* Empty-Area Long-Press Context Pill (Paste / Insert Text / Insert Image) */}
                {emptyLongPressMenu && (
                  <>
                    <div
                      style={{ position: 'absolute', inset: 0, zIndex: 46 }}
                      onClick={() => setEmptyLongPressMenu(null)}
                    />
                    <div
                      style={{
                        position: 'absolute',
                        left: Math.max(12, Math.min(window.innerWidth - 260, emptyLongPressMenu.viewX - 115)),
                        top: Math.max(12, emptyLongPressMenu.viewY - 52),
                        zIndex: 48,
                        display: 'flex',
                        alignItems: 'center',
                        gap: 6,
                        padding: '5px 10px',
                        borderRadius: 22,
                        background: 'var(--panel-bg, #ffffff)',
                        border: '1px solid var(--border, #e2e8f0)',
                        boxShadow: '0 8px 24px rgba(15,23,42,0.18)',
                      }}
                    >
                      <button
                        className="chip-btn"
                        style={{ fontSize: 12, padding: '4px 10px' }}
                        onClick={() => {
                          setEmptyLongPressMenu(null);
                          handleSmartPaste();
                        }}
                      >
                        ペースト
                      </button>
                      <button
                        className="chip-btn"
                        style={{ fontSize: 12, padding: '4px 10px' }}
                        onClick={() => {
                          const m = emptyLongPressMenu;
                          setEmptyLongPressMenu(null);
                          setActiveTool('TEXT');
                          setTextSelection({ start: 0, end: 0 });
                          setEditingText({
                            x: m.pageX,
                            y: m.pageY,
                            viewX: m.viewX,
                            viewY: m.viewY,
                            text: '',
                            fontSizePt: textStyle.fontSizePt,
                            colorArgb: textStyle.colorArgb,
                            fontFamily: textStyle.fontFamily,
                            isBold: textStyle.isBold,
                            isItalic: textStyle.isItalic,
                            isUnderline: textStyle.isUnderline,
                            isVertical: textStyle.isVertical,
                            listStyle: textStyle.listStyle,
                            spans: [],
                            linkUrl: '',
                          });
                        }}
                      >
                        テキスト入力
                      </button>
                      <button
                        className="icon-btn"
                        title="画像貼付"
                        onClick={() => {
                          setEmptyLongPressMenu(null);
                          imgInputRef.current?.click();
                        }}
                      >
                        <ImageIcon size={16} />
                      </button>
                    </div>
                  </>
                )}

                {/* Lasso Selection Action Bar (positioned right near selection bounds!) */}
                {lassoSelection && (
                  <div
                    className="lasso-bar"
                    style={
                      lassoViewRect
                        ? {
                            bottom: 'auto',
                            top:
                              lassoViewRect.top > 68
                                ? Math.max(12, lassoViewRect.top - 52)
                                : Math.min(window.innerHeight - 130, lassoViewRect.bottom + 12),
                            left: Math.max(
                              140,
                              Math.min(window.innerWidth - 140, (lassoViewRect.left + lassoViewRect.right) * 0.5)
                            ),
                            transform: 'translateX(-50%)',
                          }
                        : undefined
                    }
                  >
                    {lassoSelection.textBoxIds.length === 1 &&
                      lassoSelection.strokeIds.length === 0 &&
                      lassoSelection.imageIds.length === 0 && (() => {
                        const selTb = currentPage.textBoxes.find((tb) => tb.id === lassoSelection.textBoxIds[0]);
                        if (!selTb) return null;
                        return (
                          <>
                            <button
                              className="icon-btn"
                              title="編集"
                              onClick={() => {
                                setTextSelection({ start: 0, end: 0 });
                                setEditingText({
                                  existing: selTb,
                                  x: selTb.x,
                                  y: selTb.y,
                                  viewX: lassoViewRect?.left,
                                  viewY: lassoViewRect?.top,
                                  text: selTb.text,
                                  fontSizePt: selTb.fontSizePt,
                                  colorArgb: selTb.colorArgb,
                                  fontFamily: selTb.fontFamily ?? textStyle.fontFamily,
                                  isBold: selTb.isBold ?? false,
                                  isItalic: selTb.isItalic ?? false,
                                  isUnderline: selTb.isUnderline ?? false,
                                  isVertical: selTb.isVertical ?? false,
                                  listStyle: selTb.listStyle ?? 'NONE',
                                  spans: selTb.spans ? [...selTb.spans] : [],
                                  linkUrl: selTb.linkUrl ?? '',
                                });
                              }}
                            >
                              <Edit3 size={15} />
                            </button>
                            {selTb.linkUrl && (
                              <button
                                className="icon-btn"
                                title="リンクを開く"
                                onClick={() =>
                                  window.open(
                                    selTb.linkUrl!.startsWith('http') ? selTb.linkUrl! : `https://${selTb.linkUrl!}`,
                                    '_blank',
                                    'noopener'
                                  )
                                }
                              >
                                <Link2 size={15} />
                              </button>
                            )}
                          </>
                        );
                      })()}
                    <button className="icon-btn" onClick={handleLassoScreenshot} title={t('screenshot')}>
                      <Camera size={15} />
                    </button>
                    <button className="icon-btn" onClick={handleOcrLassoSelection} title={t('ocr_to_text')}>
                      <ScanText size={15} />
                    </button>
                    <button className="icon-btn" onClick={handleDuplicateSelection} title={t('duplicate')}>
                      <Copy size={15} />
                    </button>
                    <button className="icon-btn" onClick={() => handleRestyleSelectionWidth(-0.6)} title={t('thinner')}>
                      <span style={{ fontWeight: 700, fontSize: 15 }}>−</span>
                    </button>
                    <button className="icon-btn" onClick={() => handleRestyleSelectionWidth(0.6)} title={t('thicker')}>
                      <span style={{ fontWeight: 700, fontSize: 15 }}>＋</span>
                    </button>
                    <input
                      type="color"
                      title={t('color')}
                      onChange={(e) => handleRecolorSelection(hexToArgb(e.target.value))}
                      style={{ width: 24, height: 24, border: 'none', cursor: 'pointer', background: 'transparent' }}
                    />
                    <button className="icon-btn" onClick={() => handleGroupSelection(false)} title="グループ化">
                      <Group size={15} />
                    </button>
                    <button className="icon-btn" onClick={() => handleGroupSelection(true)} title="グループ解除">
                      <Ungroup size={15} />
                    </button>
                    {(lassoSelection.imageIds.length > 0 || lassoSelection.textBoxIds.length > 0) && (
                      <>
                        <button className="icon-btn" onClick={() => handleReorderLayer(true)} title={t('front')}>
                          <Layers size={15} />
                        </button>
                        <button className="icon-btn" onClick={() => handleReorderLayer(false)} title={t('back_layer')}>
                          <Layers size={13} style={{ opacity: 0.55 }} />
                        </button>
                      </>
                    )}
                    {lassoSelection.imageIds.length === 1 && (
                      <button
                        className="icon-btn"
                        title={t('crop')}
                        onClick={async () => {
                          const imgId = lassoSelection.imageIds[0];
                          const imgObj = currentPage.images.find((i) => i.id === imgId);
                          if (!imgObj) return;
                          const data = await NoteStorage.getBlob(imgObj.fileName);
                          if (typeof data === 'string') setCropTarget({ imageId: imgId, src: data });
                        }}
                      >
                        <Crop size={15} />
                      </button>
                    )}
                    <button className="icon-btn" onClick={handleSaveSelectionAsSticker} title={t('sticker')}>
                      <Sticker size={15} />
                    </button>
                    <button className="icon-btn" style={{ color: '#ef4444' }} onClick={handleDeleteSelection} title={t('delete')}>
                      <Trash2 size={15} />
                    </button>
                    <button className="icon-btn" onClick={() => setLassoSelection(null)} title="選択解除">
                      <X size={15} />
                    </button>
                  </div>
                )}
              </div>
            )}

            {/* Secondary Dual-View Pane (Same-PDF / Same-Notebook split screen!) */}
            {isDualView && secondaryPage && (
              <>
                <div className="dual-divider" />
                <div className="canvas-pane">
                  <div className="dual-badge">
                    <button
                      className="icon-btn"
                      style={{ width: 22, height: 22 }}
                      disabled={secondaryPageIdx <= 0}
                      onClick={() => setSecondaryPageIdx((i) => Math.max(0, i - 1))}
                    >
                      <ChevronLeft size={14} />
                    </button>
                    <span>
                      {t('right_pane')} P.{secondaryPageIdx + 1}/{currentNotebook.pages.length}
                    </span>
                    <button
                      className="icon-btn"
                      style={{ width: 22, height: 22 }}
                      disabled={secondaryPageIdx >= currentNotebook.pages.length - 1}
                      onClick={() => setSecondaryPageIdx((i) => Math.min(currentNotebook.pages.length - 1, i + 1))}
                    >
                      <ChevronRight size={14} />
                    </button>
                  </div>
                  <NoteCanvas
                    page={secondaryPage}
                    imageMap={imageMap}
                    activeTool={isPresentation ? 'LASER' : activeTool}
                    lassoMode={lassoMode}
                    penSettings={penSettings}
                    highlighterSettings={highlighterSettings}
                    eraserMode={eraserMode}
                    eraserRadiusPt={eraserRadiusPt}
                    inputMode={preferences.inputMode}
                    fingerRole={preferences.fingerRole}
                    zoomLockEnabled={preferences.zoomLockEnabled}
                    stabilizationConfig={currentStabilization}
                    holdToSnapEnabled={preferences.holdToSnapEnabled}
                    holdToSnapDelayMs={preferences.holdToSnapDelayMs}
                  scratchToEraseEnabled={preferences.scratchToEraseEnabled !== false}
                  shapeToolMode={shapeToolMode}
                  shapeArrowMode={shapeArrowMode}
                  shapeCurvePreset={shapeCurvePreset}
                    autoFillClosedShapes={preferences.autoFillClosedShapes}
                    writingGuideStyle={writingGuide}
                    lassoSelection={null}
                    zoomBoxTargetRect={null}
                    rulerVisible={false}
                    isDarkTheme={preferences.darkMode}
                    isReadOnlyMode={isReadOnly}
                    isEyedropperMode={false}
                    fitTrigger={fitTrigger}
                    onStrokeCompleted={(st) => {
                      mutatePage(secondaryPageIdx, (pg) => ({ ...pg, strokes: [...pg.strokes, st] }), false);
                    }}
                    onStrokeUpdated={(updated) => {
                      mutatePage(
                        secondaryPageIdx,
                        (pg) => ({ ...pg, strokes: pg.strokes.map((s) => (s.id === updated.id ? updated : s)) }),
                        false
                      );
                    }}
                    onScratchEraseStrokes={() => {}}
                    onEraseAt={(x, y, r, mode) => {
                      mutatePage(
                        secondaryPageIdx,
                        (pg) => ({
                          ...pg,
                          strokes: SharedEngine.eraseAt(pg.strokes, x, y, r, mode),
                          maskTapes:
                            mode === 'HIGHLIGHTER_ONLY'
                              ? pg.maskTapes
                              : pg.maskTapes.filter(
                                  (mt) =>
                                    !(
                                      x >= mt.x - r * 0.5 &&
                                      x <= mt.x + mt.width + r * 0.5 &&
                                      y >= mt.y - r * 0.5 &&
                                      y <= mt.y + mt.height + r * 0.5
                                    )
                                ),
                        }),
                        false
                      );
                    }}
                    onEraseFinished={() => {}}
                    onLassoPolygonCompleted={() => {}}
                    onLassoRectCompleted={() => {}}
                    onSelectionMoved={() => {}}
                    onSelectionCleared={() => {}}
                    onTextTap={() => {}}
                    onHyperlinkTap={() => {}}
                    onMaskTapeCreated={() => {}}
                    onMaskTapeToggle={() => {}}
                    onZoomTargetMoved={() => {}}
                    onEyedropperPicked={() => {}}
                    onStatusFeedback={showBanner}
                  />
                </div>
              </>
            )}
          </div>

          {/* Zoom Writing Box */}
          {isZoomBoxOpen && currentPage && !isPresentation && !isReadOnly && (
            <ZoomWritingBox
              page={currentPage}
              imageMap={imageMap}
              targetRect={zoomTargetRect}
              onTargetRectChange={setZoomTargetRect}
              activeTool={activeTool}
              penSettings={penSettings}
              highlighterSettings={highlighterSettings}
              eraserMode={eraserMode}
              eraserRadiusPt={eraserRadiusPt}
              inputMode={preferences.inputMode}
              stabilizationConfig={currentStabilization}
              canUndo={undoCount > 0}
              canRedo={redoCount > 0}
              onUndo={handleUndo}
              onRedo={handleRedo}
              onStepLeft={() =>
                setZoomTargetRect((r) => {
                  const w = r.right - r.left;
                  const nl = Math.max(0, r.left - w * 0.65);
                  return { ...r, left: nl, right: nl + w };
                })
              }
              onStepRight={() =>
                setZoomTargetRect((r) => {
                  const w = r.right - r.left;
                  const nl = Math.min(currentPage.widthPt - w, r.left + w * 0.65);
                  return { ...r, left: nl, right: nl + w };
                })
              }
              onNewLine={() =>
                setZoomTargetRect((r) => {
                  const w = r.right - r.left;
                  const h = r.bottom - r.top;
                  const nt = Math.min(currentPage.heightPt - h, r.top + h * 0.85);
                  return { left: 24, top: nt, right: 24 + w, bottom: nt + h };
                })
              }
              onClose={() => setIsZoomBoxOpen(false)}
              onStrokeCompleted={(st) => {
                mutatePage(currentPageIdx, (pg) => ({ ...pg, strokes: [...pg.strokes, st] }));
              }}
              onEraseAt={(x, y, r, mode) => {
                mutatePage(
                  currentPageIdx,
                  (pg) => ({ ...pg, strokes: SharedEngine.eraseAt(pg.strokes, x, y, r, mode) }),
                  false
                );
              }}
              onEraseFinished={() => {}}
            />
          )}

          {isPresentation && (
            <div className="presentation-exit">
              <button
                className="icon-btn"
                style={{ color: '#fff' }}
                title="プレゼンテーション設定"
                onClick={() => setShowPresentationModal(true)}
              >
                <Monitor size={17} />
              </button>
              <button
                className="icon-btn"
                style={{ color: '#fff' }}
                disabled={currentPageIdx <= 0}
                onClick={() => setCurrentPageIdx((i) => Math.max(0, i - 1))}
              >
                <ChevronLeft size={18} />
              </button>
              <span style={{ fontSize: 13 }}>
                P.{currentPageIdx + 1}/{currentNotebook.pages.length}
              </span>
              <button
                className="icon-btn"
                style={{ color: '#fff' }}
                disabled={currentPageIdx >= currentNotebook.pages.length - 1}
                onClick={() => setCurrentPageIdx((i) => Math.min(currentNotebook.pages.length - 1, i + 1))}
              >
                <ChevronRight size={18} />
              </button>
              <button className="btn-danger" onClick={() => setIsPresentation(false)}>
                {t('exit_presentation')}
              </button>
            </div>
          )}
        </>
      )}

      {/* ==================== MODALS ==================== */}

      {/* Change Existing Notebook Cover Modal */}
      {coverEditTarget && (
        <div className="modal-backdrop" onClick={() => setCoverEditTarget(null)}>
          <div className="modal" style={{ maxWidth: 460 }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0, marginBottom: 12 }}>表紙を変更：{coverEditTarget.title}</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10, marginBottom: 14 }}>
              <label
                className="btn-primary"
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 8,
                  padding: '10px 14px',
                  borderRadius: 10,
                  cursor: 'pointer',
                }}
              >
                <ImageIcon size={16} />
                <span>自分の画像を表紙にする</span>
                <input
                  type="file"
                  accept="image/*"
                  style={{ display: 'none' }}
                  onChange={(e) => {
                    const f = e.target.files?.[0];
                    e.target.value = '';
                    if (!f) return;
                    const reader = new FileReader();
                    reader.onload = () => {
                      if (typeof reader.result === 'string') {
                        handleSetNotebookCover(coverEditTarget, null, reader.result);
                      }
                    };
                    reader.readAsDataURL(f);
                  }}
                />
              </label>
              <button
                className="btn-ghost"
                style={{ width: '100%', padding: '9px 12px', borderRadius: 10, border: '1px solid var(--border)' }}
                onClick={() => handleSetNotebookCover(coverEditTarget, null, null)}
              >
                表紙なし（1ページ目を表示）
              </button>
            </div>
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--muted)', marginBottom: 8 }}>
              テンプレート表紙
            </div>
            <div className="gn-gallery-grid" style={{ maxHeight: 260, overflowY: 'auto' }}>
              {(Object.keys(COVER_TEMPLATES) as CoverTemplate[]).map((cid) => {
                const c = COVER_TEMPLATES[cid];
                const isSel = !coverEditTarget.coverImageFileName && coverEditTarget.coverTemplate === cid;
                return (
                  <div
                    key={cid}
                    className={`gn-gallery-card ${isSel ? 'active' : ''}`}
                    onClick={() => handleSetNotebookCover(coverEditTarget, cid, null)}
                  >
                    <div className="gn-gallery-thumb" style={{ display: 'flex', background: c.baseHex }}>
                      <div style={{ width: '16%', height: '100%', background: c.spineHex }} />
                      <div style={{ flex: 1 }} />
                      {isSel && (
                        <div className="gn-check-badge">
                          <Check size={14} strokeWidth={3} />
                        </div>
                      )}
                    </div>
                    <span style={{ fontSize: 11.5 }}>{c.labelJa}</span>
                  </div>
                );
              })}
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 14 }}>
              <button className="btn-ghost" onClick={() => setCoverEditTarget(null)}>
                閉じる
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Documents-grid New Notebook Modal */}
      {showNewNoteModal && (() => {
        const curCover = COVER_TEMPLATES[newCover];
        const curPaperBg = PAPER_BG_COLORS[newBg] || PAPER_BG_COLORS.WHITE;
        const paperPatternStyle = (tp: PaperTemplate, bg: PaperBackgroundColor): React.CSSProperties => {
          const b = PAPER_BG_COLORS[bg] || PAPER_BG_COLORS.WHITE;
          if (tp === 'GRID_5MM') {
            return {
              backgroundColor: b.hex,
              backgroundImage: `linear-gradient(${b.lineHex} 1px, transparent 1px), linear-gradient(90deg, ${b.lineHex} 1px, transparent 1px)`,
              backgroundSize: '12px 12px',
            };
          }
          if (tp === 'DOT_5MM') {
            return {
              backgroundColor: b.hex,
              backgroundImage: `radial-gradient(${b.lineHex} 1.2px, transparent 1.2px)`,
              backgroundSize: '12px 12px',
            };
          }
          if (tp === 'RULED_7MM' || tp === 'CORNELL') {
            return {
              backgroundColor: b.hex,
              backgroundImage: `linear-gradient(${b.lineHex} 1px, transparent 1px)`,
              backgroundSize: '100% 14px',
            };
          }
          return { backgroundColor: b.hex };
        };

        return (
          <div className="modal-backdrop" onClick={() => setShowNewNoteModal(false)}>
            <div className="gn-create-modal" onClick={(e) => e.stopPropagation()}>
              {/* Top Bar: Cancel | New Note | Create */}
              <div className="gn-create-topbar">
                <button className="gn-create-cancel" onClick={() => setShowNewNoteModal(false)}>
                  {t('cancel')}
                </button>
                <div className="gn-create-title">{t('new_note')}</div>
                <button className="gn-create-submit" onClick={handleCreateNotebook}>
                  {t('create')}
                </button>
              </div>

              {/* Upper Section: Left (Cover & Paper Preview Tabs) + Right (iOS Grouped Settings) */}
              <div className="gn-create-upper">
                <div className="gn-preview-tabs">
                  {/* Cover Preview Tab */}
                  <div
                    className={`gn-preview-tab ${newNoteActiveTab === 'COVER' ? 'active' : ''}`}
                    style={{ opacity: newHasCover ? 1 : 0.45 }}
                    onClick={() => {
                      if (!newHasCover) setNewHasCover(true);
                      setNewNoteActiveTab('COVER');
                    }}
                  >
                    <span className="gn-preview-tab-top">{t('cover')}</span>
                    <div className="gn-preview-tab-box">
                      {newHasCover ? (
                        newCustomCoverDataUrl ? (
                          <img
                            src={newCustomCoverDataUrl}
                            alt="cover"
                            style={{ width: '100%', height: '100%', objectFit: 'cover', borderRadius: 8, display: 'block' }}
                          />
                        ) : (
                          <div
                            className="gn-book"
                            style={{ width: '100%', height: '100%', background: curCover.baseHex }}
                          >
                            <div className="gn-book-spine" style={{ background: curCover.spineHex }} />
                            <div className="gn-book-body" style={{ color: curCover.isDark ? '#f8fafc' : curCover.accentHex }}>
                              <div style={{ height: 1, background: 'currentColor', opacity: 0.3, marginTop: 12 }} />
                              <div className="gn-book-lines">
                                <span />
                                <span />
                                <span />
                              </div>
                            </div>
                          </div>
                        )
                      ) : (
                        <div
                          style={{
                            width: '100%',
                            height: '100%',
                            borderRadius: 8,
                            border: '2px dashed var(--border)',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontSize: 11,
                            color: 'var(--muted)',
                          }}
                        >
                          {t('no_cover')}
                        </div>
                      )}
                    </div>
                    <span className="gn-preview-tab-name">{newHasCover ? curCover.labelJa : t('no_cover')}</span>
                  </div>

                  {/* Paper Preview Tab */}
                  <div
                    className={`gn-preview-tab ${newNoteActiveTab === 'PAPER' ? 'active' : ''}`}
                    onClick={() => setNewNoteActiveTab('PAPER')}
                  >
                    <span className="gn-preview-tab-top">{t('paper')}</span>
                    <div className="gn-preview-tab-box">
                      <div
                        style={{
                          width: '100%',
                          height: '100%',
                          borderRadius: 8,
                          border: '1px solid var(--border)',
                          boxShadow: '0 4px 12px rgba(15,23,42,0.1)',
                          ...paperPatternStyle(newTemplate, newBg),
                        }}
                      />
                    </div>
                    <span className="gn-preview-tab-name">{t(`tpl_${newTemplate}`)}</span>
                  </div>
                </div>

                {/* Right Column: iOS Grouped Settings */}
                <div className="gn-ios-col">
                  <div className="gn-ios-group">
                    <div className="gn-ios-row">
                      <span className="gn-ios-row-label">{t('sort_name')}</span>
                      <input
                        className="gn-ios-input"
                        type="text"
                        placeholder={t('title_placeholder')}
                        value={newTitle}
                        onChange={(e) => setNewTitle(e.target.value)}
                      />
                    </div>
                    <div className="gn-ios-row">
                      <span className="gn-ios-row-label">{t('language')}</span>
                      <select
                        className="gn-ios-select"
                        value={preferences.appLanguage || 'SYSTEM'}
                        onChange={(e) => updatePrefs({ appLanguage: e.target.value as AppLanguage })}
                      >
                        {APP_LANGUAGE_LIST.map((l) => (
                          <option key={l.id} value={l.id}>
                            {l.label}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div className="gn-ios-row">
                      <span className="gn-ios-row-label">{t('cover')}</span>
                      <label className="gn-switch">
                        <input
                          type="checkbox"
                          checked={newHasCover}
                          onChange={(e) => {
                            const checked = e.target.checked;
                            setNewHasCover(checked);
                            if (!checked && newNoteActiveTab === 'COVER') setNewNoteActiveTab('PAPER');
                          }}
                        />
                        <span className="gn-switch-slider" />
                      </label>
                    </div>
                    {folders.length > 0 && (
                      <div className="gn-ios-row">
                        <span className="gn-ios-row-label">{t('folder')}</span>
                        <select
                          className="gn-ios-select"
                          value={newFolder}
                          onChange={(e) => setNewFolder(e.target.value)}
                        >
                          <option value="">{t('none')}</option>
                          {folders.map((f) => (
                            <option key={f} value={f}>
                              {f}
                            </option>
                          ))}
                        </select>
                      </div>
                    )}
                  </div>

                  <div className="gn-ios-section-label">{t('paper_template_section')}</div>
                  <div className="gn-ios-group">
                    <div className="gn-ios-row">
                      <span className="gn-ios-row-label">{t('size')}</span>
                      <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                        <select
                          className="gn-ios-select"
                          value={newSize}
                          onChange={(e) => setNewSize(e.target.value as PaperSize)}
                        >
                          {(Object.keys(PAPER_SIZES) as PaperSize[]).map((sz) => (
                            <option key={sz} value={sz}>
                              {PAPER_SIZES[sz].labelJa}
                            </option>
                          ))}
                        </select>
                        <select
                          className="gn-ios-select"
                          value={newOrient}
                          onChange={(e) => setNewOrient(e.target.value as PaperOrientation)}
                        >
                          <option value="PORTRAIT">{t('portrait')}</option>
                          <option value="LANDSCAPE">{t('landscape')}</option>
                        </select>
                      </div>
                    </div>
                    <div className="gn-ios-row">
                      <span className="gn-ios-row-label">{t('color')}</span>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                        <span
                          className="inline-dot"
                          style={{
                            width: 14,
                            height: 14,
                            background: curPaperBg.hex,
                            border: '1px solid #94a3b8',
                          }}
                        />
                        <select
                          className="gn-ios-select"
                          value={newBg}
                          onChange={(e) => setNewBg(e.target.value as PaperBackgroundColor)}
                        >
                          {(Object.keys(PAPER_BG_COLORS) as PaperBackgroundColor[]).map((bg) => (
                            <option key={bg} value={bg}>
                              {t(`bg_${bg}`)}
                            </option>
                          ))}
                        </select>
                      </div>
                    </div>
                  </div>
                </div>
              </div>

              {/* Lower Visual Gallery: Cover Templates OR Paper Templates */}
              <div className="gn-create-gallery">
                {newNoteActiveTab === 'COVER' && newHasCover ? (
                  <>
                    <div className="gn-gallery-heading" style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                      <span>{t('cover')}</span>
                      <label
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 6,
                          padding: '6px 12px',
                          borderRadius: 10,
                          background: 'rgba(37,99,235,0.12)',
                          color: 'var(--accent)',
                          fontSize: 12.5,
                          fontWeight: 700,
                          cursor: 'pointer',
                        }}
                      >
                        <ImageIcon size={14} />
                        <span>{newCustomCoverDataUrl ? '表紙画像を変更' : '自分の画像を表紙に選ぶ'}</span>
                        <input
                          type="file"
                          accept="image/*"
                          style={{ display: 'none' }}
                          onChange={(e) => {
                            const f = e.target.files?.[0];
                            e.target.value = '';
                            if (!f) return;
                            const reader = new FileReader();
                            reader.onload = () => {
                              if (typeof reader.result === 'string') {
                                setNewCustomCoverDataUrl(reader.result);
                                setNewHasCover(true);
                              }
                            };
                            reader.readAsDataURL(f);
                          }}
                        />
                      </label>
                    </div>
                    <div className="gn-gallery-grid">
                      {(Object.keys(COVER_TEMPLATES) as CoverTemplate[]).map((cid) => {
                        const c = COVER_TEMPLATES[cid];
                        const isSel = !newCustomCoverDataUrl && newCover === cid;
                        return (
                          <div
                            key={cid}
                            className={`gn-gallery-card ${isSel ? 'active' : ''}`}
                            onClick={() => {
                              setNewCustomCoverDataUrl(null);
                              setNewCover(cid);
                            }}
                          >
                            <div className="gn-gallery-thumb" style={{ display: 'flex', background: c.baseHex }}>
                              <div style={{ width: '16%', height: '100%', background: c.spineHex }} />
                              <div
                                style={{
                                  flex: 1,
                                  display: 'flex',
                                  flexDirection: 'column',
                                  justifyContent: 'space-between',
                                  padding: 10,
                                  color: c.isDark ? '#f8fafc' : c.accentHex,
                                }}
                              >
                                <div style={{ height: 1, background: 'currentColor', opacity: 0.3, marginTop: 10 }} />
                                <div className="gn-book-lines">
                                  <span />
                                  <span />
                                  <span />
                                </div>
                              </div>
                              {isSel && (
                                <div className="gn-check-badge">
                                  <Check size={15} strokeWidth={3} />
                                </div>
                              )}
                            </div>
                            <span style={{ fontSize: 12.5, fontWeight: isSel ? 700 : 500 }}>{c.labelJa}</span>
                          </div>
                        );
                      })}
                    </div>
                  </>
                ) : (
                  <>
                    <div className="gn-gallery-heading">{t('paper_template_section')}</div>
                    <div className="gn-gallery-grid">
                      {(Object.keys(PAPER_TEMPLATES) as PaperTemplate[]).map((tp) => {
                        const isSel = newTemplate === tp;
                        return (
                          <div
                            key={tp}
                            className={`gn-gallery-card ${isSel ? 'active' : ''}`}
                            onClick={() => setNewTemplate(tp)}
                          >
                            <div className="gn-gallery-thumb" style={paperPatternStyle(tp, newBg)}>
                              {isSel && (
                                <div className="gn-check-badge">
                                  <Check size={15} strokeWidth={3} />
                                </div>
                              )}
                            </div>
                            <span style={{ fontSize: 12.5, fontWeight: isSel ? 700 : 500 }}>{t(`tpl_${tp}`)}</span>
                            <div className="gn-paper-dots" onClick={(e) => e.stopPropagation()}>
                              {(['CREAM', 'WHITE', 'DARK'] as PaperBackgroundColor[]).map((bgOpt) => (
                                <span
                                  key={bgOpt}
                                  className={`gn-paper-dot ${newBg === bgOpt ? 'active' : ''}`}
                                  style={{ background: PAPER_BG_COLORS[bgOpt].hex }}
                                  onClick={() => {
                                    setNewTemplate(tp);
                                    setNewBg(bgOpt);
                                  }}
                                />
                              ))}
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  </>
                )}
              </div>
            </div>
          </div>
        );
      })()}

      {/* Pen & Stabilization Settings Modal */}
      {settingsTab && (
        <SettingsModal
          initialTab={settingsTab}
          activeTool={activeTool}
          penSettings={penSettings}
          highlighterSettings={highlighterSettings}
          eraserMode={eraserMode}
          eraserRadiusPt={eraserRadiusPt}
          preferences={preferences}
          onClose={() => setSettingsTab(null)}
          onSelectPenType={handleSelectPenType}
          onChangePenSettings={(patch) => setPenSettings((p) => ({ ...p, ...patch }))}
          onChangeHighlighterSettings={(patch) => setHighlighterSettings((h) => ({ ...h, ...patch }))}
          onChangeEraserMode={setEraserMode}
          onChangeEraserRadius={setEraserRadiusPt}
          onUpdatePreferences={updatePrefs}
          onSetStabilizationForPen={(pt, lvl: Exclude<StabilizationLevel, 'CUSTOM'>) => {
            updatePrefs({
              penStabilizations: {
                ...preferences.penStabilizations,
                [pt]: STAB_PRESETS[lvl].cfg,
              },
            });
          }}
          onToggleTailFlickForPen={(pt, enabled) => {
            const cur = preferences.penStabilizations?.[pt] ?? preferences.stabilization;
            updatePrefs({
              penStabilizations: {
                ...preferences.penStabilizations,
                [pt]: { ...cur, tailFlickCorrection: enabled, level: 'CUSTOM' },
              },
            });
          }}
          onSaveCurrentToSlot={handleSaveCurrentToSlot}
          onSelectQuickSlot={handleSelectQuickSlot}
        />
      )}

      {/* Export / Print 2-Step Modal */}
      {showExportModal && currentNotebook && (
        <div className="modal-backdrop" onClick={() => setShowExportModal(false)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 420 }}>
            {exportStep === 'menu' ? (
              <>
                <h3 style={{ marginBottom: 12 }}>書き出す</h3>
                <div
                  style={{
                    background: 'var(--bg-elevated, #f8fafc)',
                    borderRadius: 16,
                    border: '1px solid var(--border, #e2e8f0)',
                    overflow: 'hidden',
                  }}
                >
                  <button
                    type="button"
                    onClick={() => {
                      setExportScope('CURRENT');
                      setExportFileName(`${currentNotebook.title}_P${currentPageIdx + 1}`);
                      setExportStep('detail');
                    }}
                    style={{
                      width: '100%',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 12,
                      padding: '14px 16px',
                      background: 'transparent',
                      border: 'none',
                      borderBottom: '1px solid var(--border, #e2e8f0)',
                      cursor: 'pointer',
                      textAlign: 'left',
                      color: 'inherit',
                      fontSize: 15,
                    }}
                  >
                    <FileText size={19} />
                    <span style={{ flex: 1 }}>このページを書き出す</span>
                    <ChevronRight size={16} style={{ opacity: 0.45 }} />
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setExportScope('ALL');
                      setExportFileName(currentNotebook.title);
                      setExportStep('detail');
                    }}
                    style={{
                      width: '100%',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 12,
                      padding: '14px 16px',
                      background: 'transparent',
                      border: 'none',
                      borderBottom: '1px solid var(--border, #e2e8f0)',
                      cursor: 'pointer',
                      textAlign: 'left',
                      color: 'inherit',
                      fontSize: 15,
                    }}
                  >
                    <BookOpen size={19} />
                    <span style={{ flex: 1 }}>すべてを書き出す</span>
                    <ChevronRight size={16} style={{ opacity: 0.45 }} />
                  </button>
                  <button
                    type="button"
                    onClick={handlePrint}
                    style={{
                      width: '100%',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 12,
                      padding: '14px 16px',
                      background: 'transparent',
                      border: 'none',
                      cursor: 'pointer',
                      textAlign: 'left',
                      color: 'inherit',
                      fontSize: 15,
                    }}
                  >
                    <Printer size={19} />
                    <span style={{ flex: 1 }}>プリント</span>
                    <ChevronRight size={16} style={{ opacity: 0.45 }} />
                  </button>
                </div>
                <div className="modal-actions" style={{ marginTop: 14 }}>
                  <button className="btn-secondary" onClick={() => setShowExportModal(false)}>
                    {t('cancel')}
                  </button>
                </div>
              </>
            ) : (
              <>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
                  <button
                    type="button"
                    className="icon-btn"
                    onClick={() => setExportStep('menu')}
                    title="戻る"
                  >
                    <ArrowLeft size={17} />
                  </button>
                  <h3 style={{ margin: 0 }}>
                    {exportScope === 'ALL' ? 'すべてを書き出す' : 'このページを書き出す'}
                  </h3>
                </div>
                <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
                  {/* Format selector cards */}
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                    <button
                      type="button"
                      onClick={() => setExportFormat('PDF')}
                      style={{
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'flex-start',
                        justifyContent: 'space-between',
                        minHeight: 88,
                        padding: 12,
                        borderRadius: 14,
                        cursor: 'pointer',
                        border: exportFormat === 'PDF' ? '2px solid #c83e2b' : '1px solid var(--border, #cbd5e1)',
                        background: exportFormat === 'PDF' ? 'rgba(200, 62, 43, 0.1)' : 'var(--bg-elevated, #f8fafc)',
                        color: exportFormat === 'PDF' ? '#c83e2b' : 'inherit',
                      }}
                    >
                      <div style={{ textAlign: 'left' }}>
                        <div style={{ fontWeight: 700, fontSize: 15 }}>PDF</div>
                        <div style={{ fontSize: 11, opacity: 0.8 }}>
                          {exportPdfFlattened ? 'フラット化済み' : '高精細（編集可）'}
                        </div>
                      </div>
                      <div style={{ alignSelf: 'flex-end' }}>
                        <FileText size={22} />
                      </div>
                    </button>

                    <button
                      type="button"
                      onClick={() => {
                        if (exportFormat === 'PDF') setExportFormat('PNG');
                      }}
                      style={{
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'flex-start',
                        justifyContent: 'space-between',
                        minHeight: 88,
                        padding: 12,
                        borderRadius: 14,
                        cursor: 'pointer',
                        border: exportFormat !== 'PDF' ? '2px solid var(--accent, #2563eb)' : '1px solid var(--border, #cbd5e1)',
                        background: exportFormat !== 'PDF' ? 'rgba(37, 99, 235, 0.1)' : 'var(--bg-elevated, #f8fafc)',
                        color: exportFormat !== 'PDF' ? 'var(--accent, #2563eb)' : 'inherit',
                      }}
                    >
                      <div style={{ textAlign: 'left' }}>
                        <div style={{ fontWeight: 700, fontSize: 15 }}>イメージ</div>
                        <div style={{ fontSize: 11, opacity: 0.8 }}>
                          {exportFormat === 'JPEG' ? 'JPEG' : 'PNG'}
                        </div>
                      </div>
                      <div style={{ alignSelf: 'flex-end' }}>
                        <ImageIcon size={22} />
                      </div>
                    </button>
                  </div>

                  <p className="muted" style={{ fontSize: 12, textAlign: 'center', margin: 0 }}>
                    {exportFormat === 'PDF'
                      ? exportPdfFlattened
                        ? 'ページ内容を1つのレイヤーとして固定し、他のビューアでも崩れにくく保存します。'
                        : '高解像度PDFとして保存します。'
                      : '高画質な画像ファイル（PNG / JPEG）として書き出します。'}
                  </p>

                  <button
                    type="button"
                    onClick={() => setExportShowOptions((v) => !v)}
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      gap: 4,
                      background: 'transparent',
                      border: 'none',
                      color: 'var(--accent, #2563eb)',
                      cursor: 'pointer',
                      fontSize: 13,
                      fontWeight: 600,
                    }}
                  >
                    {exportShowOptions ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
                    <span>{exportShowOptions ? 'オプションを隠す' : 'オプションを表示'}</span>
                  </button>

                  {exportShowOptions && (
                    <>
                      <div className="form-row" style={{ margin: 0 }}>
                        <label>ファイル名</label>
                        <input
                          type="text"
                          value={exportFileName}
                          onChange={(e) => setExportFileName(e.target.value)}
                          placeholder="ファイル名を入力"
                        />
                      </div>

                      <div
                        style={{
                          background: 'var(--bg-elevated, #f8fafc)',
                          borderRadius: 14,
                          border: '1px solid var(--border, #e2e8f0)',
                          padding: '6px 12px',
                          display: 'flex',
                          flexDirection: 'column',
                          gap: 6,
                        }}
                      >
                        <label className="switch-row" style={{ margin: 0 }}>
                          <span><strong>ページ背景を含める</strong></span>
                          <input
                            type="checkbox"
                            checked={exportIncludeBg}
                            onChange={(e) => setExportIncludeBg(e.target.checked)}
                          />
                        </label>
                        <label className="switch-row" style={{ margin: 0 }}>
                          <span><strong>注釈を含める</strong></span>
                          <input
                            type="checkbox"
                            checked={exportIncludeAnnotations}
                            onChange={(e) => setExportIncludeAnnotations(e.target.checked)}
                          />
                        </label>
                        {exportFormat === 'PDF' ? (
                          <>
                            <div
                              onClick={() => setExportPdfFlattened((v) => !v)}
                              style={{
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'space-between',
                                padding: '6px 0',
                                cursor: 'pointer',
                                fontSize: 13,
                              }}
                            >
                              <strong>PDFデータフォーマット</strong>
                              <span style={{ color: 'var(--accent, #2563eb)', fontWeight: 600 }}>
                                {exportPdfFlattened ? 'フラット化済み' : '高精細（編集可）'}
                              </span>
                            </div>
                            <label className="switch-row" style={{ margin: 0 }}>
                              <span><strong>手書き認識をオンにする</strong></span>
                              <input
                                type="checkbox"
                                checked={exportPdfSearchableOcr}
                                onChange={(e) => setExportPdfSearchableOcr(e.target.checked)}
                              />
                            </label>
                          </>
                        ) : (
                          <>
                            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '4px 0' }}>
                              <strong style={{ fontSize: 13 }}>画像形式</strong>
                              <div className="chip-row">
                                {(['PNG', 'JPEG'] as const).map((fmt) => (
                                  <button
                                    key={fmt}
                                    className={`chip ${exportFormat === fmt ? 'active' : ''}`}
                                    onClick={() => setExportFormat(fmt)}
                                  >
                                    {fmt}
                                  </button>
                                ))}
                              </div>
                            </div>
                            {exportScope === 'ALL' && currentNotebook.pages.length > 1 && (
                              <label className="switch-row" style={{ margin: 0 }}>
                                <span><strong>まとめて ZIP で出力</strong></span>
                                <input
                                  type="checkbox"
                                  checked={exportAsZip}
                                  onChange={(e) => setExportAsZip(e.target.checked)}
                                />
                              </label>
                            )}
                          </>
                        )}
                      </div>
                    </>
                  )}
                </div>
                <div className="modal-actions" style={{ marginTop: 14 }}>
                  <button className="btn-secondary" onClick={() => setShowExportModal(false)}>
                    {t('cancel')}
                  </button>
                  {exportFormat !== 'PDF' && (
                    <button className="btn-secondary" onClick={handleCopyExportImage}>
                      コピー
                    </button>
                  )}
                  <button className="btn-primary" onClick={handleExport}>
                    {exportFormat !== 'PDF' && exportScope === 'ALL' && currentNotebook.pages.length > 1 && exportAsZip
                      ? 'ZIP 書き出し'
                      : '書き出す'}
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {/* Presentation Mode Mirroring Modal */}
      {showPresentationModal && currentNotebook && (
        <div className="modal-backdrop" onClick={() => setShowPresentationModal(false)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 420 }}>
            <h3 style={{ marginBottom: 12 }}>プレゼンテーションモード</h3>
            <div
              style={{
                background: 'var(--bg-elevated, #f8fafc)',
                borderRadius: 16,
                border: '1px solid var(--border, #e2e8f0)',
                overflow: 'hidden',
              }}
            >
              {(
                [
                  {
                    id: 'FULL_SCREEN',
                    title: '画面全体をミラーリング',
                    desc: '聴衆に講演者が見ている画面がそのまま表示されます',
                  },
                  {
                    id: 'PRESENTER_PAGE',
                    title: '講演者が見るページをミラーリング',
                    desc: '聴衆にはツールバー等の不要なUIは表示されません',
                  },
                  {
                    id: 'FULL_PAGE',
                    title: 'ページ全体をミラーリング',
                    desc: '聴衆には不要なUIや拡大/縮小は表示されません',
                  },
                ] as const
              ).map((item, idx, arr) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setPresentationMirrorMode(item.id);
                    if (item.id === 'FULL_PAGE') {
                      setFitTrigger((v) => v + 1);
                    }
                    if (!isPresentation) {
                      setIsPresentation(true);
                    }
                  }}
                  style={{
                    width: '100%',
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    padding: '13px 16px',
                    background: 'transparent',
                    border: 'none',
                    borderBottom: idx < arr.length - 1 ? '1px solid var(--border, #e2e8f0)' : 'none',
                    cursor: 'pointer',
                    textAlign: 'left',
                    color: 'inherit',
                  }}
                >
                  <Monitor size={19} style={{ flexShrink: 0 }} />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: 14 }}>{item.title}</div>
                    <div className="muted" style={{ fontSize: 11, marginTop: 2 }}>{item.desc}</div>
                  </div>
                  {presentationMirrorMode === item.id && (
                    <Check size={18} style={{ color: 'var(--accent, #2563eb)', flexShrink: 0 }} />
                  )}
                </button>
              ))}
            </div>
            <div className="modal-actions" style={{ marginTop: 14 }}>
              <button className="btn-secondary" onClick={() => setShowPresentationModal(false)}>
                閉じる
              </button>
              <button
                className={isPresentation ? 'btn-danger' : 'btn-primary'}
                onClick={() => {
                  if (isPresentation) {
                    setIsPresentation(false);
                  } else {
                    if (presentationMirrorMode === 'FULL_PAGE') {
                      setFitTrigger((v) => v + 1);
                    }
                    setIsPresentation(true);
                  }
                  setShowPresentationModal(false);
                }}
              >
                {isPresentation ? 'プレゼンを終了' : 'プレゼンを開始'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Sticker Picker Modal */}
      {showStickerModal && (
        <div className="modal-backdrop" onClick={() => setShowStickerModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h3>{t('sticker')}</h3>
            <div className="modal-body">
              <div className="chip-row">
                {stickers.map((st) => (
                  <button key={st.id} className="chip" onClick={() => handleInsertSticker(st)}>
                    ✨ {st.name}
                  </button>
                ))}
              </div>
              <small className="muted">
                {t('sticker_hint')}
              </small>
            </div>
            <div className="modal-actions">
              <button className="btn-primary" onClick={() => setShowStickerModal(false)}>
                {t('close')}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Margin Expansion Modal */}
      {showMarginModal && (
        <MarginExpandModal
          onCancel={() => setShowMarginModal(false)}
          onApply={handleExpandMargins}
        />
      )}

      {/* Image Crop Modal */}
      {cropTarget && (
        <ImageCropModal
          imageSrc={cropTarget.src}
          onCancel={() => setCropTarget(null)}
          onApplyCrop={async (croppedDataUrl, newAspect) => {
            const newFileName = `img_crop_${uid()}.png`;
            await NoteStorage.saveBlob(newFileName, croppedDataUrl);
            const img = new Image();
            img.onload = () => {
              setImageMap((prev) => new Map(prev).set(newFileName, img));
              mutatePage(currentPageIdx, (pg) => ({
                ...pg,
                images: pg.images.map((im) =>
                  im.id === cropTarget.imageId
                    ? { ...im, fileName: newFileName, height: im.width * newAspect }
                    : im
                ),
              }));
              setCropTarget(null);
              showBanner(t('crop_title'));
            };
            img.src = croppedDataUrl;
          }}
        />
      )}

      {/* OCR Handwriting-to-Text Result Modal */}
      {ocrResultModal && (
        <div className="modal-backdrop" onClick={() => setOcrResultModal(null)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>{t('ocr_title')}</h3>
            <div className="modal-body">
              <div className="form-row">
                <label>{t('text_content')}</label>
                <textarea
                  rows={4}
                  value={ocrResultModal.text}
                  onChange={(e) => setOcrResultModal({ ...ocrResultModal, text: e.target.value })}
                />
              </div>
            </div>
            <div className="modal-actions" style={{ flexWrap: 'wrap' }}>
              <button
                className="btn-secondary"
                onClick={async () => {
                  await navigator.clipboard.writeText(ocrResultModal.text);
                  showBanner(t('copy'));
                  setOcrResultModal(null);
                }}
              >
                {t('copy')}
              </button>
              <button
                className="btn-secondary"
                onClick={() => {
                  const b = ocrResultModal.bounds;
                  mutatePage(currentPageIdx, (pg) => ({
                    ...pg,
                    textBoxes: [
                      ...pg.textBoxes,
                      {
                        id: uid(),
                        text: ocrResultModal.text,
                        x: b?.left ?? pg.widthPt * 0.15,
                        y: b?.top ?? pg.heightPt * 0.2,
                        fontSizePt: 15,
                        colorArgb: penSettings.colorArgb,
                      },
                    ],
                  }));
                  setOcrResultModal(null);
                  setLassoSelection(null);
                  showBanner(t('ocr_place'));
                }}
              >
                {t('ocr_place')}
              </button>
              <button
                className="btn-primary"
                onClick={() => {
                  const b = ocrResultModal.bounds;
                  const sSet = new Set(lassoSelection?.strokeIds || []);
                  mutatePage(currentPageIdx, (pg) => ({
                    ...pg,
                    strokes: pg.strokes.filter((s) => !sSet.has(s.id)),
                    textBoxes: [
                      ...pg.textBoxes,
                      {
                        id: uid(),
                        text: ocrResultModal.text,
                        x: b?.left ?? pg.widthPt * 0.15,
                        y: b?.top ?? pg.heightPt * 0.2,
                        fontSizePt: 15,
                        colorArgb: penSettings.colorArgb,
                      },
                    ],
                  }));
                  setOcrResultModal(null);
                  setLassoSelection(null);
                  showBanner(t('ocr_replace'));
                }}
              >
                {t('ocr_replace')}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Pen-mode PDF Gesture Annotation Modal */}
      {pdfGesture && (
        <div className="modal-backdrop" onClick={() => setPdfGesture(null)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>{t('pdf_gesture_title')}</h3>
            <div className="modal-body">
              {pdfGesture.text ? (
                <div className="form-row">
                  <label>PDF</label>
                  <textarea
                    rows={3}
                    value={pdfGesture.text}
                    onChange={(e) => setPdfGesture({ ...pdfGesture, text: e.target.value })}
                  />
                </div>
              ) : (
                <p className="muted">{t('pdf_gesture_title')}</p>
              )}
              <div className="chip-row">
                <button className="btn-primary" onClick={() => applyPdfGestureStroke(true)}>
                  {t('highlight')}
                </button>
                <button className="btn-secondary" onClick={() => applyPdfGestureStroke(false)}>
                  {t('underline')}
                </button>
                {pdfGesture.text && (
                  <>
                    <button
                      className="btn-secondary"
                      onClick={async () => {
                        await navigator.clipboard.writeText(pdfGesture.text);
                        showBanner(t('copy'));
                        setPdfGesture(null);
                      }}
                    >
                      {t('copy')}
                    </button>
                    <button
                      className="btn-secondary"
                      onClick={() => {
                        window.open(
                          `https://www.google.com/search?q=${encodeURIComponent(pdfGesture.text)}`,
                          '_blank',
                          'noopener'
                        );
                        setPdfGesture(null);
                      }}
                    >
                      {t('dict_search')}
                    </button>
                  </>
                )}
              </div>
            </div>
            <div className="modal-actions">
              <button className="btn-secondary" onClick={() => setPdfGesture(null)}>
                {t('close')}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* New Folder Modal with Color Picker */}
      {showNewFolderModal && (() => {
        const selectedSwatch =
          FOLDER_COLOR_PALETTE.find((fc) => fc.argb === newFolderColorArgb) || FOLDER_COLOR_PALETTE[0];
        const handleCreateFolder = () => {
          const trimmed = newFolderNameInput.trim();
          if (!trimmed) return;
          updatePrefs({
            customFolders: Array.from(new Set([...(preferences.customFolders || []), trimmed])),
            folderColors: { ...(preferences.folderColors || {}), [trimmed]: selectedSwatch.argb },
          });
          setShowNewFolderModal(false);
        };
        return (
          <div className="modal-backdrop" onClick={() => setShowNewFolderModal(false)}>
            <div className="modal-card" style={{ maxWidth: 380 }} onClick={(e) => e.stopPropagation()}>
              <h3>{t('add_folder')}</h3>
              <div style={{ display: 'flex', justifyContent: 'center', margin: '12px 0 16px' }}>
                <div style={{ width: 88, height: 72, position: 'relative' }}>
                  <div
                    style={{
                      position: 'absolute',
                      top: 0,
                      left: 0,
                      width: '44%',
                      height: '26%',
                      borderRadius: '8px 8px 0 0',
                      background: selectedSwatch.bottomHex,
                    }}
                  />
                  <div
                    style={{
                      position: 'absolute',
                      bottom: 0,
                      left: 0,
                      right: 0,
                      height: '82%',
                      borderRadius: 12,
                      background: `linear-gradient(180deg, ${selectedSwatch.topHex} 0%, ${selectedSwatch.bottomHex} 100%)`,
                      boxShadow: '0 6px 14px rgba(15, 23, 42, 0.14)',
                    }}
                  />
                </div>
              </div>
              <div className="form-group">
                <label>{t('folder')}</label>
                <input
                  type="text"
                  autoFocus
                  value={newFolderNameInput}
                  onChange={(e) => setNewFolderNameInput(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && newFolderNameInput.trim()) handleCreateFolder();
                  }}
                  placeholder={t('new_folder_prompt')}
                />
              </div>
              <div className="form-group">
                <label>{t('change_folder_color')}</label>
                <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', paddingTop: 4 }}>
                  {FOLDER_COLOR_PALETTE.map((fc) => {
                    const isSel = fc.argb === selectedSwatch.argb;
                    return (
                      <button
                        key={fc.argb}
                        type="button"
                        onClick={() => setNewFolderColorArgb(fc.argb)}
                        style={{
                          width: 28,
                          height: 28,
                          borderRadius: '50%',
                          background: fc.bottomHex,
                          border: isSel ? '3px solid var(--text)' : '2px solid transparent',
                          boxShadow: isSel ? '0 0 0 2px var(--surface) inset' : 'none',
                          cursor: 'pointer',
                          padding: 0,
                        }}
                        title={fc.labelJa}
                      />
                    );
                  })}
                </div>
              </div>
              <div className="modal-actions">
                <button className="btn-secondary" onClick={() => setShowNewFolderModal(false)}>
                  {t('cancel')}
                </button>
                <button
                  className="btn-primary"
                  disabled={!newFolderNameInput.trim()}
                  onClick={handleCreateFolder}
                >
                  {t('create')}
                </button>
              </div>
            </div>
          </div>
        );
      })()}

      {/* Privacy Policy, OSS Licenses & Trademark Notices Modal */}
      {showLegalModal && (
        <div className="modal-backdrop" onClick={() => setShowLegalModal(false)}>
          <div className="modal-card" style={{ maxWidth: 480, maxHeight: '84vh', overflowY: 'auto' }} onClick={(e) => e.stopPropagation()}>
            <h3>プライバシー・OSSライセンス・権利表記</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 12, fontSize: 13, lineHeight: 1.6 }}>
              <div>
                <strong>プライバシーポリシー</strong>
                <p className="muted" style={{ margin: '4px 0 0' }}>
                  本アプリはブラウザ内ストレージ（IndexedDB）およびユーザー自身が選択したクラウドフォルダのみを使用し、ノート・PDF・手書きデータを開発者サーバーへ一切収集・送信しません。文字認識（OCR）もすべて端末上で完結します。
                </p>
              </div>
              <div>
                <strong>オープンソースライセンス</strong>
                <ul className="muted" style={{ margin: '4px 0 0', paddingLeft: 18 }}>
                  <li>Kotlin / Kotlin Multiplatform (Apache 2.0)</li>
                  <li>React &amp; React DOM (MIT) / Vite (MIT)</li>
                  <li>Lucide React (ISC)</li>
                  <li>PDF.js (Apache 2.0) + Adobe CMap Resources (BSD 3-Clause)</li>
                  <li>pdf-lib (MIT) / JSZip (MIT)</li>
                  <li>Tesseract.js (Apache 2.0)</li>
                  <li>Noto Sans JP Font (SIL OFL 1.1)</li>
                </ul>
              </div>
              <div>
                <strong>商標について</strong>
                <p className="muted" style={{ margin: '4px 0 0' }}>
                  Google Drive、OneDrive、iCloud、Dropbox、Android、Safari 等の製品・サービス名は各社の商標または登録商標です。
                </p>
              </div>
            </div>
            <div className="modal-actions">
              <button className="btn-primary" onClick={() => setShowLegalModal(false)}>
                {t('close')}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Bottom Toolbar when Thumb Mode is ON */}
      {currentNotebook && !hideEditorChrome && preferences.bottomToolbarMode && (
        <div className="editor-toolbar" style={{ borderTop: '1px solid var(--border)', borderBottom: 'none' }}>
          {(preferences.toolOrder?.length
            ? preferences.toolOrder
            : (['PEN', 'HIGHLIGHTER', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'] as ActiveTool[])
          )
            .filter((tool) => tool === 'PEN' || !(preferences.hiddenTools || []).includes(tool))
            .map((tool) => {
            const label =
              tool === 'PEN'
                ? t(`pen_${penSettings.penType}`)
                : tool === 'LASSO' && lassoMode === 'RECTANGLE'
                ? t('tool_LASSO_RECT')
                : t(`tool_${tool}`);
            return (
              <button
                key={tool}
                className={`tool-btn ${activeTool === tool ? 'active' : ''}`}
                onClick={() => {
                  if (tool === 'PEN' || tool === 'HIGHLIGHTER' || tool === 'ERASER') {
                    if (activeTool === tool) setSettingsTab('pen');
                    else {
                      if (tool === 'ERASER') setPrevToolBeforeEraser(activeTool);
                      setActiveTool(tool);
                    }
                  } else if (tool === 'LASSO' && activeTool === 'LASSO') {
                    setLassoMode((m) => (m === 'FREEHAND' ? 'RECTANGLE' : 'FREEHAND'));
                  } else {
                    setActiveTool(tool);
                  }
                }}
              >
                {label}
              </button>
            );
          })}
          <button className="tool-btn" onClick={() => setSettingsTab('input')}>
            <Settings size={14} /> {t('stabilizer_badge')}:{t(`stab_${currentStabilization.level}`)}
          </button>
          <button className={`tool-btn ${isZoomBoxOpen ? 'active' : ''}`} onClick={() => setIsZoomBoxOpen((z) => !z)}>
            <ZoomIn size={14} /> {t('zoom_box')}
          </button>
        </div>
      )}
    </div>
  );
}
