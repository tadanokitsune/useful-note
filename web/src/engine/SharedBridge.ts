import * as shared from 'usefulnote-shared';
import type {
  AppPreferences,
  EraserMode,
  LassoSelectionDto,
  Notebook,
  PageData,
  PaperBackgroundColor,
  PaperOrientation,
  PaperSize,
  PaperTemplate,
  PenType,
  RecognizedShapeDto,
  RectBounds,
  StabilizationConfig,
  StickerItem,
  Stroke,
  StrokePoint,
} from '../types/models';

export const SharedEngine = {
  startStabilizer(
    config: StabilizationConfig,
    penType: PenType,
    baseWidth: number,
    isStylus: boolean
  ): number {
    return shared.startStabilizerSession(JSON.stringify(config), penType, baseWidth, isStylus);
  },

  addStabilizerPoint(
    sessionId: number,
    x: number,
    y: number,
    pressure: number,
    timestampMs: number
  ): StrokePoint[] {
    const flat = shared.addStabilizerPointFlat(sessionId, x, y, pressure, timestampMs);
    const out: StrokePoint[] = new Array(flat.length / 4);
    for (let i = 0, j = 0; i < flat.length; i += 4, j++) {
      out[j] = {
        x: flat[i],
        y: flat[i + 1],
        width: flat[i + 2],
        pressure: flat[i + 3],
        timestampMs,
      };
    }
    return out;
  },

  finishStabilizer(sessionId: number): StrokePoint[] {
    const json = shared.finishStabilizerSessionJson(sessionId);
    return JSON.parse(json) as StrokePoint[];
  },

  cancelStabilizer(sessionId: number): void {
    shared.cancelStabilizerSession(sessionId);
  },

  recognizeShape(
    points: StrokePoint[],
    baseWidth: number,
    existingStrokes: Stroke[]
  ): RecognizedShapeDto | null {
    const res = shared.recognizeShapeJson(
      JSON.stringify(points),
      baseWidth,
      JSON.stringify(existingStrokes)
    );
    return res ? (JSON.parse(res) as RecognizedShapeDto) : null;
  },

  adjustSnappedShape(
    shape: RecognizedShapeDto,
    newEndX: number,
    newEndY: number,
    existingStrokes: Stroke[],
    baseWidth: number
  ): RecognizedShapeDto | null {
    const res = shared.adjustSnappedShapeJson(
      JSON.stringify(shape),
      newEndX,
      newEndY,
      JSON.stringify(existingStrokes),
      baseWidth
    );
    return res ? (JSON.parse(res) as RecognizedShapeDto) : null;
  },

  rebuildShapeFromVertexDrag(
    kind: string,
    vertices: { x: number; y: number }[],
    draggedIdx: number,
    newX: number,
    newY: number,
    baseWidth: number
  ): RecognizedShapeDto | null {
    const res = shared.rebuildShapeFromVertexDragJson(
      kind,
      JSON.stringify(vertices),
      draggedIdx,
      newX,
      newY,
      baseWidth
    );
    return res ? (JSON.parse(res) as RecognizedShapeDto) : null;
  },

  generateLinePoints(x0: number, y0: number, x1: number, y1: number, baseWidth: number): StrokePoint[] {
    return JSON.parse(shared.generateLinePointsJson(x0, y0, x1, y1, baseWidth)) as StrokePoint[];
  },

  isScratchOut(points: StrokePoint[], visualScale = 1): boolean {
    return shared.isScratchOutGestureJson(JSON.stringify(points), visualScale);
  },

  findLassoPolygon(page: PageData, polygon: { x: number; y: number }[], requireFullEnclosure = false): LassoSelectionDto {
    const res = shared.findLassoSelectionPolygonJson(JSON.stringify(page), JSON.stringify(polygon), requireFullEnclosure);
    return JSON.parse(res) as LassoSelectionDto;
  },

  findLassoRect(page: PageData, rect: RectBounds, requireFullEnclosure = false): LassoSelectionDto {
    const res = shared.findLassoSelectionRectJson(JSON.stringify(page), JSON.stringify(rect), requireFullEnclosure);
    return JSON.parse(res) as LassoSelectionDto;
  },

  eraseAt(
    strokes: Stroke[],
    x: number,
    y: number,
    radiusPt: number,
    mode: EraserMode
  ): Stroke[] {
    const res = shared.eraseStrokesAtJson(JSON.stringify(strokes), x, y, radiusPt, mode);
    return JSON.parse(res) as Stroke[];
  },

  defaultPreferences(): AppPreferences {
    return JSON.parse(shared.defaultPreferencesJson()) as AppPreferences;
  },

  defaultStickers(): StickerItem[] {
    return JSON.parse(shared.defaultStickersJson()) as StickerItem[];
  },

  getTranslations(lang: string): Record<string, string> {
    return JSON.parse(shared.getTranslationsJson(lang || 'SYSTEM')) as Record<string, string>;
  },

  createNewNotebook(
    title: string,
    paperSize: PaperSize,
    orientation: PaperOrientation,
    template: PaperTemplate,
    bgColor: PaperBackgroundColor,
    folderName = ''
  ): Notebook {
    return JSON.parse(
      shared.createNewNotebookJson(title, paperSize, orientation, template, bgColor, folderName)
    ) as Notebook;
  },
};
