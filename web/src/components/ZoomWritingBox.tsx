import React, { useEffect, useRef } from 'react';
import { Undo2, Redo2, ChevronLeft, ChevronRight, CornerDownLeft, X } from 'lucide-react';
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
  onClose: () => void;
  onStrokeCompleted: (stroke: Stroke) => void;
  onEraseAt: (x: number, y: number, r: number, mode: EraserMode) => void;
  onEraseFinished: () => void;
}

export const ZoomWritingBox: React.FC<ZoomWritingBoxProps> = (props) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const pdfRef = useRef<HTMLCanvasElement | null>(null);
  const drawRef = useRef({
    isDrawing: false,
    isErasing: false,
    stabId: -1,
    activeStroke: null as Stroke | null,
  });

  const redraw = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    const dpr = window.devicePixelRatio || 1;
    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const zr = props.targetRect;
    const zw = Math.max(20, zr.right - zr.left);
    const zh = Math.max(20, zr.bottom - zr.top);
    const scale = Math.min(rect.width / zw, rect.height / zh);

    ctx.save();
    ctx.scale(dpr * scale, dpr * scale);
    ctx.translate(-zr.left, -zr.top);
    renderPageVector(ctx, props.page, {
      pdfCanvas: pdfRef.current,
      imageMap: props.imageMap,
      includePaperBackground: true,
      includeMaskTapes: false,
    });
    if (drawRef.current.activeStroke) {
      drawStroke(ctx, drawRef.current.activeStroke, false);
    }
    ctx.restore();
  };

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
  }, [props.page, props.targetRect]);

  const toPagePt = (e: React.PointerEvent<HTMLCanvasElement>): [number, number] => {
    const rect = canvasRef.current!.getBoundingClientRect();
    const zr = props.targetRect;
    const zw = Math.max(20, zr.right - zr.left);
    const zh = Math.max(20, zr.bottom - zr.top);
    const scale = Math.min(rect.width / zw, rect.height / zh);
    return [zr.left + (e.clientX - rect.left) / scale, zr.top + (e.clientY - rect.top) / scale];
  };

  const onDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    const [px, py] = toPagePt(e);
    if (props.activeTool === 'ERASER') {
      drawRef.current.isErasing = true;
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
    drawRef.current = {
      isDrawing: true,
      isErasing: false,
      stabId,
      activeStroke: {
        id: uid(),
        penType,
        colorArgb,
        baseWidth: width,
        alpha,
        points: pts,
        lineStyle: isHl ? 'SOLID' : props.penSettings.lineStyle,
      },
    };
    redraw();
  };

  const onMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const [px, py] = toPagePt(e);
    if (drawRef.current.isErasing) {
      props.onEraseAt(px, py, props.eraserRadiusPt * 0.4, props.eraserMode);
      return;
    }
    if (!drawRef.current.isDrawing || !drawRef.current.activeStroke) return;
    const pts = SharedEngine.addStabilizerPoint(drawRef.current.stabId, px, py, e.pressure || 0.5, Math.round(performance.now()));
    drawRef.current.activeStroke = { ...drawRef.current.activeStroke, points: pts };
    redraw();
  };

  const onUp = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (drawRef.current.isErasing) {
      drawRef.current.isErasing = false;
      props.onEraseFinished();
      return;
    }
    if (drawRef.current.isDrawing && drawRef.current.activeStroke) {
      const [px, py] = toPagePt(e);
      SharedEngine.addStabilizerPoint(drawRef.current.stabId, px, py, e.pressure || 0.5, Math.round(performance.now()));
      const finalPts = SharedEngine.finishStabilizer(drawRef.current.stabId);
      const st = { ...drawRef.current.activeStroke, points: finalPts.length > 0 ? finalPts : drawRef.current.activeStroke.points };
      drawRef.current = { isDrawing: false, isErasing: false, stabId: -1, activeStroke: null };
      props.onStrokeCompleted(st);
      redraw();
    }
  };

  const approxZoom = (props.page.widthPt / Math.max(16, props.targetRect.right - props.targetRect.left)).toFixed(1);

  return (
    <div className="zoom-box">
      <div className="zoom-box-bar">
        <span className="zoom-box-title">拡大筆記 ({approxZoom}×)</span>
        <div className="row-gap">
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
