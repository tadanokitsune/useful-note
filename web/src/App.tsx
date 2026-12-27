import React, { useEffect, useState, useRef, useCallback, useMemo } from 'react';
import {
  ArrowLeft,
  Columns2,
  Copy,
  Download,
  Eraser,
  Eye,
  FilePlus2,
  FileUp,
  FolderSync,
  Grid,
  Hand,
  Highlighter,
  Image as ImageIcon,
  Lasso,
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
  ChevronLeft,
  ChevronRight,
  Moon,
  Sun,
  X,
} from 'lucide-react';
import type {
  ActiveTool,
  AppPreferences,
  EraserMode,
  HighlighterSettings,
  LassoMode,
  LassoSelectionDto,
  Notebook,
  PageData,
  PaperBackgroundColor,
  PaperOrientation,
  PaperSize,
  PaperTemplate,
  PenSettings,
  PenType,
  RectBounds,
  StabilizationLevel,
  StickerItem,
  Stroke,
  StrokeLineStyle,
  TextBoxItem,
  WritingGuideStyle,
} from './types/models';
import {
  argbToHex,
  hexToArgb,
  PAPER_BG_COLORS,
  PAPER_SIZES,
  PAPER_TEMPLATES,
  PEN_META,
  STAB_PRESETS,
  uid,
} from './types/models';
import { SharedEngine } from './engine/SharedBridge';
import { NoteStorage } from './storage/db';
import { importPdfFile } from './engine/PdfEngine';
import {
  captureLassoRegionHiRes,
  exportPagesAsPdf,
  renderPageToHiResCanvas,
  triggerDownload,
} from './engine/ExportEngine';
import { NoteCanvas } from './components/NoteCanvas';
import { FloatingPenBar } from './components/FloatingPenBar';
import { SettingsModal } from './components/SettingsModal';
import { ZoomWritingBox } from './components/ZoomWritingBox';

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

  // Home state
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedFolder, setSelectedFolder] = useState<string>('ALL');
  const [showNewNoteModal, setShowNewNoteModal] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [newSize, setNewSize] = useState<PaperSize>('A4');
  const [newOrient, setNewOrient] = useState<PaperOrientation>('PORTRAIT');
  const [newTemplate, setNewTemplate] = useState<PaperTemplate>('GRID_5MM');
  const [newBg, setNewBg] = useState<PaperBackgroundColor>('WHITE');
  const [newFolder, setNewFolder] = useState('');

  // Editor Tool State
  const [activeTool, setActiveTool] = useState<ActiveTool>('PEN');
  const [prevToolBeforeEraser, setPrevToolBeforeEraser] = useState<ActiveTool>('PEN');
  const [lassoMode, setLassoMode] = useState<LassoMode>('FREEHAND');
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
  const [isReadOnly, setIsReadOnly] = useState(false);
  const [isEyedropper, setIsEyedropper] = useState(false);
  const [fitTrigger, setFitTrigger] = useState(0);
  const [zoomPercent, setZoomPercent] = useState(100);

  // Overlays & Modals
  const [settingsTab, setSettingsTab] = useState<'pen' | 'input' | null>(null);
  const [showSidebar, setShowSidebar] = useState(false);
  const [showTabDropdown, setShowTabDropdown] = useState(false);
  const [showExportModal, setShowExportModal] = useState(false);
  const [exportFormat, setExportFormat] = useState<'PDF' | 'PNG' | 'JPEG'>('PDF');
  const [exportIncludeBg, setExportIncludeBg] = useState(true);
  const [showStickerModal, setShowStickerModal] = useState(false);
  const [editingText, setEditingText] = useState<{
    existing?: TextBoxItem;
    x: number;
    y: number;
    text: string;
    fontSizePt: number;
    isVertical: boolean;
    linkUrl: string;
  } | null>(null);
  const [lassoSelection, setLassoSelection] = useState<LassoSelectionDto | null>(null);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);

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
    return notebooks.filter((nb) => {
      if (selectedFolder !== 'ALL' && nb.folderName !== selectedFolder) return false;
      if (!q) return true;
      if (nb.title.toLowerCase().includes(q)) return true;
      return nb.pages.some(
        (pg) =>
          (pg.recognizedText || '').toLowerCase().includes(q) ||
          pg.textBoxes.some((t) => t.text.toLowerCase().includes(q))
      );
    });
  }, [notebooks, searchQuery, selectedFolder]);

  // Create new notebook
  const handleCreateNotebook = async () => {
    const nb = SharedEngine.createNewNotebook(
      newTitle.trim() || '無題のノート',
      newSize,
      newOrient,
      newTemplate,
      newBg,
      newFolder
    );
    await NoteStorage.saveNotebook(nb);
    const list = await NoteStorage.listNotebooks();
    setNotebooks(list);
    setShowNewNoteModal(false);
    setNewTitle('');
    openNotebook(nb, 0);
  };

  // Import PDF
  const handleImportPdf = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    showBanner('PDFを読み込んでいます...');
    try {
      const nb = await importPdfFile(file, selectedFolder === 'ALL' ? '' : selectedFolder);
      setNotebooks(await NoteStorage.listNotebooks());
      openNotebook(nb, 0);
      showBanner(`PDF (${nb.pages.length}ページ) を読み込みました`);
    } catch (err) {
      showBanner(`PDF読み込み失敗: ${(err as Error).message}`);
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

  // Export handler
  const handleExport = async () => {
    if (!currentNotebook || !currentPage) return;
    showBanner('高画質で書き出しています...');
    try {
      if (exportFormat === 'PDF') {
        const bytes = await exportPagesAsPdf(
          currentNotebook,
          currentNotebook.pages.map((_, i) => i),
          imageMap,
          exportIncludeBg
        );
        triggerDownload(new Blob([bytes as unknown as BlobPart], { type: 'application/pdf' }), `${currentNotebook.title}.pdf`);
      } else {
        const hiRes = await renderPageToHiResCanvas(currentPage, imageMap, exportIncludeBg, 3.5);
        const mime = exportFormat === 'PNG' ? 'image/png' : 'image/jpeg';
        const ext = exportFormat === 'PNG' ? 'png' : 'jpg';
        hiRes.toBlob(
          (blob) => {
            if (blob) triggerDownload(blob, `${currentNotebook.title}_P${currentPageIdx + 1}.${ext}`);
          },
          mime,
          0.95
        );
      }
      setShowExportModal(false);
      showBanner('書き出しが完了しました');
    } catch (err) {
      showBanner(`書き出しエラー: ${(err as Error).message}`);
    }
  };

  // Cloud folder bidirectional sync
  const handleCloudSync = async () => {
    try {
      const res = await NoteStorage.syncWithCloudFolder();
      setNotebooks(await NoteStorage.listNotebooks());
      showBanner(`同期完了 (${res.folderName}): ↑${res.uploaded} ↓${res.downloaded} マージ${res.merged}`);
    } catch (err) {
      showBanner((err as Error).message);
    }
  };

  // Backup export / import (Android JSON compatible!)
  const handleExportBackup = async () => {
    const json = await NoteStorage.exportBackupJson();
    triggerDownload(new Blob([json], { type: 'application/json' }), `UsefulNote_Backup_${Date.now()}.json`);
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

  return (
    <div className="app-shell">
      <input ref={pdfInputRef} type="file" accept="application/pdf" hidden onChange={handleImportPdf} />
      <input ref={imgInputRef} type="file" accept="image/*" hidden onChange={handleInsertImage} />
      <input ref={backupInputRef} type="file" accept="application/json" hidden onChange={handleImportBackup} />

      {statusBanner && <div className="status-banner">{statusBanner}</div>}

      {!currentNotebook ? (
        /* ==================== HOME SCREEN ==================== */
        <>
          <header className="home-header">
            <div className="brand">
              <PenTool size={22} color="#2563eb" />
              <span>UsefulNote</span>
              <span className="brand-badge">Web + KMP Engine</span>
            </div>
            <div className="row-gap" style={{ flexWrap: 'wrap' }}>
              <button className="btn-secondary" onClick={handleCloudSync} title="Google Drive / OneDrive / iCloud Driveの同期フォルダと双方向マージ同期">
                <FolderSync size={15} /> クラウド同期
              </button>
              <button className="btn-secondary" onClick={handleExportBackup}>
                <Download size={15} /> バックアップ
              </button>
              <button className="btn-secondary" onClick={() => backupInputRef.current?.click()}>
                <Upload size={15} /> 復元
              </button>
              <button className="btn-secondary" onClick={() => pdfInputRef.current?.click()}>
                <FileUp size={15} /> PDF読込
              </button>
              <button className="btn-primary" onClick={() => setShowNewNoteModal(true)}>
                <FilePlus2 size={15} /> 新規ノート
              </button>
              <button
                className="icon-btn"
                onClick={() => updatePrefs({ darkMode: !preferences.darkMode })}
                title="ダークモード切替"
              >
                {preferences.darkMode ? <Sun size={18} /> : <Moon size={18} />}
              </button>
            </div>
          </header>

          <main className="home-body">
            <div className="search-bar">
              <Search size={16} color="#64748b" />
              <input
                type="text"
                placeholder="ノート名・PDF内テキスト・テキストボックスを一括検索..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
              {searchQuery && (
                <button className="icon-btn" onClick={() => setSearchQuery('')}>
                  <X size={15} />
                </button>
              )}
            </div>

            <div className="chip-row" style={{ marginBottom: 12 }}>
              <button
                className={`chip ${selectedFolder === 'ALL' ? 'active' : ''}`}
                onClick={() => setSelectedFolder('ALL')}
              >
                すべて ({notebooks.length})
              </button>
              {folders.map((f) => (
                <button
                  key={f}
                  className={`chip ${selectedFolder === f ? 'active' : ''}`}
                  onClick={() => setSelectedFolder(f)}
                >
                  📁 {f}
                </button>
              ))}
              <button
                className="chip"
                onClick={() => {
                  const name = window.prompt('新しいフォルダ名');
                  if (name && name.trim()) {
                    updatePrefs({ customFolders: Array.from(new Set([...(preferences.customFolders || []), name.trim()])) });
                  }
                }}
              >
                <Plus size={12} /> フォルダ追加
              </button>
            </div>

            {filteredNotebooks.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '64px 16px' }}>
                <p style={{ fontSize: 16, fontWeight: 700, marginBottom: 8 }}>まだノートがありません</p>
                <p className="muted" style={{ marginBottom: 18 }}>
                  「新規ノート」または「PDF読込」から書き始められます。Android版のバックアップJSONもそのまま読み込めます。
                </p>
                <div className="row-gap" style={{ justifyContent: 'center' }}>
                  <button className="btn-primary" onClick={() => setShowNewNoteModal(true)}>
                    <FilePlus2 size={15} /> 新規ノートを作成
                  </button>
                  <button className="btn-secondary" onClick={() => pdfInputRef.current?.click()}>
                    <FileUp size={15} /> PDFを読み込む
                  </button>
                </div>
              </div>
            ) : (
              <div className="notebook-grid">
                {filteredNotebooks.map((nb) => (
                  <div key={nb.id} className="nb-card" onClick={() => openNotebook(nb, 0)}>
                    <div className="nb-card-top">
                      <span className="nb-title">
                        {nb.isPinned ? '📌 ' : ''}
                        {nb.title}
                      </span>
                      <span className="muted">{nb.pages.length}P</span>
                    </div>
                    <div className="nb-meta">
                      {nb.folderName ? `📁 ${nb.folderName} ・ ` : ''}
                      {PAPER_SIZES[nb.defaultPaperSize]?.labelJa || nb.defaultPaperSize} ・{' '}
                      {PAPER_TEMPLATES[nb.defaultTemplate] || nb.defaultTemplate}
                    </div>
                    <div className="nb-meta">
                      更新: {new Date(nb.updatedAt).toLocaleString('ja-JP', { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}
                    </div>
                    <div className="nb-card-actions" onClick={(e) => e.stopPropagation()}>
                      <button
                        className="icon-btn"
                        title="ピン留め"
                        onClick={async () => {
                          await NoteStorage.saveNotebook({ ...nb, isPinned: !nb.isPinned });
                          setNotebooks(await NoteStorage.listNotebooks());
                        }}
                      >
                        <Pin size={15} />
                      </button>
                      <button
                        className="icon-btn"
                        title="削除"
                        onClick={async () => {
                          if (!window.confirm(`「${nb.title}」を削除しますか？`)) return;
                          await NoteStorage.deleteNotebook(nb.id);
                          setNotebooks(await NoteStorage.listNotebooks());
                        }}
                      >
                        <Trash2 size={15} color="#dc2626" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </main>
        </>
      ) : (
        /* ==================== EDITOR SCREEN ==================== */
        <>
          {!isPresentation && (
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
                  <button className="icon-btn" disabled={undoCount === 0} onClick={handleUndo} title="戻す (Ctrl+Z)">
                    <Undo2 size={17} />
                  </button>
                  <button className="icon-btn" disabled={redoCount === 0} onClick={handleRedo} title="進む (Ctrl+Y)">
                    <Redo2 size={17} />
                  </button>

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
                    title="2画面分割（同一PDF・ノートの別ページを並べて表示）"
                  >
                    <Columns2 size={17} />
                  </button>
                  <button
                    className={`icon-btn ${isReadOnly ? 'active' : ''}`}
                    onClick={() => setIsReadOnly((r) => !r)}
                    title="閲覧専用モード"
                  >
                    <Eye size={17} />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() => setIsPresentation(true)}
                    title="プレゼンテーションモード"
                  >
                    <Presentation size={17} />
                  </button>
                  <button className="icon-btn" onClick={() => setShowExportModal(true)} title="PDF / 画像で書き出し">
                    <Download size={17} />
                  </button>
                </div>
              </header>

              <div className="editor-toolbar">
                <button
                  className={`tool-btn ${activeTool === 'PEN' ? 'active' : ''}`}
                  onClick={() => (activeTool === 'PEN' ? setSettingsTab('pen') : setActiveTool('PEN'))}
                >
                  <PenTool size={15} />
                  {activeTool === 'PEN' && <span>{PEN_META[penSettings.penType].labelJa}</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'HIGHLIGHTER' ? 'active' : ''}`}
                  onClick={() =>
                    activeTool === 'HIGHLIGHTER' ? setSettingsTab('pen') : setActiveTool('HIGHLIGHTER')
                  }
                >
                  <Highlighter size={15} />
                  {activeTool === 'HIGHLIGHTER' && <span>マーカー</span>}
                </button>
                <button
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
                  {activeTool === 'ERASER' && <span>消しゴム</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'LASSO' ? 'active' : ''}`}
                  onClick={() => {
                    if (activeTool === 'LASSO') {
                      setLassoMode((m) => (m === 'FREEHAND' ? 'RECTANGLE' : 'FREEHAND'));
                    } else {
                      setActiveTool('LASSO');
                    }
                  }}
                >
                  {lassoMode === 'RECTANGLE' ? <Square size={15} /> : <Lasso size={15} />}
                  {activeTool === 'LASSO' && <span>{lassoMode === 'RECTANGLE' ? '四角選択' : '投げ縄'}</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'TEXT' ? 'active' : ''}`}
                  onClick={() => setActiveTool('TEXT')}
                >
                  <Type size={15} />
                  {activeTool === 'TEXT' && <span>テキスト</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'TAPE' ? 'active' : ''}`}
                  onClick={() => setActiveTool('TAPE')}
                >
                  <Sparkles size={15} />
                  {activeTool === 'TAPE' && <span>暗記テープ</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'LASER' ? 'active' : ''}`}
                  onClick={() => setActiveTool('LASER')}
                >
                  <Sliders size={15} />
                  {activeTool === 'LASER' && <span>レーザー</span>}
                </button>
                <button
                  className={`tool-btn ${activeTool === 'HAND' ? 'active' : ''}`}
                  onClick={() => setActiveTool('HAND')}
                >
                  <Hand size={15} />
                  {activeTool === 'HAND' && <span>移動</span>}
                </button>

                <div className="fpb-divider-v" />

                <button className="tool-btn" onClick={() => setSettingsTab('input')}>
                  <Settings size={14} /> 補正:{currentStabilization.level}
                </button>
                <button
                  className={`tool-btn ${isZoomBoxOpen ? 'active' : ''}`}
                  onClick={() => setIsZoomBoxOpen((z) => !z)}
                >
                  <ZoomIn size={14} /> 拡大枠
                </button>
                <button
                  className={`tool-btn ${writingGuide !== 'NONE' ? 'active' : ''}`}
                  onClick={() => {
                    const order: WritingGuideStyle[] = ['NONE', 'QUAD_BOX', 'HORIZONTAL_LINE', 'VERTICAL_LINE'];
                    setWritingGuide(order[(order.indexOf(writingGuide) + 1) % order.length]);
                  }}
                >
                  <Grid size={14} /> ガイド
                </button>
                <button
                  className={`tool-btn ${rulerVisible ? 'active' : ''}`}
                  onClick={() => setRulerVisible((r) => !r)}
                >
                  <Ruler size={14} /> 定規
                </button>
                <button className="tool-btn" onClick={() => imgInputRef.current?.click()}>
                  <ImageIcon size={14} /> 画像
                </button>
                <button className="tool-btn" onClick={() => setShowStickerModal(true)}>
                  <Sticker size={14} /> ステッカー
                </button>
                <button className="tool-btn" onClick={() => setFitTrigger((v) => v + 1)}>
                  <Maximize2 size={14} /> 全体表示
                </button>
              </div>
            </>
          )}

          <div className="canvas-stage">
            {/* Circular iOS-style sidebar toggle */}
            {!isPresentation && (
              <button
                className="sidebar-fab"
                onClick={() => setShowSidebar((s) => !s)}
                title="ページ一覧サイドバー"
              >
                <PanelLeft size={18} />
              </button>
            )}

            {/* Page List Sidebar */}
            {showSidebar && (
              <aside className="page-sidebar">
                <div className="page-sidebar-header">
                  <span>ページ一覧 ({currentNotebook.pages.length})</span>
                  <button className="icon-btn" onClick={() => setShowSidebar(false)}>
                    <X size={16} />
                  </button>
                </div>
                <div className="page-sidebar-list">
                  {currentNotebook.pages.map((pg, idx) => (
                    <div
                      key={pg.id}
                      className={`page-item ${idx === currentPageIdx ? 'active' : ''}`}
                      onClick={() => setCurrentPageIdx(idx)}
                    >
                      <span>
                        P.{idx + 1} {pg.pdfFileName ? '📄' : ''}
                      </span>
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
                    </div>
                  ))}
                </div>
              </aside>
            )}

            {/* Primary Canvas Pane */}
            {currentPage && (
              <div className="canvas-pane">
                <NoteCanvas
                  page={currentPage}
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
                      (pg) => ({ ...pg, strokes: SharedEngine.eraseAt(pg.strokes, x, y, r, mode) }),
                      false
                    );
                  }}
                  onEraseFinished={() => {
                    // Return to previous tool after 1-shot erase (just like Android app!)
                    if (activeTool === 'ERASER') setActiveTool(prevToolBeforeEraser);
                  }}
                  onLassoPolygonCompleted={(poly) => {
                    const sel = SharedEngine.findLassoPolygon(currentPage, poly);
                    setLassoSelection(sel);
                  }}
                  onLassoRectCompleted={(rect) => {
                    const sel = SharedEngine.findLassoRect(currentPage, rect);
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
                  onSelectionCleared={() => setLassoSelection(null)}
                  onTextTap={(x, y, existing) => {
                    setEditingText({
                      existing,
                      x: existing ? existing.x : x,
                      y: existing ? existing.y : y,
                      text: existing ? existing.text : '',
                      fontSizePt: existing ? existing.fontSizePt : 16,
                      isVertical: existing?.isVertical ?? false,
                      linkUrl: existing?.linkUrl ?? '',
                    });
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
                      maskTapes: pg.maskTapes.map((t) => (t.id === id ? { ...t, isRevealed: !t.isRevealed } : t)),
                    }));
                  }}
                  onZoomTargetMoved={setZoomTargetRect}
                  onEyedropperPicked={(argb) => {
                    setIsEyedropper(false);
                    if (activeTool === 'HIGHLIGHTER') setHighlighterSettings((h) => ({ ...h, colorArgb: argb }));
                    else setPenSettings((p) => ({ ...p, colorArgb: argb }));
                    showBanner(`スポイトで ${argbToHex(argb)} を取得しました`);
                  }}
                  onStatusFeedback={showBanner}
                  onZoomPercentChanged={setZoomPercent}
                  onTwoFingerUndo={handleUndo}
                  onThreeFingerRedo={handleRedo}
                />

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

                {/* Lasso Selection Action Bar */}
                {lassoSelection && (
                  <div className="lasso-bar">
                    <button className="btn-secondary small" onClick={handleLassoScreenshot}>
                      <Camera size={13} /> 高画質スクショ
                    </button>
                    <button className="btn-secondary small" onClick={handleDuplicateSelection}>
                      <Copy size={13} /> 複製
                    </button>
                    <button className="btn-secondary small" onClick={handleSaveSelectionAsSticker}>
                      <Sticker size={13} /> ステッカー化
                    </button>
                    <input
                      type="color"
                      title="選択した線の色を変更"
                      onChange={(e) => handleRecolorSelection(hexToArgb(e.target.value))}
                      style={{ width: 26, height: 26, border: 'none', cursor: 'pointer', background: 'transparent' }}
                    />
                    <button className="btn-danger" style={{ padding: '4px 10px', fontSize: 12 }} onClick={handleDeleteSelection}>
                      削除
                    </button>
                    <button className="icon-btn" onClick={() => setLassoSelection(null)}>
                      <X size={14} />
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
                      右画面 P.{secondaryPageIdx + 1}/{currentNotebook.pages.length}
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
                        (pg) => ({ ...pg, strokes: SharedEngine.eraseAt(pg.strokes, x, y, r, mode) }),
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
                プレゼン終了
              </button>
            </div>
          )}
        </>
      )}

      {/* ==================== MODALS ==================== */}

      {/* New Notebook Modal */}
      {showNewNoteModal && (
        <div className="modal-backdrop" onClick={() => setShowNewNoteModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h3>新規ノート作成</h3>
            <div className="modal-body">
              <div className="form-row">
                <label>タイトル</label>
                <input
                  type="text"
                  placeholder="例：数学ノート・講義メモ"
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                />
              </div>
              <div className="form-row">
                <label>用紙サイズ</label>
                <div className="chip-row">
                  {(Object.keys(PAPER_SIZES) as PaperSize[]).map((sz) => (
                    <button key={sz} className={`chip ${newSize === sz ? 'active' : ''}`} onClick={() => setNewSize(sz)}>
                      {PAPER_SIZES[sz].labelJa}
                    </button>
                  ))}
                </div>
              </div>
              <div className="form-row">
                <label>向き</label>
                <div className="chip-row">
                  <button className={`chip ${newOrient === 'PORTRAIT' ? 'active' : ''}`} onClick={() => setNewOrient('PORTRAIT')}>
                    縦向き
                  </button>
                  <button className={`chip ${newOrient === 'LANDSCAPE' ? 'active' : ''}`} onClick={() => setNewOrient('LANDSCAPE')}>
                    横向き
                  </button>
                </div>
              </div>
              <div className="form-row">
                <label>テンプレート</label>
                <div className="chip-row">
                  {(Object.keys(PAPER_TEMPLATES) as PaperTemplate[]).map((tp) => (
                    <button key={tp} className={`chip ${newTemplate === tp ? 'active' : ''}`} onClick={() => setNewTemplate(tp)}>
                      {PAPER_TEMPLATES[tp]}
                    </button>
                  ))}
                </div>
              </div>
              <div className="form-row">
                <label>紙の色</label>
                <div className="chip-row">
                  {(Object.keys(PAPER_BG_COLORS) as PaperBackgroundColor[]).map((bg) => (
                    <button key={bg} className={`chip ${newBg === bg ? 'active' : ''}`} onClick={() => setNewBg(bg)}>
                      <span className="inline-dot" style={{ background: PAPER_BG_COLORS[bg].hex, border: '1px solid #94a3b8' }} />
                      {PAPER_BG_COLORS[bg].labelJa}
                    </button>
                  ))}
                </div>
              </div>
              {folders.length > 0 && (
                <div className="form-row">
                  <label>フォルダ</label>
                  <select value={newFolder} onChange={(e) => setNewFolder(e.target.value)}>
                    <option value="">なし</option>
                    {folders.map((f) => (
                      <option key={f} value={f}>
                        {f}
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>
            <div className="modal-actions">
              <button className="btn-secondary" onClick={() => setShowNewNoteModal(false)}>
                キャンセル
              </button>
              <button className="btn-primary" onClick={handleCreateNotebook}>
                作成して開く
              </button>
            </div>
          </div>
        </div>
      )}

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

      {/* Text Box Editor Modal (Horizontal / Vertical + Hyperlink) */}
      {editingText && (
        <div className="modal-backdrop" onClick={() => setEditingText(null)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>{editingText.existing ? 'テキスト編集' : 'テキストを追加'}</h3>
            <div className="modal-body">
              <div className="form-row">
                <label>内容</label>
                <textarea
                  rows={4}
                  value={editingText.text}
                  onChange={(e) => setEditingText({ ...editingText, text: e.target.value })}
                  autoFocus
                />
              </div>
              <div className="form-row">
                <label>文字サイズ: {editingText.fontSizePt} pt</label>
                <input
                  type="range"
                  min={8}
                  max={48}
                  value={editingText.fontSizePt}
                  onChange={(e) => setEditingText({ ...editingText, fontSizePt: parseInt(e.target.value, 10) })}
                />
              </div>
              <label className="switch-row">
                <span>縦書きテキスト</span>
                <input
                  type="checkbox"
                  checked={editingText.isVertical}
                  onChange={(e) => setEditingText({ ...editingText, isVertical: e.target.checked })}
                />
              </label>
              <div className="form-row">
                <label>ハイパーリンク (URL または page:3)</label>
                <input
                  type="text"
                  placeholder="https://... または page:2"
                  value={editingText.linkUrl}
                  onChange={(e) => setEditingText({ ...editingText, linkUrl: e.target.value })}
                />
              </div>
            </div>
            <div className="modal-actions">
              {editingText.existing && (
                <button
                  className="btn-danger"
                  onClick={() => {
                    const id = editingText.existing!.id;
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      textBoxes: pg.textBoxes.filter((t) => t.id !== id),
                    }));
                    setEditingText(null);
                  }}
                >
                  削除
                </button>
              )}
              <button className="btn-secondary" onClick={() => setEditingText(null)}>
                キャンセル
              </button>
              <button
                className="btn-primary"
                onClick={() => {
                  const trimmed = editingText.text.trim();
                  if (!trimmed) {
                    setEditingText(null);
                    return;
                  }
                  if (editingText.existing) {
                    const id = editingText.existing.id;
                    mutatePage(currentPageIdx, (pg) => ({
                      ...pg,
                      textBoxes: pg.textBoxes.map((t) =>
                        t.id === id
                          ? {
                              ...t,
                              text: trimmed,
                              fontSizePt: editingText.fontSizePt,
                              isVertical: editingText.isVertical,
                              linkUrl: editingText.linkUrl.trim() || null,
                            }
                          : t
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
                          x: editingText.x,
                          y: editingText.y,
                          fontSizePt: editingText.fontSizePt,
                          colorArgb: penSettings.colorArgb,
                          isVertical: editingText.isVertical,
                          linkUrl: editingText.linkUrl.trim() || null,
                        },
                      ],
                    }));
                  }
                  setEditingText(null);
                }}
              >
                保存
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Export Modal */}
      {showExportModal && (
        <div className="modal-backdrop" onClick={() => setShowExportModal(false)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>高画質書き出し</h3>
            <div className="modal-body">
              <div className="form-row">
                <label>出力形式</label>
                <div className="chip-row">
                  {(['PDF', 'PNG', 'JPEG'] as const).map((fmt) => (
                    <button key={fmt} className={`chip ${exportFormat === fmt ? 'active' : ''}`} onClick={() => setExportFormat(fmt)}>
                      {fmt}
                    </button>
                  ))}
                </div>
              </div>
              <label className="switch-row">
                <span>
                  <strong>背景の罫線・方眼・PDFを含める</strong>
                  <small className="muted block">OFFにすると白紙背景で書き出します</small>
                </span>
                <input
                  type="checkbox"
                  checked={exportIncludeBg}
                  onChange={(e) => setExportIncludeBg(e.target.checked)}
                />
              </label>
            </div>
            <div className="modal-actions">
              <button className="btn-secondary" onClick={() => setShowExportModal(false)}>
                キャンセル
              </button>
              <button className="btn-primary" onClick={handleExport}>
                ダウンロード
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Sticker Picker Modal */}
      {showStickerModal && (
        <div className="modal-backdrop" onClick={() => setShowStickerModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h3>ステッカー</h3>
            <div className="modal-body">
              <div className="chip-row">
                {stickers.map((st) => (
                  <button key={st.id} className="chip" onClick={() => handleInsertSticker(st)}>
                    ✨ {st.name}
                  </button>
                ))}
              </div>
              <small className="muted">
                ヒント：投げ縄で手書きを選択して「ステッカー化」すると、ここにマイステッカーが追加されます。
              </small>
            </div>
            <div className="modal-actions">
              <button className="btn-primary" onClick={() => setShowStickerModal(false)}>
                閉じる
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
