import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Undo2,
  Redo2,
  ChevronLeft,
  ChevronRight,
  CornerDownLeft,
  X,
  GripHorizontal,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import type {
  ActiveTool,
  EraserMode,
  HighlighterSettings,
  InputMode,
  PageData,
  PenSettings,
  RectBounds,
  StabilizationConfig,
  Stroke,
} from '../types/models';
import { uid } from '../types/models';
import { SharedEngine } from '../engine/SharedBridge';
import { drawStroke, renderPageVector } from '../engine/CanvasRenderer';
import { renderPdfPageHiDpi } from '../engine/PdfEngine';

interface ZoomWritingBoxProps {
  page: PageData;
  imageMap: Map<string, HTMLImageElement>;
  targetRect: RectBounds;
  activeTool: ActiveTool;
  penSettings: PenSettings;
  highlighterSettings: HighlighterSettings;
  eraserMode: EraserMode;
  eraserRadiusPt: number;
  inputMode: InputMode;
  stabilizationConfig: StabilizationConfig;
  canUndo: boolean;
  canRedo: boolean;
  onUndo: () => void;
  onRedo: () => void;
  onStepLeft: () => void;
  onStepRight: () => void;
  onNewLine: () => void;
  onTargetRectChange?: (rect: RectBounds) => void;
  onClose: () => void;
  onStrokeCompleted: (stroke: Stroke) => void;
  onEraseAt: (x: number, y: number, r: number, mode: EraserMode) => void;
  onEraseFinished: () => void;
}

type ResizeDir = 'n' | 's' | 'e' | 'w' | 'ne' | 'nw' | 'se' | 'sw';

const MIN_BOX_W = 280;
const MIN_BOX_H = 150;

function computeInitialBox(): { x: number; y: number; width: number; height: number } {
  const vw = typeof window !== 'undefined' ? window.innerWidth : 900;
  const vh = typeof window !== 'undefined' ? window.innerHeight : 700;
  const width = Math.min(760, Math.max(MIN_BOX_W, vw - 24));
  const height = Math.min(250, Math.max(180, Math.round(vh * 0.3)));
  const x = Math.max(8, Math.round((vw - width) / 2));
  const y = Math.max(64, vh - height - 16);
  return { x, y, width, height };
}

