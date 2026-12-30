declare module 'usefulnote-shared' {
  export function startStabilizerSession(
    configJson: string,
    penTypeName: string,
    baseWidth: number,
    isStylus: boolean
  ): number;

  export function addStabilizerPointFlat(
    sessionId: number,
    x: number,
    y: number,
    pressure: number,
    timestampMs: number
  ): Float32Array;

  export function finishStabilizerSessionJson(sessionId: number): string;
  export function cancelStabilizerSession(sessionId: number): void;

  export function recognizeShapeJson(
    pointsJson: string,
    baseWidth: number,
    existingStrokesJson: string
  ): string | null;

  export function adjustSnappedShapeJson(
    shapeDtoJson: string,
    newEndX: number,
    newEndY: number,
    existingStrokesJson: string,
    baseWidth: number
  ): string | null;

  export function rebuildShapeFromVertexDragJson(
    kindName: string,
    verticesJson: string,
    draggedIdx: number,
    newX: number,
    newY: number,
    baseWidth: number
  ): string | null;

  export function generateLinePointsJson(
    x0: number,
    y0: number,
    x1: number,
    y1: number,
    baseWidth: number
  ): string;

  export function isScratchOutGestureJson(pointsJson: string, visualScale?: number): boolean;

  export function findLassoSelectionPolygonJson(pageJson: string, polygonJson: string, requireFullEnclosure?: boolean): string;
  export function findLassoSelectionRectJson(pageJson: string, rectJson: string, requireFullEnclosure?: boolean): string;

  export function eraseStrokesAtJson(
    strokesJson: string,
    x: number,
    y: number,
    radiusPt: number,
    eraserModeName: string
  ): string;

  export function defaultPreferencesJson(): string;
  export function defaultStickersJson(): string;
  export function getTranslationsJson(langName: string): string;

  export function createNewNotebookJson(
    title: string,
    paperSizeName: string,
    orientationName: string,
    templateName: string,
    bgColorName: string,
    folderName: string
  ): string;
}