export const ZoomWritingBox: React.FC<ZoomWritingBoxProps> = (props) => {
  const [box, setBox] = useState(computeInitialBox);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const pdfRef = useRef<HTMLCanvasElement | null>(null);
  const propsRef = useRef(props);
  propsRef.current = props;

  const drawRef = useRef({
    isDrawing: false,
    isErasing: false,
    stabId: -1,
    activeStroke: null as Stroke | null,
    activePointers: new Map<number, { x: number; y: number }>(),
    isPinching: false,
    pinchStartDist: 0,
    pinchStartRect: null as RectBounds | null,
    pinchLastMidX: 0,
    pinchLastMidY: 0,
  });

  const dragRef = useRef<{
    mode: 'move' | ResizeDir;
    pointerId: number;
    startClientX: number;
    startClientY: number;
    startBox: { x: number; y: number; width: number; height: number };
  } | null>(null);

  // Keep floating box inside viewport when window resizes
  useEffect(() => {
    const onWinResize = () => {
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      setBox((b) => {
        const width = Math.min(b.width, Math.max(MIN_BOX_W, vw - 16));
        const height = Math.min(b.height, Math.max(MIN_BOX_H, vh - 80));
        const x = Math.max(8, Math.min(vw - width - 8, b.x));
        const y = Math.max(52, Math.min(vh - height - 8, b.y));
        return { x, y, width, height };
      });
    };
    window.addEventListener('resize', onWinResize);
    return () => window.removeEventListener('resize', onWinResize);
  }, []);

  const clampTargetRect = useCallback((r: RectBounds): RectBounds => {
    const p = propsRef.current.page;
    const minW = Math.max(24, p.widthPt / 14);
    const maxW = p.widthPt;
    const minH = Math.max(16, p.heightPt / 18);
    const maxH = p.heightPt;
    const w = Math.max(minW, Math.min(maxW, r.right - r.left));
    const h = Math.max(minH, Math.min(maxH, r.bottom - r.top));
    const left = Math.max(0, Math.min(p.widthPt - w, r.left));
    const top = Math.max(0, Math.min(p.heightPt - h, r.top));
    return { left, top, right: left + w, bottom: top + h };
  }, []);

  const scaleTargetRect = useCallback(
    (factor: number) => {
      const cb = propsRef.current.onTargetRectChange;
      if (!cb) return;
      const zr = propsRef.current.targetRect;
      const cx = (zr.left + zr.right) * 0.5;
      const cy = (zr.top + zr.bottom) * 0.5;
      const nw = (zr.right - zr.left) * factor;
      const nh = (zr.bottom - zr.top) * factor;
      cb(
        clampTargetRect({
          left: cx - nw * 0.5,
          top: cy - nh * 0.5,
          right: cx + nw * 0.5,
          bottom: cy + nh * 0.5,
        })
      );
    },
    [clampTargetRect]
  );

  const redraw = useCallback(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    const dpr = window.devicePixelRatio || 1;
    const targetW = Math.round(rect.width * dpr);
    const targetH = Math.round(rect.height * dpr);
    if (canvas.width !== targetW || canvas.height !== targetH) {
      canvas.width = targetW;
      canvas.height = targetH;
    }
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const p = propsRef.current;
    const zr = p.targetRect;
    const zw = Math.max(20, zr.right - zr.left);
    const zh = Math.max(20, zr.bottom - zr.top);
    const scale = Math.min(rect.width / zw, rect.height / zh);

    ctx.save();
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.fillStyle = '#f8fafc';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.scale(dpr * scale, dpr * scale);
    ctx.translate(-zr.left, -zr.top);
    renderPageVector(ctx, p.page, {
      pdfCanvas: pdfRef.current,
      imageMap: p.imageMap,
      includePaperBackground: true,
      includeMaskTapes: false,
    });
    if (drawRef.current.activeStroke) {
      drawStroke(ctx, drawRef.current.activeStroke, false);
    }
    ctx.restore();
  }, []);

  useEffect(() => {
    if (props.page.pdfFileName && props.page.pdfPageIndex != null) {
      renderPdfPageHiDpi(props.page.pdfFileName, props.page.pdfPageIndex, 4.0).then((bmp) => {
        pdfRef.current = bmp;
        redraw();
      });
    } else {
      pdfRef.current = null;
    }
    redraw();
  }, [props.page, props.targetRect, box.width, box.height, redraw]);

  // Redraw immediately when resized
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => redraw());
    ro.observe(canvas);
    return () => ro.disconnect();
  }, [redraw]);

  // Non-passive wheel & Safari gesture zoom inside the ZoomWritingBox canvas
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    let gestureStartRect: RectBounds | null = null;

    const onWheel = (e: WheelEvent) => {
      if (!propsRef.current.onTargetRectChange) return;
      e.preventDefault();
      if (e.ctrlKey || e.metaKey) {
        const factor = Math.exp(e.deltaY * 0.008);
        scaleTargetRect(Math.max(0.8, Math.min(1.25, factor)));
      } else {
        const zr = propsRef.current.targetRect;
        const rect = canvas.getBoundingClientRect();
        const scale = Math.min(
          rect.width / Math.max(20, zr.right - zr.left),
          rect.height / Math.max(20, zr.bottom - zr.top)
        );
        const dx = e.deltaX / Math.max(0.5, scale);
        const dy = e.deltaY / Math.max(0.5, scale);
        propsRef.current.onTargetRectChange(
          clampTargetRect({
            left: zr.left + dx,
            top: zr.top + dy,
            right: zr.right + dx,
            bottom: zr.bottom + dy,
          })
        );
      }
    };

    type SafariGestureEvent = Event & { scale?: number };
    const onGestureStart = (ev: Event) => {
      ev.preventDefault();
      gestureStartRect = { ...propsRef.current.targetRect };
    };
    const onGestureChange = (ev: Event) => {
      ev.preventDefault();
      if (!gestureStartRect || drawRef.current.activePointers.size >= 2) return;
      const cb = propsRef.current.onTargetRectChange;
      if (!cb) return;
      const gScale = Math.max(0.25, Math.min(4, (ev as SafariGestureEvent).scale || 1));
      const cx = (gestureStartRect.left + gestureStartRect.right) * 0.5;
      const cy = (gestureStartRect.top + gestureStartRect.bottom) * 0.5;
      const nw = (gestureStartRect.right - gestureStartRect.left) / gScale;
      const nh = (gestureStartRect.bottom - gestureStartRect.top) / gScale;
      cb(
        clampTargetRect({
          left: cx - nw * 0.5,
          top: cy - nh * 0.5,
          right: cx + nw * 0.5,
          bottom: cy + nh * 0.5,
        })
      );
    };
    const onGestureEnd = (ev: Event) => {
      ev.preventDefault();
      gestureStartRect = null;
    };

    canvas.addEventListener('wheel', onWheel, { passive: false });
    canvas.addEventListener('gesturestart', onGestureStart, { passive: false });
    canvas.addEventListener('gesturechange', onGestureChange, { passive: false });
    canvas.addEventListener('gestureend', onGestureEnd, { passive: false });
    return () => {
      canvas.removeEventListener('wheel', onWheel);
      canvas.removeEventListener('gesturestart', onGestureStart);
      canvas.removeEventListener('gesturechange', onGestureChange);
      canvas.removeEventListener('gestureend', onGestureEnd);
    };
  }, [clampTargetRect, scaleTargetRect]);

  // Global window pointer move/up for smooth moving & resizing the floating box
  const startBoxDrag = (mode: 'move' | ResizeDir) => (e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('button')) return;
    e.preventDefault();
    e.stopPropagation();
    dragRef.current = {
      mode,
      pointerId: e.pointerId,
      startClientX: e.clientX,
      startClientY: e.clientY,
      startBox: { ...box },
    };

    const onWinMove = (ev: PointerEvent) => {
      const d = dragRef.current;
      if (!d || ev.pointerId !== d.pointerId) return;
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      const dx = ev.clientX - d.startClientX;
      const dy = ev.clientY - d.startClientY;
      const sb = d.startBox;

      if (d.mode === 'move') {
        const nx = Math.max(8, Math.min(vw - sb.width - 8, sb.x + dx));
        const ny = Math.max(52, Math.min(vh - sb.height - 8, sb.y + dy));
        setBox({ ...sb, x: nx, y: ny });
        return;
      }

      let x = sb.x;
      let y = sb.y;
      let width = sb.width;
      let height = sb.height;

      if (d.mode.includes('e')) {
        width = Math.max(MIN_BOX_W, Math.min(vw - x - 8, sb.width + dx));
      }
      if (d.mode.includes('s')) {
        height = Math.max(MIN_BOX_H, Math.min(vh - y - 8, sb.height + dy));
      }
      if (d.mode.includes('w')) {
        const maxLeftShift = sb.x - 8;
        const clampedDx = Math.max(-maxLeftShift, Math.min(sb.width - MIN_BOX_W, dx));
        x = sb.x + clampedDx;
        width = sb.width - clampedDx;
      }
      if (d.mode.includes('n')) {
        const maxTopShift = sb.y - 52;
        const clampedDy = Math.max(-maxTopShift, Math.min(sb.height - MIN_BOX_H, dy));
        y = sb.y + clampedDy;
        height = sb.height - clampedDy;
      }

      setBox({ x, y, width, height });
    };

    const onWinUp = (ev: PointerEvent) => {
      if (dragRef.current && ev.pointerId === dragRef.current.pointerId) {
        dragRef.current = null;
        window.removeEventListener('pointermove', onWinMove);
        window.removeEventListener('pointerup', onWinUp);
        window.removeEventListener('pointercancel', onWinUp);
      }
    };

    window.addEventListener('pointermove', onWinMove);
    window.addEventListener('pointerup', onWinUp);
    window.addEventListener('pointercancel', onWinUp);
  };

  const toPagePt = (e: React.PointerEvent<HTMLCanvasElement>): [number, number] => {
    const rect = canvasRef.current!.getBoundingClientRect();
    const zr = props.targetRect;
    const zw = Math.max(20, zr.right - zr.left);
    const zh = Math.max(20, zr.bottom - zr.top);
    const scale = Math.min(rect.width / zw, rect.height / zh);
    return [zr.left + (e.clientX - rect.left) / scale, zr.top + (e.clientY - rect.top) / scale];
  };

  const onDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    try {
      e.currentTarget.setPointerCapture(e.pointerId);
    } catch {
      // Safari multi-touch fallback
    }
    const dr = drawRef.current;
    if (e.pointerType !== 'pen') {
      dr.activePointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (dr.activePointers.size >= 2) {
        // Cancel any in-progress stroke and enter 2-finger pinch/pan for targetRect
        if (dr.isDrawing && dr.stabId >= 0) {
          SharedEngine.finishStabilizer(dr.stabId);
        }
        dr.isDrawing = false;
        dr.isErasing = false;
        dr.activeStroke = null;
        dr.stabId = -1;
        const pts = Array.from(dr.activePointers.values());
        dr.isPinching = true;
        dr.pinchStartDist = Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y);
        dr.pinchStartRect = { ...props.targetRect };
        dr.pinchLastMidX = (pts[0].x + pts[1].x) * 0.5;
        dr.pinchLastMidY = (pts[0].y + pts[1].y) * 0.5;
        redraw();
        return;
      }
    }

    const [px, py] = toPagePt(e);
    if (props.activeTool === 'ERASER') {
      dr.isErasing = true;
      props.onEraseAt(px, py, props.eraserRadiusPt * 0.4, props.eraserMode);
      return;
    }
    const isHl = props.activeTool === 'HIGHLIGHTER';
    const penType = isHl ? 'HIGHLIGHTER' : props.penSettings.penType;
    const width = isHl ? props.highlighterSettings.widthPt : props.penSettings.widthPt;
    const colorArgb = isHl ? props.highlighterSettings.colorArgb : props.penSettings.colorArgb;
    const alpha = isHl ? props.highlighterSettings.alpha : props.penSettings.alpha;
    const stabId = SharedEngine.startStabilizer(
      props.stabilizationConfig,
      penType,
      width,
      (e.pointerType === 'pen' || e.pointerType === 'mouse') && props.inputMode !== 'FINGER'
    );
    const pts = SharedEngine.addStabilizerPoint(stabId, px, py, e.pressure || 0.5, Math.round(performance.now()));
    dr.isDrawing = true;
    dr.isErasing = false;
    dr.stabId = stabId;
    dr.activeStroke = {
      id: uid(),
      penType,
      colorArgb,
      baseWidth: width,
      alpha,
      points: pts,
      lineStyle: isHl ? 'SOLID' : props.penSettings.lineStyle,
    };
    redraw();
  };

  const onMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const dr = drawRef.current;
    if (dr.activePointers.has(e.pointerId)) {
      dr.activePointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    }
    if (dr.isPinching && dr.activePointers.size >= 2 && dr.pinchStartRect && props.onTargetRectChange) {
      const pts = Array.from(dr.activePointers.values());
      const dist = Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y);
      const midX = (pts[0].x + pts[1].x) * 0.5;
      const midY = (pts[0].y + pts[1].y) * 0.5;
      const dxCss = midX - dr.pinchLastMidX;
      const dyCss = midY - dr.pinchLastMidY;
      dr.pinchLastMidX = midX;
      dr.pinchLastMidY = midY;

      const rect = canvasRef.current!.getBoundingClientRect();
      const curZr = props.targetRect;
      const curScale = Math.min(
        rect.width / Math.max(20, curZr.right - curZr.left),
        rect.height / Math.max(20, curZr.bottom - curZr.top)
      );
      const ratio = dr.pinchStartDist > 10 ? dr.pinchStartDist / Math.max(10, dist) : 1;
      const baseW = dr.pinchStartRect.right - dr.pinchStartRect.left;
      const baseH = dr.pinchStartRect.bottom - dr.pinchStartRect.top;
      const nw = baseW * ratio;
      const nh = baseH * ratio;
      const cx = (curZr.left + curZr.right) * 0.5 - dxCss / Math.max(0.5, curScale);
      const cy = (curZr.top + curZr.bottom) * 0.5 - dyCss / Math.max(0.5, curScale);
      props.onTargetRectChange(
        clampTargetRect({
          left: cx - nw * 0.5,
          top: cy - nh * 0.5,
          right: cx + nw * 0.5,
          bottom: cy + nh * 0.5,
        })
      );
      return;
    }

    const [px, py] = toPagePt(e);
    if (dr.isErasing) {
      props.onEraseAt(px, py, props.eraserRadiusPt * 0.4, props.eraserMode);
      return;
    }
    if (!dr.isDrawing || !dr.activeStroke) return;
    const pts = SharedEngine.addStabilizerPoint(dr.stabId, px, py, e.pressure || 0.5, Math.round(performance.now()));
    dr.activeStroke = { ...dr.activeStroke, points: pts };
    redraw();
  };

  const onUp = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const dr = drawRef.current;
    dr.activePointers.delete(e.pointerId);
    if (dr.isPinching) {
      if (dr.activePointers.size < 2) {
        dr.isPinching = false;
        dr.pinchStartRect = null;
      }
      return;
    }
    if (dr.isErasing) {
      dr.isErasing = false;
      props.onEraseFinished();
      return;
    }
    if (dr.isDrawing && dr.activeStroke) {
      const [px, py] = toPagePt(e);
      SharedEngine.addStabilizerPoint(dr.stabId, px, py, e.pressure || 0.5, Math.round(performance.now()));
      const finalPts = SharedEngine.finishStabilizer(dr.stabId);
      const st = { ...dr.activeStroke, points: finalPts.length > 0 ? finalPts : dr.activeStroke.points };
      dr.isDrawing = false;
      dr.stabId = -1;
      dr.activeStroke = null;
      props.onStrokeCompleted(st);
      redraw();
    }
  };

  const approxZoom = (props.page.widthPt / Math.max(16, props.targetRect.right - props.targetRect.left)).toFixed(1);

  return (
    <div
      className="zoom-box"
      style={{
        left: box.x,
        top: box.y,
        width: box.width,
        height: box.height,
      }}
    >
      {/* Edge & Corner Resize Handles */}
      <div className="zoom-resize-edge zoom-resize-n" onPointerDown={startBoxDrag('n')} />
      <div className="zoom-resize-edge zoom-resize-s" onPointerDown={startBoxDrag('s')} />
      <div className="zoom-resize-edge zoom-resize-w" onPointerDown={startBoxDrag('w')} />
      <div className="zoom-resize-edge zoom-resize-e" onPointerDown={startBoxDrag('e')} />
      <div className="zoom-resize-corner zoom-resize-nw" onPointerDown={startBoxDrag('nw')} />
      <div className="zoom-resize-corner zoom-resize-ne" onPointerDown={startBoxDrag('ne')} />
      <div className="zoom-resize-corner zoom-resize-sw" onPointerDown={startBoxDrag('sw')} />
      <div className="zoom-resize-corner zoom-resize-se" onPointerDown={startBoxDrag('se')} title="ドラッグでサイズ変更" />

      {/* Draggable Title Bar */}
      <div className="zoom-box-bar" onPointerDown={startBoxDrag('move')} title="ドラッグで拡大枠を移動">
        <div className="row-gap" style={{ minWidth: 0 }}>
          <GripHorizontal size={16} className="muted" style={{ flexShrink: 0 }} />
          <span className="zoom-box-title">拡大筆記 ({approxZoom}×)</span>
        </div>
        <div className="row-gap">
          {props.onTargetRectChange && (
            <>
              <button
                className="icon-btn"
                onClick={() => scaleTargetRect(1.2)}
                title="縮小（表示範囲を広く）"
              >
                <ZoomOut size={15} />
              </button>
              <button
                className="icon-btn"
                onClick={() => scaleTargetRect(0.83)}
                title="拡大（高倍率）"
              >
                <ZoomIn size={15} />
              </button>
            </>
          )}
          <button className="icon-btn" disabled={!props.canUndo} onClick={props.onUndo} title="戻す">
            <Undo2 size={16} />
          </button>
          <button className="icon-btn" disabled={!props.canRedo} onClick={props.onRedo} title="進む">
            <Redo2 size={16} />
          </button>
          <button className="icon-btn" onClick={props.onStepLeft} title="左へ">
            <ChevronLeft size={16} />
          </button>
          <button className="icon-btn" onClick={props.onStepRight} title="右へ">
            <ChevronRight size={16} />
          </button>
          <button className="icon-btn" onClick={props.onNewLine} title="改行">
            <CornerDownLeft size={16} />
          </button>
          <button className="icon-btn" onClick={props.onClose} title="閉じる">
            <X size={16} />
          </button>
        </div>
      </div>

      <canvas
        ref={canvasRef}
        className="zoom-box-canvas"
        onPointerDown={onDown}
        onPointerMove={onMove}
        onPointerUp={onUp}
        onPointerCancel={onUp}
      />
    </div>
  );
};
