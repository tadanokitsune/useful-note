import React, { useEffect, useRef, useCallback } from 'react';
import type {
  ActiveTool,
  EraserMode,
  FingerRole,
  HighlighterSettings,
  InputMode,
  LassoMode,
  LassoSelectionDto,
  PageData,
  PenSettings,
  RecognizedShapeDto,
  RectBounds,
  StabilizationConfig,
  Stroke,
  StrokePoint,
  ShapeToolMode,
  ShapeArrowMode,
  MathCurvePreset,
  TextBoxItem,
  WritingGuideStyle,
} from '../types/models';
import { uid } from '../types/models';
import { SharedEngine } from '../engine/SharedBridge';
import { drawStroke, renderPageVector } from '../engine/CanvasRenderer';
import { renderPdfPageHiDpi } from '../engine/PdfEngine';

function buildWebDragRect(x0: number, y0: number, x1: number, y1: number, baseWidth: number): StrokePoint[] {
  const l = Math.min(x0, x1), r = Math.max(x0, x1);
  const t = Math.min(y0, y1), b = Math.max(y0, y1);
  const corners: [number, number][] = [[l, t], [r, t], [r, b], [l, b], [l, t]];
  const pts: StrokePoint[] = [];
  for (let i = 0; i < 4; i++) {
    const [ax, ay] = corners[i], [bx, by] = corners[i + 1];
    const steps = 10;
    for (let s = 0; s <= steps; s++) {
      if (i > 0 && s === 0) continue;
      const u = s / steps;
      pts.push({ x: ax + (bx - ax) * u, y: ay + (by - ay) * u, pressure: 0.65, width: baseWidth, timestampMs: 0 });
    }
  }
  return pts;
}

function buildWebDragEllipse(x0: number, y0: number, x1: number, y1: number, baseWidth: number): StrokePoint[] {
  const cx = (x0 + x1) * 0.5, cy = (y0 + y1) * 0.5;
  const rx = Math.max(2, Math.abs(x1 - x0) * 0.5), ry = Math.max(2, Math.abs(y1 - y0) * 0.5);
  const pts: StrokePoint[] = [];
  const steps = 64;
  for (let i = 0; i <= steps; i++) {
    const ang = (i / steps) * Math.PI * 2;
    pts.push({ x: cx + Math.cos(ang) * rx, y: cy + Math.sin(ang) * ry, pressure: 0.65, width: baseWidth, timestampMs: 0 });
  }
  return pts;
}

function webArrowWings(tipX: number, tipY: number, fromX: number, fromY: number, wingLen: number, width: number): StrokePoint[] {
  const dx = fromX - tipX, dy = fromY - tipY;
  const len = Math.max(1e-4, Math.hypot(dx, dy));
  const bx = dx / len, by = dy / len;
  const ang = (28 * Math.PI) / 180;
  const c = Math.cos(ang), s = Math.sin(ang);
  const lx = tipX + (bx * c - by * s) * wingLen;
  const ly = tipY + (bx * s + by * c) * wingLen;
  const rx = tipX + (bx * c + by * s) * wingLen;
  const ry = tipY + (-bx * s + by * c) * wingLen;
  return [
    { x: tipX, y: tipY, pressure: 0.65, width, timestampMs: 0 },
    { x: lx, y: ly, pressure: 0.65, width, timestampMs: 0 },
    { x: tipX, y: tipY, pressure: 0.65, width, timestampMs: 0 },
    { x: rx, y: ry, pressure: 0.65, width, timestampMs: 0 },
    { x: tipX, y: tipY, pressure: 0.65, width, timestampMs: 0 },
  ];
}

function rdpSimplifyWeb(pts: StrokePoint[], eps: number): StrokePoint[] {
  if (pts.length <= 2) return pts;
  const first = pts[0], last = pts[pts.length - 1];
  const dx = last.x - first.x, dy = last.y - first.y;
  const len = Math.max(1e-4, Math.hypot(dx, dy));
  let maxDist = 0, idx = 0;
  for (let i = 1; i < pts.length - 1; i++) {
    const d = Math.abs(dy * pts[i].x - dx * pts[i].y + last.x * first.y - last.y * first.x) / len;
    if (d > maxDist) { maxDist = d; idx = i; }
  }
  if (maxDist > eps) {
    const left = rdpSimplifyWeb(pts.slice(0, idx + 1), eps);
    const right = rdpSimplifyWeb(pts.slice(idx), eps);
    return [...left.slice(0, -1), ...right];
  }
  return [first, last];
}

function fitPolyLeastSquaresWeb(xs: number[], ys: number[], degree: number): number[] | null {
  const m = degree + 1;
  if (xs.length < m) return null;
  const a: number[][] = Array.from({ length: m }, () => Array(m).fill(0));
  const b: number[] = Array(m).fill(0);
  const pows: number[] = Array(2 * degree + 1).fill(1);
  for (let i = 0; i < xs.length; i++) {
    const x = xs[i], y = ys[i];
    pows[0] = 1;
    for (let k = 1; k <= 2 * degree; k++) pows[k] = pows[k - 1] * x;
    for (let r = 0; r < m; r++) {
      b[r] += pows[r] * y;
      for (let c = 0; c < m; c++) {
        a[r][c] += pows[r + c];
      }
    }
  }
  for (let r = 0; r < m; r++) a[r][r] += 1e-5;
  for (let col = 0; col < m; col++) {
    let pivot = col;
    for (let row = col + 1; row < m; row++) {
      if (Math.abs(a[row][col]) > Math.abs(a[pivot][col])) pivot = row;
    }
    if (Math.abs(a[pivot][col]) < 1e-11) return null;
    if (pivot !== col) {
      [a[col], a[pivot]] = [a[pivot], a[col]];
      [b[col], b[pivot]] = [b[pivot], b[col]];
    }
    const diag = a[col][col];
    for (let row = col + 1; row < m; row++) {
      const factor = a[row][col] / diag;
      for (let c = col; c < m; c++) a[row][c] -= factor * a[col][c];
      b[row] -= factor * b[col];
    }
  }
  const sol: number[] = Array(m).fill(0);
  for (let r = m - 1; r >= 0; r--) {
    let sum = b[r];
    for (let c = r + 1; c < m; c++) sum -= a[r][c] * sol[c];
    sol[r] = sum / a[r][r];
  }
  return sol;
}

function evalPolyWeb(coeffs: number[], t: number): number {
  let acc = 0, p = 1;
  for (const c of coeffs) { acc += c * p; p *= t; }
  return acc;
}

function solveSinusoidForOmegaWeb(us: number[], ys: number[], omega: number): { a: number; b: number; c: number; rmse: number } | null {
  const m: number[][] = [[0, 0, 0], [0, 0, 0], [0, 0, 0]];
  const rhs = [0, 0, 0];
  for (let i = 0; i < us.length; i++) {
    const s = Math.sin(omega * us[i]), c = Math.cos(omega * us[i]), y = ys[i];
    m[0][0] += s * s; m[0][1] += s * c; m[0][2] += s;
    m[1][1] += c * c; m[1][2] += c;
    m[2][2] += 1;
    rhs[0] += s * y; rhs[1] += c * y; rhs[2] += y;
  }
  m[1][0] = m[0][1]; m[2][0] = m[0][2]; m[2][1] = m[1][2];
  m[0][0] += 1e-6; m[1][1] += 1e-6; m[2][2] += 1e-6;
  for (let col = 0; col < 3; col++) {
    let pivot = col;
    for (let row = col + 1; row < 3; row++) {
      if (Math.abs(m[row][col]) > Math.abs(m[pivot][col])) pivot = row;
    }
    if (Math.abs(m[pivot][col]) < 1e-11) return null;
    if (pivot !== col) {
      [m[col], m[pivot]] = [m[pivot], m[col]];
      [rhs[col], rhs[pivot]] = [rhs[pivot], rhs[col]];
    }
    const diag = m[col][col];
    for (let row = col + 1; row < 3; row++) {
      const f = m[row][col] / diag;
      for (let c = col; c < 3; c++) m[row][c] -= f * m[col][c];
      rhs[row] -= f * rhs[col];
    }
  }
  const sol = [0, 0, 0];
  for (let r = 2; r >= 0; r--) {
    let sum = rhs[r];
    for (let c = r + 1; c < 3; c++) sum -= m[r][c] * sol[c];
    sol[r] = sum / m[r][r];
  }
  let errSq = 0;
  for (let i = 0; i < us.length; i++) {
    const pred = sol[0] * Math.sin(omega * us[i]) + sol[1] * Math.cos(omega * us[i]) + sol[2];
    const d = pred - ys[i];
    errSq += d * d;
  }
  return { a: sol[0], b: sol[1], c: sol[2], rmse: Math.sqrt(errSq / us.length) };
}

function fitSinusoidFreePeriodWeb(us: number[], ys: number[]): { a: number; b: number; c: number; omega: number } | null {
  if (us.length < 6) return null;
  const minW = 0.5 * Math.PI;
  const maxW = 10.0 * Math.PI;
  const coarseSteps = 95;
  let best: { a: number; b: number; c: number; omega: number; rmse: number } | null = null;
  for (let k = 0; k <= coarseSteps; k++) {
    const w = minW + ((maxW - minW) * k) / coarseSteps;
    const fit = solveSinusoidForOmegaWeb(us, ys, w);
    if (fit && (!best || fit.rmse < best.rmse)) best = { ...fit, omega: w };
  }
  if (!best) return null;
  const centerW = best.omega;
  const stepW = (maxW - minW) / coarseSteps;
  for (let k = -10; k <= 10; k++) {
    const w = Math.max(minW, Math.min(maxW, centerW + (stepW * k) / 10));
    const fit = solveSinusoidForOmegaWeb(us, ys, w);
    if (fit && fit.rmse < best.rmse) best = { ...fit, omega: w };
  }
  return { a: best.a, b: best.b, c: best.c, omega: best.omega };
}

function buildWebMathCurvePoints(
  rawPoints: StrokePoint[],
  preset: MathCurvePreset,
  baseWidth: number
): StrokePoint[] {
  if (rawPoints.length < 2) return rawPoints;
  const first = rawPoints[0];
  const last = rawPoints[rawPoints.length - 1];
  const mid = rawPoints[Math.floor(rawPoints.length / 2)];
  const q1 = rawPoints[Math.floor(rawPoints.length / 4)];
  const q3 = rawPoints[Math.floor((rawPoints.length * 3) / 4)];

  let minX = first.x, maxX = first.x, minY = first.y, maxY = first.y;
  for (const p of rawPoints) {
    if (p.x < minX) minX = p.x;
    if (p.x > maxX) maxX = p.x;
    if (p.y < minY) minY = p.y;
    if (p.y > maxY) maxY = p.y;
  }
  const w = Math.max(16, maxX - minX);
  const h = Math.max(16, maxY - minY);
  const leftToRight = last.x >= first.x;
  const leftY = leftToRight ? first.y : last.y;
  const rightY = leftToRight ? last.y : first.y;
  const rising = leftY >= rightY;
  const avgEndY = (first.y + last.y) * 0.5;

  if (preset === 'SMOOTH_FREE') {
    const chord = Math.max(1, Math.hypot(last.x - first.x, last.y - first.y));
    const ctrl = rdpSimplifyWeb(rawPoints, Math.max(4, chord * 0.025));
    if (ctrl.length < 3) return rawPoints;
    const out: StrokePoint[] = [];
    const segSteps = 12;
    for (let i = 0; i < ctrl.length - 1; i++) {
      const p0 = ctrl[Math.max(0, i - 1)];
      const p1 = ctrl[i];
      const p2 = ctrl[i + 1];
      const p3 = ctrl[Math.min(ctrl.length - 1, i + 2)];
      for (let s = 0; s < segSteps; s++) {
        const t = s / segSteps, t2 = t * t, t3 = t2 * t;
        const x = 0.5 * ((2 * p1.x) + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3);
        const y = 0.5 * ((2 * p1.y) + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3);
        out.push({ x, y, pressure: 0.65, width: baseWidth, timestampMs: 0 });
      }
    }
    const lp = ctrl[ctrl.length - 1];
    out.push({ x: lp.x, y: lp.y, pressure: 0.65, width: baseWidth, timestampMs: 0 });
    return out;
  }

  // True least-squares polynomial fitting for PARABOLA (deg 2), CUBIC (deg 3), QUARTIC (deg 4)
  if (preset === 'PARABOLA' || preset === 'CUBIC' || preset === 'QUARTIC') {
    const deg = preset === 'PARABOLA' ? 2 : preset === 'CUBIC' ? 3 : 4;
    const xs = rawPoints.map((p) => 2 * ((p.x - minX) / w) - 1);
    const ys = rawPoints.map((p) => (p.y - minY) / h);
    const coeffs = fitPolyLeastSquaresWeb(xs, ys, deg);
    if (coeffs) {
      const steps = 72;
      const result: StrokePoint[] = [];
      for (let i = 0; i <= steps; i++) {
        const u = i / steps;
        const t = 2 * u - 1;
        const yn = Math.max(-0.12, Math.min(1.12, evalPolyWeb(coeffs, t)));
        result.push({ x: minX + u * w, y: minY + yn * h, pressure: 0.65, width: baseWidth, timestampMs: 0 });
      }
      return leftToRight ? result : result.reverse();
    }
  }

  // Free-period, free-phase sinusoid least-squares fitting for SIN_COS (0.25 to 5 periods!)
  if (preset === 'SIN_COS') {
    const us = rawPoints.map((p) => (p.x - minX) / w);
    const ys = rawPoints.map((p) => (p.y - minY) / h);
    const fit = fitSinusoidFreePeriodWeb(us, ys);
    if (fit) {
      const periods = fit.omega / (2 * Math.PI);
      const steps = Math.max(72, Math.ceil(periods * 48));
      const result: StrokePoint[] = [];
      for (let i = 0; i <= steps; i++) {
        const u = i / steps;
        const yn = Math.max(-0.12, Math.min(1.12, fit.a * Math.sin(fit.omega * u) + fit.b * Math.cos(fit.omega * u) + fit.c));
        result.push({ x: minX + u * w, y: minY + yn * h, pressure: 0.65, width: baseWidth, timestampMs: 0 });
      }
      return leftToRight ? result : result.reverse();
    }
  }

  // Detect bow direction relative to chord (leftY -> rightY) for 4-quadrant reciprocal 1/x
  let bowSum = 0, bowCount = 0;
  for (const p of rawPoints) {
    const ux = (p.x - minX) / w;
    if (ux > 0.15 && ux < 0.85) {
      const chordY = leftY + (rightY - leftY) * ux;
      bowSum += p.y - chordY;
      bowCount++;
    }
  }
  const bowDown = bowCount > 0 ? bowSum / bowCount > 0 : mid.y > avgEndY;

  const steps = 72;
  const sinUpFirst = (leftToRight ? q1.y : q3.y) < leftY;
  const gaussPeakUp = mid.y < avgEndY;

  const result: StrokePoint[] = [];
  for (let i = 0; i <= steps; i++) {
    const u = i / steps;
    let yNorm = 0.5;
    switch (preset) {
      case 'PARABOLA': {
        const s = 2 * u - 1;
        yNorm = mid.y > avgEndY ? 1 - s * s : s * s;
        break;
      }
      case 'CUBIC': {
        const s = 2 * u - 1;
        const v = (s * s * s + 1) * 0.5;
        yNorm = rising ? 1 - v : v;
        break;
      }
      case 'QUARTIC': {
        const s = (2 * u - 1) * 1.52;
        const raw = s * s * s * s - 2 * s * s;
        const maxVal = Math.pow(1.52, 4) - 2 * Math.pow(1.52, 2);
        const norm = (raw + 1) / (maxVal + 1);
        yNorm = avgEndY < (q1.y + q3.y) * 0.5 ? 1 - norm : norm;
        break;
      }
      case 'SIN_COS': {
        const v = Math.sin(2 * Math.PI * u);
        yNorm = sinUpFirst ? 0.5 - 0.5 * v : 0.5 + 0.5 * v;
        break;
      }
      case 'TAN': {
        const maxA = 0.43 * Math.PI;
        const a = (u - 0.5) * 2 * maxA;
        const v = Math.tan(a) / Math.tan(maxA);
        yNorm = rising ? 0.5 - 0.5 * v : 0.5 + 0.5 * v;
        break;
      }
      case 'EXPONENTIAL': {
        const k = 3.2;
        const denom = Math.exp(k) - 1;
        const v = rising ? (Math.exp(k * u) - 1) / denom : (Math.exp(k * (1 - u)) - 1) / denom;
        yNorm = 1 - v;
        break;
      }
      case 'LOGARITHMIC': {
        const v = Math.log(1 + 24 * u) / Math.log(25);
        yNorm = rising ? 1 - v : v;
        break;
      }
      case 'RECIPROCAL': {
        // Supports all 4 quadrants: x > 0 (Q1, Q4) AND x < 0 (Q2, Q3)!
        const eps = 0.14;
        const fMax = 1 / eps;
        const fMin = 1 / (eps + 1);
        const hyp = (t: number) => (1 / (eps + t) - fMin) / (fMax - fMin);
        if (rising) {
          yNorm = bowDown ? 1 - hyp(1 - u) : hyp(u);
        } else {
          yNorm = bowDown ? 1 - hyp(u) : hyp(1 - u);
        }
        break;
      }
      case 'SQRT': {
        const v = Math.sqrt(u);
        yNorm = rising ? 1 - v : v;
        break;
      }
      case 'GAUSSIAN': {
        const s = (u - 0.5) * 5.2;
        const g = Math.exp(-0.5 * s * s);
        yNorm = gaussPeakUp ? 1 - g : g;
        break;
      }
    }
    const x = minX + u * w;
    const y = minY + Math.max(0, Math.min(1, yNorm)) * h;
    result.push({ x, y, pressure: 0.65, width: baseWidth, timestampMs: 0 });
  }
  return leftToRight ? result : result.reverse();
}

function finalizeWebShapeStroke(
  rawPoints: StrokePoint[],
  mode: ShapeToolMode,
  arrowMode: ShapeArrowMode,
  baseWidth: number,
  curvePreset: MathCurvePreset = 'PARABOLA'
): { points: StrokePoint[]; isClosed: boolean } {
  if (rawPoints.length < 2) return { points: rawPoints, isClosed: false };
  const start = rawPoints[0];
  const end = rawPoints[rawPoints.length - 1];
  if (mode === 'RECTANGLE') {
    return { points: buildWebDragRect(start.x, start.y, end.x, end.y, baseWidth), isClosed: true };
  }
  if (mode === 'ELLIPSE') {
    return { points: buildWebDragEllipse(start.x, start.y, end.x, end.y, baseWidth), isClosed: true };
  }
  if (mode === 'CURVE') {
    return { points: buildWebMathCurvePoints(rawPoints, curvePreset, baseWidth), isClosed: false };
  }
  if (arrowMode === 'NONE') {
    const rec = SharedEngine.recognizeShape(rawPoints, baseWidth, []);
    if (rec && rec.points.length >= 2) {
      return { points: rec.points, isClosed: !!rec.isClosed };
    }
  }
  const dx = end.x - start.x, dy = end.y - start.y;
  const chord = Math.max(1, Math.hypot(dx, dy));
  const lenSq = Math.max(1e-4, dx * dx + dy * dy);
  let maxDev = 0;
  let furthest = rawPoints[Math.floor(rawPoints.length / 2)];
  for (const pt of rawPoints) {
    const t = Math.max(0, Math.min(1, ((pt.x - start.x) * dx + (pt.y - start.y) * dy) / lenSq));
    const d = Math.hypot(pt.x - (start.x + t * dx), pt.y - (start.y + t * dy));
    if (d > maxDev) { maxDev = d; furthest = pt; }
  }
  const body: StrokePoint[] = [];
  if (maxDev / chord < 0.14) {
    const steps = 20;
    for (let i = 0; i <= steps; i++) {
      const t = i / steps;
      body.push({ x: start.x + dx * t, y: start.y + dy * t, pressure: 0.65, width: baseWidth, timestampMs: 0 });
    }
  } else {
    const ctrlX = 2 * furthest.x - 0.5 * (start.x + end.x);
    const ctrlY = 2 * furthest.y - 0.5 * (start.y + end.y);
    const steps = 32;
    for (let i = 0; i <= steps; i++) {
      const t = i / steps, omt = 1 - t;
      body.push({
        x: omt * omt * start.x + 2 * omt * t * ctrlX + t * t * end.x,
        y: omt * omt * start.y + 2 * omt * t * ctrlY + t * t * end.y,
        pressure: 0.65,
        width: baseWidth,
        timestampMs: 0,
      });
    }
  }
  const wingLen = Math.max(11, Math.min(26, baseWidth * 4.2));
  const finalPts: StrokePoint[] = [];
  if (arrowMode === 'BOTH' && body.length >= 4) {
    const sTip = body[0], sFrom = body[Math.min(3, body.length - 1)];
    finalPts.push(...webArrowWings(sTip.x, sTip.y, sFrom.x, sFrom.y, wingLen, baseWidth));
  }
  finalPts.push(...body);
  if ((arrowMode === 'END' || arrowMode === 'BOTH') && body.length >= 4) {
    const eTip = body[body.length - 1], eFrom = body[Math.max(0, body.length - 4)];
    finalPts.push(...webArrowWings(eTip.x, eTip.y, eFrom.x, eFrom.y, wingLen, baseWidth));
  }
  return { points: finalPts, isClosed: false };
}

interface NoteCanvasProps {
  page: PageData;
  pages?: PageData[];
  currentPageIndex?: number;
  pageScrollDirection?: 'VERTICAL' | 'HORIZONTAL' | 'SINGLE';
  onSelectPage?: (idx: number) => void;
  imageMap: Map<string, HTMLImageElement>;
  activeTool: ActiveTool;
  shapeToolMode?: ShapeToolMode;
  shapeArrowMode?: ShapeArrowMode;
  shapeCurvePreset?: MathCurvePreset;
  lassoMode: LassoMode;
  penSettings: PenSettings;
  highlighterSettings: HighlighterSettings;
  eraserMode: EraserMode;
  eraserRadiusPt: number;
  inputMode: InputMode;
  fingerRole: FingerRole;
  zoomLockEnabled: boolean;
  stabilizationConfig: StabilizationConfig;
  holdToSnapEnabled: boolean;
  holdToSnapDelayMs: number;
  scratchToEraseEnabled?: boolean;
  autoFillClosedShapes: boolean;
  writingGuideStyle: WritingGuideStyle;
  lassoSelection: LassoSelectionDto | null;
  zoomBoxTargetRect: RectBounds | null;
  rulerVisible: boolean;
  isDarkTheme: boolean;
  isReadOnlyMode: boolean;
  isEyedropperMode: boolean;
  fitTrigger: number;
  onStrokeCompleted: (stroke: Stroke) => void;
  onStrokeUpdated: (stroke: Stroke) => void;
  onScratchEraseStrokes: (bounds: RectBounds) => void;
  onEraseAt: (x: number, y: number, radiusPt: number, mode: EraserMode) => void;
  onEraseFinished: () => void;
  onLassoPolygonCompleted: (poly: { x: number; y: number }[]) => void;
  onLassoRectCompleted: (rect: RectBounds) => void;
  onSelectionMoved: (dx: number, dy: number) => void;
  onSelectionScaledXY?: (pivotX: number, pivotY: number, scaleX: number, scaleY: number, preserveStrokeWidth: boolean) => void;
  onSelectionRotated?: (pivotX: number, pivotY: number, angleDeg: number) => void;
  onSelectionCleared: () => void;
  onTextTap: (x: number, y: number, existing?: TextBoxItem, viewX?: number, viewY?: number) => void;
  onEmptyAreaLongPress?: (viewX: number, viewY: number, pageX: number, pageY: number) => void;
  onHyperlinkTap: (url: string) => void;
  onMaskTapeCreated: (rect: RectBounds) => void;
  onMaskTapeToggle: (id: string) => void;
  onMaskTapeDelete?: (id: string) => void;
  onZoomTargetMoved: (rect: RectBounds) => void;
  onEyedropperPicked: (argb: number) => void;
  onPdfRegionSelected?: (rect: RectBounds) => void;
  onStatusFeedback: (msg: string) => void;
  onZoomPercentChanged?: (pct: number) => void;
  onViewportTransformChanged?: (t: { panX: number; panY: number; scale: number }) => void;
  hiddenTextBoxId?: string | null;
  onSelectionViewRectChanged?: (rect: { left: number; top: number; right: number; bottom: number } | null) => void;
  onTwoFingerUndo?: () => void;
  onThreeFingerRedo?: () => void;
  hasThreeFingerSwipeAction?: boolean;
  onThreeFingerSwipeLeft?: () => void;
  onThreeFingerSwipeRight?: () => void;
}

export const NoteCanvas: React.FC<NoteCanvasProps> = (props) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const propsRef = useRef(props);
  propsRef.current = props;

  // Viewport transform state (in CSS px)
  const viewRef = useRef({
    scale: 1,
    panX: 20,
    panY: 20,
    fitScale: 1,
    initializedPageId: '',
  });

  // High-DPI PDF cache for current page
  const pdfCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const pdfRenderKeyRef = useRef('');

  // Offscreen cache of static page layer so live drawing runs at O(1) 120fps without re-rendering all strokes/PDF
  const staticLayerRef = useRef<{ canvas: HTMLCanvasElement; valid: boolean }>({
    canvas: document.createElement('canvas'),
    valid: false,
  });
  const rafPendingRef = useRef<number | null>(null);
  const lastSampleTsRef = useRef<number>(0);

  // Active gesture & palm rejection state
  const stateRef = useRef({
    stylusSeenRecently: false,
    lastStylusUpMs: 0,
    activeStylusId: -1,
    activePointers: new Map<number, { x: number; y: number; type: string }>(),
    pinchStartDist: 0,
    pinchStartScale: 1,
    pinchLastMidX: 0,
    pinchLastMidY: 0,
    isMultiTouch: false,
    multiTouchStartMs: 0,
    multiTouchMaxCount: 0,
    multiTouchMoved: 0,
    didPinchInMultiTouch: false,
    multiTouchStartMidX: 0,
    multiTouchStartMidY: 0,
    multiTouchStartPanX: 0,
    multiTouchStartPanY: 0,
    multiTouchStartScale: 1,
    lockedPanForThreeFinger: false,
    isSinglePanning: false,
    panStartX: 0,
    panStartY: 0,
    panMoved: false,
    panLastX: 0,
    panLastY: 0,
    panVelX: 0,
    panVelY: 0,
    lastPanTs: 0,
    momentumVx: 0,
    momentumVy: 0,
    momentumRafId: null as number | null,
    lastMomentumTs: 0,
    emptyLongPressTimer: null as number | null,
    emptyLongPressStart: { x: 0, y: 0 },
    emptyLongPressFired: false,

    // Drawing & Hold-to-Snap
    isDrawing: false,
    stabSessionId: -1,
    activeStroke: null as Stroke | null,
    snappedShape: null as RecognizedShapeDto | null,
    holdTimer: null as number | null,
    holdAnchorX: 0,
    holdAnchorY: 0,
    straightStartX: 0,
    straightStartY: 0,
    isSnappingRuler: false,

    // Post-snap vertex editing
    postSnapStroke: null as Stroke | null,
    postSnapKind: '' as string,
    postSnapVertices: [] as { x: number; y: number }[],
    draggingVertexIdx: -1,

    // Eraser
    isErasing: false,
    eraserX: 0,
    eraserY: 0,

    // Lasso
    isDraggingLassoPoly: false,
    lassoPoly: [] as { x: number; y: number }[],
    isDraggingLassoRect: false,
    lassoRectStart: { x: 0, y: 0 },
    lassoRectEnd: { x: 0, y: 0 },
    isMovingSelection: false,
    selMoveStart: { x: 0, y: 0 },
    selMoveOffset: { x: 0, y: 0 },
    alignmentGuides: [] as { isVertical: boolean; pos: number; start: number; end: number }[],
    selTransformMode: 'NONE' as 'NONE' | 'CORNER' | 'EDGE_L' | 'EDGE_R' | 'EDGE_T' | 'EDGE_B' | 'ROTATE',
    selPivot: { x: 0, y: 0 },
    selStartDist: 1,
    selStartAngle: 0,
    selPreviewScaleX: 1,
    selPreviewScaleY: 1,
    selPreviewAngle: 0,

    // Pen-mode PDF text gesture selection
    isPdfSelecting: false,
    pdfSelStart: { x: 0, y: 0 },
    pdfSelEnd: { x: 0, y: 0 },
    fingerHoldTimer: null as number | null,
    fingerHoldPos: { x: 0, y: 0 },

    // Mask Tape
    isDraggingTape: false,
    tapeStart: { x: 0, y: 0 },
    tapeEnd: { x: 0, y: 0 },

    // Laser
    isLaser: false,
    laserTrail: [] as { x: number; y: number; t: number }[],

    // Ruler (in page pt)
    rulerX: 280,
    rulerY: 220,
    rulerAngleDeg: 0,
    isDraggingRuler: false,
    isRotatingRuler: false,
    rulerLastX: 0,
    rulerLastY: 0,

    // Zoom target box drag
    isDraggingZoomTarget: false,
    isResizingZoomTarget: false,
    zoomDragLastX: 0,
    zoomDragLastY: 0,
  });

  const viewToPage = useCallback((cssX: number, cssY: number): [number, number] => {
    const v = viewRef.current;
    return [(cssX - v.panX) / v.scale, (cssY - v.panY) / v.scale];
  }, []);

  const fitPageToView = useCallback((lockWidthOnly = false) => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    const p = propsRef.current.page;
    const padX = lockWidthOnly ? 12 : 24;
    const padY = 24;
    const scaleX = (rect.width - padX * 2) / p.widthPt;
    const scaleY = (rect.height - padY * 2) / p.heightPt;
    const s = lockWidthOnly ? scaleX : Math.min(scaleX, scaleY);
    viewRef.current.scale = Math.max(0.25, Math.min(6, s));
    viewRef.current.fitScale = viewRef.current.scale;
    viewRef.current.panX = (rect.width - p.widthPt * viewRef.current.scale) * 0.5;
    viewRef.current.panY = lockWidthOnly
      ? 14
      : Math.max(14, (rect.height - p.heightPt * viewRef.current.scale) * 0.5);
    viewRef.current.initializedPageId = p.id;
    propsRef.current.onZoomPercentChanged?.(Math.round((viewRef.current.scale / viewRef.current.fitScale) * 100));
  }, []);

  const pdfDebounceRef = useRef<number | null>(null);

  const ensurePdfRendered = useCallback(() => {
    const p = propsRef.current.page;
    if (!p.pdfFileName || p.pdfPageIndex == null) {
      pdfCanvasRef.current = null;
      pdfRenderKeyRef.current = '';
      return;
    }
    const dpr = window.devicePixelRatio || 1;
    const targetScale = viewRef.current.scale * dpr;
    const bucket = Math.min(6.0, Math.max(1.5, Math.ceil(targetScale * 2) / 2));
    const key = `${p.pdfFileName}#${p.pdfPageIndex}@${bucket.toFixed(1)}`;
    if (pdfRenderKeyRef.current === key && pdfCanvasRef.current) return;

    const runRender = () => {
      const curP = propsRef.current.page;
      if (!curP.pdfFileName || curP.pdfPageIndex == null) return;
      pdfRenderKeyRef.current = key;
      renderPdfPageHiDpi(curP.pdfFileName, curP.pdfPageIndex, bucket).then((bmp) => {
        if (bmp && pdfRenderKeyRef.current === key) {
          pdfCanvasRef.current = bmp;
          staticLayerRef.current.valid = false;
          redraw();
        }
      });
    };

    if (pdfDebounceRef.current !== null) {
      window.clearTimeout(pdfDebounceRef.current);
      pdfDebounceRef.current = null;
    }
    if (!pdfCanvasRef.current) {
      // First load: render immediately
      runRender();
    } else {
      // Zoom change: debounce 120ms so pinch stays silky 60fps+, then sharpen immediately
      pdfDebounceRef.current = window.setTimeout(() => {
        pdfDebounceRef.current = null;
        runRender();
      }, 120);
    }
  }, []);

  const CONTINUOUS_GAP_PT = 24;

  const computeContinuousPageLayouts = useCallback(() => {
    const p = propsRef.current;
    const dir = p.pageScrollDirection || 'VERTICAL';
    const pages = p.pages;
    const activeIdx = p.currentPageIndex ?? 0;
    if (dir === 'SINGLE' || !pages || pages.length <= 1 || activeIdx < 0 || activeIdx >= pages.length) {
      return [{ index: activeIdx, pageData: p.page, dx: 0, dy: 0 }];
    }
    const active = p.page;
    const res: { index: number; pageData: PageData; dx: number; dy: number }[] = new Array(pages.length);
    res[activeIdx] = { index: activeIdx, pageData: active, dx: 0, dy: 0 };
    if (dir === 'VERTICAL') {
      let curY = 0;
      for (let i = activeIdx - 1; i >= 0; i--) {
        const pg = pages[i];
        curY -= CONTINUOUS_GAP_PT + pg.heightPt;
        res[i] = { index: i, pageData: pg, dx: (active.widthPt - pg.widthPt) * 0.5, dy: curY };
      }
      curY = active.heightPt;
      for (let i = activeIdx + 1; i < pages.length; i++) {
        const pg = pages[i];
        curY += CONTINUOUS_GAP_PT;
        res[i] = { index: i, pageData: pg, dx: (active.widthPt - pg.widthPt) * 0.5, dy: curY };
        curY += pg.heightPt;
      }
    } else {
      let curX = 0;
      for (let i = activeIdx - 1; i >= 0; i--) {
        const pg = pages[i];
        curX -= CONTINUOUS_GAP_PT + pg.widthPt;
        res[i] = { index: i, pageData: pg, dx: curX, dy: (active.heightPt - pg.heightPt) * 0.5 };
      }
      curX = active.widthPt;
      for (let i = activeIdx + 1; i < pages.length; i++) {
        const pg = pages[i];
        curX += CONTINUOUS_GAP_PT;
        res[i] = { index: i, pageData: pg, dx: curX, dy: (active.heightPt - pg.heightPt) * 0.5 };
        curX += pg.widthPt;
      }
    }
    return res;
  }, []);

  const switchToContinuousPage = useCallback((targetIdx: number, dx: number, dy: number) => {
    const p = propsRef.current;
    const pages = p.pages;
    if (!pages || targetIdx < 0 || targetIdx >= pages.length || targetIdx === (p.currentPageIndex ?? 0)) return;
    const v = viewRef.current;
    v.panX += dx * v.scale;
    v.panY += dy * v.scale;
    v.initializedPageId = pages[targetIdx].id;
    staticLayerRef.current.valid = false;
    p.onSelectPage?.(targetIdx);
  }, []);

  const checkContinuousScrollPageSwitch = useCallback(() => {
    const canvas = canvasRef.current;
    const p = propsRef.current;
    const dir = p.pageScrollDirection || 'VERTICAL';
    if (!canvas || dir === 'SINGLE' || !p.pages || p.pages.length <= 1) return;
    const rect = canvas.getBoundingClientRect();
    const v = viewRef.current;
    const cx = (rect.width * 0.5 - v.panX) / v.scale;
    const cy = (rect.height * 0.5 - v.panY) / v.scale;
    const halfGap = CONTINUOUS_GAP_PT * 0.5;
    const layouts = computeContinuousPageLayouts();
    const hit = layouts.find((item) =>
      dir === 'VERTICAL'
        ? cy >= item.dy - halfGap && cy <= item.dy + item.pageData.heightPt + halfGap
        : cx >= item.dx - halfGap && cx <= item.dx + item.pageData.widthPt + halfGap
    );
    if (hit && hit.index !== (p.currentPageIndex ?? 0)) {
      switchToContinuousPage(hit.index, hit.dx, hit.dy);
    }
  }, [computeContinuousPageLayouts, switchToContinuousPage]);

  const stopMomentumScroll = useCallback(() => {
    const st = stateRef.current;
    if (st.momentumRafId !== null) {
      cancelAnimationFrame(st.momentumRafId);
      st.momentumRafId = null;
    }
    st.momentumVx = 0;
    st.momentumVy = 0;
  }, []);

  /**
   * Preserves generous overscroll so edge-writing stays comfortable,
   * while guaranteeing the page (or continuous multi-page strip) can never completely leave the screen.
   */
  const clampPan = useCallback(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 20 || rect.height <= 20) return;
    const p = propsRef.current;
    const v = viewRef.current;
    const st = stateRef.current;
    const layouts = computeContinuousPageLayouts();
    let minPageX = 0;
    let minPageY = 0;
    let maxPageX = p.page.widthPt;
    let maxPageY = p.page.heightPt;
    if (layouts.length > 0) {
      minPageX = Math.min(...layouts.map((l) => l.dx));
      minPageY = Math.min(...layouts.map((l) => l.dy));
      maxPageX = Math.max(...layouts.map((l) => l.dx + l.pageData.widthPt));
      maxPageY = Math.max(...layouts.map((l) => l.dy + l.pageData.heightPt));
    }
    const contentW = (maxPageX - minPageX) * v.scale;
    const contentH = (maxPageY - minPageY) * v.scale;
    const minVisibleX = Math.min(120, Math.min(contentW, rect.width) * 0.25);
    const minVisibleY = Math.min(120, Math.min(contentH, rect.height) * 0.25);

    const minPanX = minVisibleX - maxPageX * v.scale;
    const maxPanX = rect.width - minVisibleX - minPageX * v.scale;
    const minPanY = minVisibleY - maxPageY * v.scale;
    const maxPanY = rect.height - minVisibleY - minPageY * v.scale;

    const clampedX = Math.max(minPanX, Math.min(maxPanX, v.panX));
    const clampedY = Math.max(minPanY, Math.min(maxPanY, v.panY));
    if (clampedX !== v.panX) {
      v.panX = clampedX;
      st.momentumVx = 0;
    }
    if (clampedY !== v.panY) {
      v.panY = clampedY;
      st.momentumVy = 0;
    }
  }, [computeContinuousPageLayouts]);

  const startMomentumScroll = useCallback(
    (vx: number, vy: number, redrawFn: () => void) => {
      const speed = Math.hypot(vx, vy);
      if (speed < 90) {
        stopMomentumScroll();
        return;
      }
      const maxSpeed = 4200;
      const sc = speed > maxSpeed ? maxSpeed / speed : 1;
      const st = stateRef.current;
      st.momentumVx = vx * sc;
      st.momentumVy = vy * sc;
      st.lastMomentumTs = performance.now();
      if (st.momentumRafId !== null) cancelAnimationFrame(st.momentumRafId);
      const tick = (now: number) => {
        const dt = Math.min(0.05, Math.max(0.001, (now - st.lastMomentumTs) / 1000));
        st.lastMomentumTs = now;
        const v = viewRef.current;
        const p = propsRef.current;
        if (!p.zoomLockEnabled) v.panX += st.momentumVx * dt;
        v.panY += st.momentumVy * dt;
        clampPan();
        const decay = Math.pow(0.92, dt * 60);
        st.momentumVx *= decay;
        st.momentumVy *= decay;
        checkContinuousScrollPageSwitch();
        redrawFn();
        if (Math.hypot(st.momentumVx, st.momentumVy) < 18) {
          stopMomentumScroll();
        } else {
          st.momentumRafId = requestAnimationFrame(tick);
        }
      };
      st.momentumRafId = requestAnimationFrame(tick);
    },
    [checkContinuousScrollPageSwitch, clampPan, stopMomentumScroll]
  );

  const redraw = useCallback((useStaticCache = false) => {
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
      staticLayerRef.current.valid = false;
    }
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const p = propsRef.current;
    const v = viewRef.current;
    const st = stateRef.current;
    const cache = staticLayerRef.current;

    if (!useStaticCache || !cache.valid || cache.canvas.width !== targetW || cache.canvas.height !== targetH) {
      if (cache.canvas.width !== targetW || cache.canvas.height !== targetH) {
        cache.canvas.width = targetW;
        cache.canvas.height = targetH;
      }
      const bctx = cache.canvas.getContext('2d');
      if (bctx) {
        bctx.save();
        bctx.scale(dpr, dpr);

        // Desk background
        bctx.fillStyle = p.isDarkTheme ? '#0f172a' : '#e2e8f0';
        bctx.fillRect(0, 0, rect.width, rect.height);

        // Page transform
        bctx.save();
        bctx.translate(v.panX, v.panY);
        bctx.scale(v.scale, v.scale);

        const layouts = computeContinuousPageLayouts();
        const dir = p.pageScrollDirection || 'VERTICAL';
        const curIdx = p.currentPageIndex ?? 0;
        const highlightSet = p.lassoSelection ? new Set(p.lassoSelection.strokeIds) : undefined;

        for (const item of layouts) {
          const pg = item.pageData;
          const sl = v.panX + item.dx * v.scale;
          const stY = v.panY + item.dy * v.scale;
          const sr = sl + pg.widthPt * v.scale;
          const sb = stY + pg.heightPt * v.scale;
          if (sr < -40 || sl > rect.width + 40 || sb < -40 || stY > rect.height + 40) continue;

          const isCurrent = item.index === curIdx || layouts.length === 1;
          bctx.save();
          bctx.translate(item.dx, item.dy);

          // Subtle page drop shadow
          bctx.save();
          bctx.shadowColor = 'rgba(15, 23, 42, 0.18)';
          bctx.shadowBlur = 16 / v.scale;
          bctx.shadowOffsetY = 4 / v.scale;
          bctx.fillStyle = '#ffffff';
          bctx.fillRect(0, 0, pg.widthPt, pg.heightPt);
          bctx.restore();

          renderPageVector(bctx, pg, {
            pdfCanvas: isCurrent ? pdfCanvasRef.current : null,
            imageMap: p.imageMap,
            guideStyle: isCurrent ? p.writingGuideStyle : 'NONE',
            includePaperBackground: true,
            includeMaskTapes: true,
            highlightStrokeIds: isCurrent ? highlightSet : undefined,
            hiddenTextBoxId: isCurrent ? p.hiddenTextBoxId : null,
          });

          if (!isCurrent && dir !== 'SINGLE') {
            bctx.fillStyle = '#64748b';
            bctx.font = `600 ${Math.max(9, Math.min(18, 11 / Math.max(0.5, v.scale)))}px sans-serif`;
            bctx.fillText(`P.${item.index + 1}`, 10, 16);
          }
          bctx.restore();
        }

        bctx.restore();
        bctx.restore();
        cache.valid = true;
      }
    }

    if (
      p.onViewportTransformChanged &&
      (Math.abs(v.panX - (v as unknown as { _lpX?: number })._lpX!) > 0.1 ||
        Math.abs(v.panY - (v as unknown as { _lpY?: number })._lpY!) > 0.1 ||
        Math.abs(v.scale - (v as unknown as { _lSc?: number })._lSc!) > 0.002 ||
        (v as unknown as { _lpX?: number })._lpX === undefined)
    ) {
      (v as unknown as { _lpX?: number })._lpX = v.panX;
      (v as unknown as { _lpY?: number })._lpY = v.panY;
      (v as unknown as { _lSc?: number })._lSc = v.scale;
      p.onViewportTransformChanged({ panX: v.panX, panY: v.panY, scale: v.scale });
    }

    // Blit cached static page in O(1)
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.drawImage(cache.canvas, 0, 0);

    // Draw live overlays on top
    ctx.save();
    ctx.scale(dpr, dpr);
    ctx.save();
    ctx.translate(v.panX, v.panY);
    ctx.scale(v.scale, v.scale);

    // Live active stroke
    if (st.activeStroke) {
      drawStroke(ctx, st.activeStroke, false);
    }

    // Post-snap shape vertex handles
    if (st.postSnapStroke && st.postSnapVertices.length > 0) {
      const rOuter = 8.5 / v.scale;
      const rInner = 5.2 / v.scale;
      for (const pt of st.postSnapVertices) {
        ctx.beginPath();
        ctx.arc(pt.x, pt.y, rOuter, 0, Math.PI * 2);
        ctx.fillStyle = '#ffffff';
        ctx.fill();
        ctx.lineWidth = 1.6 / v.scale;
        ctx.strokeStyle = '#2563eb';
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(pt.x, pt.y, rInner, 0, Math.PI * 2);
        ctx.fillStyle = '#2563eb';
        ctx.fill();
      }
    }

    // Eraser circle cursor
    if (st.isErasing) {
      const r = p.eraserRadiusPt / Math.max(0.5, v.scale);
      ctx.save();
      ctx.beginPath();
      ctx.arc(st.eraserX, st.eraserY, r, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(239, 68, 68, 0.14)';
      ctx.fill();
      ctx.lineWidth = 1.4 / v.scale;
      ctx.strokeStyle = '#ef4444';
      ctx.stroke();
      ctx.restore();
    }

    // Lasso polygon / rect
    if (st.isDraggingLassoPoly && st.lassoPoly.length > 1) {
      ctx.save();
      ctx.beginPath();
      ctx.moveTo(st.lassoPoly[0].x, st.lassoPoly[0].y);
      for (let i = 1; i < st.lassoPoly.length; i++) ctx.lineTo(st.lassoPoly[i].x, st.lassoPoly[i].y);
      ctx.strokeStyle = '#2563eb';
      ctx.lineWidth = 1.6 / v.scale;
      ctx.setLineDash([5 / v.scale, 4 / v.scale]);
      ctx.stroke();
      ctx.fillStyle = 'rgba(37, 99, 235, 0.08)';
      ctx.fill();
      ctx.restore();
    }
    if (st.isDraggingLassoRect) {
      const l = Math.min(st.lassoRectStart.x, st.lassoRectEnd.x);
      const t = Math.min(st.lassoRectStart.y, st.lassoRectEnd.y);
      const w = Math.abs(st.lassoRectEnd.x - st.lassoRectStart.x);
      const h = Math.abs(st.lassoRectEnd.y - st.lassoRectStart.y);
      ctx.save();
      ctx.strokeStyle = '#2563eb';
      ctx.fillStyle = 'rgba(37, 99, 235, 0.1)';
      ctx.lineWidth = 1.6 / v.scale;
      ctx.setLineDash([5 / v.scale, 4 / v.scale]);
      ctx.fillRect(l, t, w, h);
      ctx.strokeRect(l, t, w, h);
      ctx.restore();
    }

    // Active Lasso selection bounds + resize/rotate handles
    const selBounds = p.lassoSelection?.bounds || p.lassoSelection?.regionBounds;
    if (selBounds) {
      const ox = st.isMovingSelection ? st.selMoveOffset.x : 0;
      const oy = st.isMovingSelection ? st.selMoveOffset.y : 0;
      const l = selBounds.left + ox;
      const t = selBounds.top + oy;
      const r = selBounds.right + ox;
      const b = selBounds.bottom + oy;
      const cx = (l + r) * 0.5;
      const cy = (t + b) * 0.5;

      const vl = Math.round(l * v.scale + v.panX);
      const vt = Math.round(t * v.scale + v.panY);
      const vr = Math.round(r * v.scale + v.panX);
      const vb = Math.round(b * v.scale + v.panY);
      const key = `${vl},${vt},${vr},${vb}`;
      if ((st as unknown as { lastSelRectKey?: string }).lastSelRectKey !== key) {
        (st as unknown as { lastSelRectKey?: string }).lastSelRectKey = key;
        p.onSelectionViewRectChanged?.({ left: vl, top: vt, right: vr, bottom: vb });
      }

      if (st.alignmentGuides.length > 0) {
        ctx.save();
        ctx.strokeStyle = 'rgba(239, 68, 68, 0.92)';
        ctx.lineWidth = 1.3 / Math.max(0.25, v.scale);
        ctx.setLineDash([5 / Math.max(0.25, v.scale), 3 / Math.max(0.25, v.scale)]);
        ctx.beginPath();
        for (const g of st.alignmentGuides) {
          if (g.isVertical) {
            ctx.moveTo(g.pos, g.start);
            ctx.lineTo(g.pos, g.end);
          } else {
            ctx.moveTo(g.start, g.pos);
            ctx.lineTo(g.end, g.pos);
          }
        }
        ctx.stroke();
        ctx.restore();
      }

      ctx.save();
      if (st.selTransformMode === 'ROTATE') {
        ctx.translate(st.selPivot.x, st.selPivot.y);
        ctx.rotate((st.selPreviewAngle * Math.PI) / 180);
        ctx.translate(-st.selPivot.x, -st.selPivot.y);
      } else if (st.selTransformMode !== 'NONE') {
        ctx.translate(st.selPivot.x, st.selPivot.y);
        ctx.scale(st.selPreviewScaleX, st.selPreviewScaleY);
        ctx.translate(-st.selPivot.x, -st.selPivot.y);
      }

      ctx.strokeStyle = '#2563eb';
      ctx.lineWidth = 1.6 / v.scale;
      ctx.setLineDash([6 / v.scale, 4 / v.scale]);
      ctx.strokeRect(l, t, r - l, b - t);
      ctx.setLineDash([]);

      const hr = 6 / v.scale;
      const drawHandle = (hx: number, hy: number, fill = '#ffffff') => {
        ctx.beginPath();
        ctx.arc(hx, hy, hr, 0, Math.PI * 2);
        ctx.fillStyle = fill;
        ctx.fill();
        ctx.lineWidth = 1.6 / v.scale;
        ctx.strokeStyle = '#2563eb';
        ctx.stroke();
      };
      // 4 corners (aspect-preserving scale)
      drawHandle(l, t);
      drawHandle(r, t);
      drawHandle(l, b);
      drawHandle(r, b);

      // Edge handles (independent X/Y resize for rectangles / images)
      const isRectOnly =
        p.lassoSelection &&
        p.lassoSelection.textBoxIds.length === 0 &&
        p.lassoSelection.strokeIds.every((sid) => {
          const s = p.page.strokes.find((x) => x.id === sid);
          return s?.shapeLabel === '四角形';
        }) &&
        (p.lassoSelection.strokeIds.length > 0 || p.lassoSelection.imageIds.length > 0);
      if (isRectOnly) {
        drawHandle(cx, t, '#dbeafe');
        drawHandle(cx, b, '#dbeafe');
        drawHandle(l, cy, '#dbeafe');
        drawHandle(r, cy, '#dbeafe');
      }

      // Top rotate handle
      const rotY = t - 24 / v.scale;
      ctx.beginPath();
      ctx.moveTo(cx, t);
      ctx.lineTo(cx, rotY);
      ctx.stroke();
      drawHandle(cx, rotY, '#2563eb');
      ctx.restore();
    }

    // Pen-mode PDF text gesture selection overlay
    if (st.isPdfSelecting) {
      const l = Math.min(st.pdfSelStart.x, st.pdfSelEnd.x);
      const t = Math.min(st.pdfSelStart.y, st.pdfSelEnd.y);
      const w = Math.max(8, Math.abs(st.pdfSelEnd.x - st.pdfSelStart.x));
      const h = Math.max(16, Math.abs(st.pdfSelEnd.y - st.pdfSelStart.y));
      ctx.save();
      ctx.fillStyle = 'rgba(37, 99, 235, 0.22)';
      ctx.strokeStyle = '#2563eb';
      ctx.lineWidth = 1.5 / v.scale;
      ctx.fillRect(l, t, w, h);
      ctx.strokeRect(l, t, w, h);
      ctx.restore();
    }

    // Active Mask Tape drag preview
    if (st.isDraggingTape) {
      const l = Math.min(st.tapeStart.x, st.tapeEnd.x);
      const r = Math.max(st.tapeStart.x, st.tapeEnd.x);
      const midY = (st.tapeStart.y + st.tapeEnd.y) * 0.5;
      const h = Math.max(18, Math.abs(st.tapeEnd.y - st.tapeStart.y));
      ctx.save();
      ctx.fillStyle = 'rgba(249, 115, 22, 0.65)';
      ctx.fillRect(l, midY - h * 0.5, r - l, h);
      ctx.restore();
    }

    // Zoom Box Target Frame + bottom-right diagonal resize handle
    if (p.zoomBoxTargetRect) {
      const zr = p.zoomBoxTargetRect;
      ctx.save();
      ctx.strokeStyle = '#0284c7';
      ctx.fillStyle = 'rgba(2, 132, 199, 0.08)';
      ctx.lineWidth = 2 / v.scale;
      ctx.fillRect(zr.left, zr.top, zr.right - zr.left, zr.bottom - zr.top);
      ctx.strokeRect(zr.left, zr.top, zr.right - zr.left, zr.bottom - zr.top);

      const hr = Math.max(4, Math.min(14, 8 / Math.max(0.3, v.scale)));
      ctx.beginPath();
      ctx.arc(zr.right, zr.bottom, hr, 0, Math.PI * 2);
      ctx.fillStyle = '#0284c7';
      ctx.fill();
      ctx.strokeStyle = '#ffffff';
      ctx.lineWidth = 1.8 / v.scale;
      ctx.stroke();

      ctx.beginPath();
      ctx.arc(zr.right, zr.bottom, hr * 0.42, 0, Math.PI * 2);
      ctx.fillStyle = '#ffffff';
      ctx.fill();
      ctx.restore();
    }

    // Ruler overlay
    if (p.rulerVisible && !p.isReadOnlyMode) {
      ctx.save();
      ctx.translate(st.rulerX, st.rulerY);
      ctx.rotate((st.rulerAngleDeg * Math.PI) / 180);
      const halfL = 150;
      const halfT = 18;
      ctx.fillStyle = 'rgba(30, 41, 59, 0.78)';
      ctx.strokeStyle = '#94a3b8';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.roundRect(-halfL, -halfT, halfL * 2, halfT * 2, 4);
      ctx.fill();
      ctx.stroke();
      // Tick marks
      ctx.strokeStyle = '#e2e8f0';
      ctx.beginPath();
      for (let x = -halfL + 10; x <= halfL - 10; x += 10) {
        const len = x % 50 === 0 ? 10 : 5;
        ctx.moveTo(x, -halfT);
        ctx.lineTo(x, -halfT + len);
      }
      ctx.stroke();
      // Rotate knob on right
      ctx.fillStyle = '#38bdf8';
      ctx.beginPath();
      ctx.arc(halfL - 14, 2, 7, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // Laser pointer trail
    if (st.laserTrail.length > 1) {
      const now = performance.now();
      st.laserTrail = st.laserTrail.filter((pt) => now - pt.t < 900);
      if (st.laserTrail.length > 1) {
        ctx.save();
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        for (let i = 1; i < st.laserTrail.length; i++) {
          const age = (now - st.laserTrail[i].t) / 900;
          const a = Math.max(0, 1 - age);
          ctx.strokeStyle = `rgba(239, 68, 68, ${a})`;
          ctx.lineWidth = (5 * a + 1.5) / v.scale;
          ctx.beginPath();
          ctx.moveTo(st.laserTrail[i - 1].x, st.laserTrail[i - 1].y);
          ctx.lineTo(st.laserTrail[i].x, st.laserTrail[i].y);
          ctx.stroke();
        }
        ctx.restore();
        requestAnimationFrame(() => redraw(true));
      }
    }

    ctx.restore();
    ctx.restore();
  }, []);

  const scheduleLiveRedraw = useCallback(() => {
    if (rafPendingRef.current !== null) return;
    rafPendingRef.current = requestAnimationFrame(() => {
      rafPendingRef.current = null;
      redraw(true);
    });
  }, [redraw]);

  // Re-fit when page changes or fitTrigger increments or zoomLock toggles ON; also redraw when imageMap hydrates!
  useEffect(() => {
    const st = stateRef.current;
    if (st.postSnapStroke && !props.page.strokes.some((s) => s.id === st.postSnapStroke!.id)) {
      st.postSnapStroke = null;
      st.postSnapKind = '';
      st.postSnapVertices = [];
      st.draggingVertexIdx = -1;
    }
    if (viewRef.current.initializedPageId !== props.page.id) {
      fitPageToView(props.zoomLockEnabled);
    }
    staticLayerRef.current.valid = false;
    ensurePdfRendered();
    redraw();
  }, [props.page, props.pages, props.pageScrollDirection, props.imageMap, props.lassoSelection, props.zoomBoxTargetRect, props.rulerVisible, props.isDarkTheme, props.writingGuideStyle, props.hiddenTextBoxId, fitPageToView, ensurePdfRendered, redraw]);

  // Cleanup pending rAF and timers on unmount
  useEffect(() => {
    return () => {
      if (rafPendingRef.current !== null) {
        cancelAnimationFrame(rafPendingRef.current);
        rafPendingRef.current = null;
      }
      const st = stateRef.current;
      if (st.holdTimer !== null) {
        window.clearTimeout(st.holdTimer);
        st.holdTimer = null;
      }
      if (st.fingerHoldTimer !== null) {
        window.clearTimeout(st.fingerHoldTimer);
        st.fingerHoldTimer = null;
      }
      if (st.stabSessionId >= 0) {
        SharedEngine.cancelStabilizer(st.stabSessionId);
        st.stabSessionId = -1;
      }
    };
  }, []);

  useEffect(() => {
    if (props.fitTrigger > 0) {
      fitPageToView(props.zoomLockEnabled);
      ensurePdfRendered();
      redraw();
    }
  }, [props.fitTrigger, props.zoomLockEnabled, fitPageToView, ensurePdfRendered, redraw]);

  useEffect(() => {
    if (props.zoomLockEnabled) {
      fitPageToView(true);
      ensurePdfRendered();
      redraw();
    }
  }, [props.zoomLockEnabled, fitPageToView, ensurePdfRendered, redraw]);

  // Resize observer
  useEffect(() => {
    const el = canvasRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => {
      if (propsRef.current.zoomLockEnabled) fitPageToView(true);
      ensurePdfRendered();
      redraw();
    });
    ro.observe(el);
    return () => ro.disconnect();
  }, [fitPageToView, ensurePdfRendered, redraw]);

  const cancelActiveStroke = useCallback(() => {
    const st = stateRef.current;
    if (st.holdTimer !== null) {
      window.clearTimeout(st.holdTimer);
      st.holdTimer = null;
    }
    if (st.stabSessionId >= 0) {
      SharedEngine.cancelStabilizer(st.stabSessionId);
      st.stabSessionId = -1;
    }
    st.isDrawing = false;
    st.activeStroke = null;
    st.snappedShape = null;
    st.isErasing = false;
    st.isDraggingLassoPoly = false;
    st.isDraggingLassoRect = false;
    st.isDraggingTape = false;
    redraw();
  }, [redraw]);

  const triggerHoldSnap = useCallback(() => {
    const st = stateRef.current;
    const p = propsRef.current;
    if (!st.isDrawing || !st.activeStroke || st.snappedShape) return;

    // Stationary long-press on a PDF page enters pen-mode PDF text gesture annotation
    if (p.page.pdfFileName && p.activeTool === 'PEN') {
      let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
      for (const pt of st.activeStroke.points) {
        if (pt.x < minX) minX = pt.x;
        if (pt.y < minY) minY = pt.y;
        if (pt.x > maxX) maxX = pt.x;
        if (pt.y > maxY) maxY = pt.y;
      }
      if (st.activeStroke.points.length <= 4 || (maxX - minX < 12 && maxY - minY < 12)) {
        st.isDrawing = false;
        st.activeStroke = null;
        if (st.stabSessionId >= 0) {
          SharedEngine.cancelStabilizer(st.stabSessionId);
          st.stabSessionId = -1;
        }
        st.isPdfSelecting = true;
        st.pdfSelStart = { x: st.holdAnchorX, y: st.holdAnchorY };
        st.pdfSelEnd = { x: st.holdAnchorX, y: st.holdAnchorY };
        p.onStatusFeedback('PDFテキスト選択：ドラッグして離してください');
        redraw();
        return;
      }
    }

    const recognized = SharedEngine.recognizeShape(
      st.activeStroke.points,
      st.activeStroke.baseWidth,
      p.page.strokes
    );
    if (!recognized) return;
    st.snappedShape = recognized;
    const fillAlpha = p.autoFillClosedShapes && recognized.isClosed ? 0.22 : 0;
    st.activeStroke = {
      ...st.activeStroke,
      points: recognized.points,
      isShapeSnapped: true,
      shapeLabel: recognized.labelJa,
      fillAlpha,
    };
    p.onStatusFeedback(`${recognized.labelJa}に補正しました`);
    redraw();
  }, [redraw]);

  const handlePointerDown = useCallback(
    (e: React.PointerEvent<HTMLCanvasElement>) => {
      const canvas = canvasRef.current;
      if (!canvas) return;
      try {
        canvas.setPointerCapture(e.pointerId);
      } catch {
        // Safari may throw on multi-touch pointer capture
      }
      const rect = canvas.getBoundingClientRect();
      const cssX = e.clientX - rect.left;
      const cssY = e.clientY - rect.top;
      const p = propsRef.current;
      const st = stateRef.current;
      const v = viewRef.current;
      stopMomentumScroll();
      st.panVelX = 0;
      st.panVelY = 0;
      st.lastPanTs = performance.now();

      const isPen = e.pointerType === 'pen';
      const isTouch = e.pointerType === 'touch';

      // Enhanced Palm Rejection: ignore touch during/right after stylus, or unmistakable palm contact.
      // Note: iOS Safari often reports 45-60px width/height for normal finger touches, so do NOT reject <= 72px!
      if (isTouch) {
        if (st.activeStylusId >= 0) return; // Stylus is currently writing -> ignore palm completely!
        if (st.stylusSeenRecently && performance.now() - st.lastStylusUpMs < 320) return;
        const palmLimit = st.stylusSeenRecently ? 64 : 92;
        if (e.width > palmLimit || e.height > palmLimit) return;
      }

      if (isPen) {
        st.stylusSeenRecently = true;
        st.activeStylusId = e.pointerId;
        st.isMultiTouch = false;
        st.isSinglePanning = false;
      } else {
        st.activePointers.set(e.pointerId, { x: cssX, y: cssY, type: e.pointerType });
        if (st.activePointers.size >= 2) {
          cancelActiveStroke();
          st.isSinglePanning = false;
          const pts = Array.from(st.activePointers.values());
          const midX = (pts[0].x + pts[1].x) * 0.5;
          const midY = (pts[0].y + pts[1].y) * 0.5;
          const has3Swipe = p.hasThreeFingerSwipeAction !== false;
          if (!st.isMultiTouch) {
            st.isMultiTouch = true;
            st.multiTouchStartMs = performance.now();
            st.multiTouchMaxCount = st.activePointers.size;
            st.multiTouchMoved = 0;
            st.didPinchInMultiTouch = false;
            st.multiTouchStartMidX = midX;
            st.multiTouchStartMidY = midY;
            st.multiTouchStartPanX = v.panX;
            st.multiTouchStartPanY = v.panY;
            st.multiTouchStartScale = v.scale;
            st.lockedPanForThreeFinger = has3Swipe && st.activePointers.size >= 3;
          } else {
            st.multiTouchMaxCount = Math.max(st.multiTouchMaxCount, st.activePointers.size);
            if (has3Swipe && st.activePointers.size >= 3 && !st.lockedPanForThreeFinger) {
              st.lockedPanForThreeFinger = true;
              st.didPinchInMultiTouch = false;
              v.panX = st.multiTouchStartPanX;
              v.panY = st.multiTouchStartPanY;
              v.scale = st.multiTouchStartScale;
              st.multiTouchStartMidX = midX;
              st.multiTouchStartMidY = midY;
              st.panVelX = 0;
              st.panVelY = 0;
              redraw();
            }
          }
          st.pinchStartDist = Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y);
          st.pinchStartScale = v.scale;
          st.pinchLastMidX = midX;
          st.pinchLastMidY = midY;
          return;
        }
      }

      // Continuous mode: if clicking/writing on an adjacent page, seamlessly switch active page
      if ((p.pageScrollDirection || 'VERTICAL') !== 'SINGLE' && p.pages && p.pages.length > 1) {
        const [tpx, tpy] = viewToPage(cssX, cssY);
        if (tpx < 0 || tpx > p.page.widthPt || tpy < 0 || tpy > p.page.heightPt) {
          const layouts = computeContinuousPageLayouts();
          const hit = layouts.find(
            (item) =>
              item.index !== (p.currentPageIndex ?? 0) &&
              tpx >= item.dx &&
              tpx <= item.dx + item.pageData.widthPt &&
              tpy >= item.dy &&
              tpy <= item.dy + item.pageData.heightPt
          );
          if (hit) {
            switchToContinuousPage(hit.index, hit.dx, hit.dy);
          }
        }
      }

      // Eyedropper one-shot sampling
      if (p.isEyedropperMode) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const dpr = window.devicePixelRatio || 1;
          const pxData = ctx.getImageData(Math.round(cssX * dpr), Math.round(cssY * dpr), 1, 1).data;
          const argb = ((0xff << 24) | (pxData[0] << 16) | (pxData[1] << 8) | pxData[2]) | 0;
          p.onEyedropperPicked(argb);
        }
        return;
      }

      const [px, py] = viewToPage(cssX, cssY);

      // Read-only mode: tap mask tapes or hyperlinks, else pan
      if (p.isReadOnlyMode) {
        const hitTape = [...p.page.maskTapes].reverse().find(
          (t) => px >= t.x - 4 && px <= t.x + t.width + 4 && py >= t.y - 4 && py <= t.y + t.height + 4
        );
        if (hitTape) {
          p.onMaskTapeToggle(hitTape.id);
          return;
        }
        const hitLink = p.page.textBoxes.find(
          (tb) => tb.linkUrl && px >= tb.x - 6 && px <= tb.x + 180 && py >= tb.y - 6 && py <= tb.y + tb.fontSizePt * 2
        );
        if (hitLink?.linkUrl) {
          p.onHyperlinkTap(hitLink.linkUrl);
          return;
        }
        st.isSinglePanning = true;
        st.panLastX = cssX;
        st.panLastY = cssY;
        return;
      }

      // Palm rejection finger role separation
      const palmRejectActive =
        isTouch && (p.inputMode === 'STYLUS' || (p.inputMode === 'AUTO' && st.stylusSeenRecently));
      if (
        p.activeTool === 'HAND' ||
        (palmRejectActive && (p.fingerRole === 'SCROLL_ONLY' || p.fingerRole === 'SCROLL_AND_LONG_PRESS_TEXT'))
      ) {
        st.isSinglePanning = true;
        st.panStartX = cssX;
        st.panStartY = cssY;
        st.panMoved = false;
        st.panLastX = cssX;
        st.panLastY = cssY;
        if (st.emptyLongPressTimer !== null) window.clearTimeout(st.emptyLongPressTimer);
        st.emptyLongPressFired = false;
        st.emptyLongPressStart = { x: cssX, y: cssY };
        const hitAny =
          p.page.textBoxes.some((tb) => px >= tb.x - 8 && px <= tb.x + 200 && py >= tb.y - 8 && py <= tb.y + tb.fontSizePt * 2.5) ||
          p.page.images.some((im) => px >= im.x && px <= im.x + im.width && py >= im.y && py <= im.y + im.height) ||
          p.page.maskTapes.some((mt) => px >= mt.x && px <= mt.x + mt.width && py >= mt.y && py <= mt.y + mt.height);
        if (!hitAny && p.onEmptyAreaLongPress) {
          st.emptyLongPressTimer = window.setTimeout(() => {
            st.emptyLongPressTimer = null;
            if (!st.panMoved && !st.isMultiTouch) {
              st.emptyLongPressFired = true;
              st.isSinglePanning = false;
              propsRef.current.onEmptyAreaLongPress?.(cssX, cssY, px, py);
            }
          }, 500);
        }
        return;
      }

      // Allow directly dragging a selected TextBox from ANY tool (without switching to Lasso!)
      if (
        p.lassoSelection &&
        p.lassoSelection.textBoxIds.length === 1 &&
        p.lassoSelection.strokeIds.length === 0 &&
        p.lassoSelection.imageIds.length === 0 &&
        p.activeTool !== 'LASSO'
      ) {
        const sb = p.lassoSelection.bounds;
        if (sb && px >= sb.left - 8 && px <= sb.right + 8 && py >= sb.top - 8 && py <= sb.bottom + 8) {
          st.isMovingSelection = true;
          st.selMoveStart = { x: px, y: py };
          st.selMoveOffset = { x: 0, y: 0 };
          redraw();
          return;
        } else if (p.activeTool !== 'TEXT') {
          p.onSelectionCleared();
        }
      }

      // Check post-snap vertex handles first
      if (st.postSnapStroke && st.postSnapVertices.length > 0) {
        const hitR = Math.max(10, Math.min(34, 22 / v.scale));
        const idx = st.postSnapVertices.findIndex((vt) => Math.hypot(px - vt.x, py - vt.y) <= hitR);
        if (idx >= 0) {
          st.draggingVertexIdx = idx;
          return;
        } else {
          st.postSnapStroke = null;
          st.postSnapKind = '';
          st.postSnapVertices = [];
          redraw();
        }
      }

      // Finger dedicated Lasso role
      if (palmRejectActive && p.fingerRole === 'LASSO_SELECT') {
        p.onSelectionCleared();
        st.isDraggingLassoPoly = true;
        st.lassoPoly = [{ x: px, y: py }];
        redraw();
        return;
      }

      // Ruler interaction
      if (p.rulerVisible) {
        const rad = (-st.rulerAngleDeg * Math.PI) / 180;
        const dx = px - st.rulerX;
        const dy = py - st.rulerY;
        const lx = dx * Math.cos(rad) - dy * Math.sin(rad);
        const ly = dx * Math.sin(rad) + dy * Math.cos(rad);
        if (Math.hypot(lx - 136, ly - 2) <= 22 / v.scale) {
          st.isRotatingRuler = true;
          return;
        }
        if (Math.abs(lx) <= 150 && ly >= -13 && ly <= 18) {
          st.isDraggingRuler = true;
          st.rulerLastX = px;
          st.rulerLastY = py;
          return;
        }
      }

      // Zoom Box Target Frame bottom-right diagonal resize or drag
      if (p.zoomBoxTargetRect) {
        const zr = p.zoomBoxTargetRect;
        const brHitR = Math.max(12, Math.min(28, 20 / Math.max(0.3, v.scale)));
        if (Math.hypot(px - zr.right, py - zr.bottom) <= brHitR) {
          st.isResizingZoomTarget = true;
          st.zoomDragLastX = px;
          st.zoomDragLastY = py;
          return;
        }
        if (px >= zr.left && px <= zr.right && py >= zr.top && py <= zr.bottom) {
          st.isDraggingZoomTarget = true;
          st.zoomDragLastX = px;
          st.zoomDragLastY = py;
          return;
        }
      }

      // Tool dispatch
      if (p.activeTool === 'PEN' || p.activeTool === 'HIGHLIGHTER' || p.activeTool === 'SHAPE') {
        st.isDrawing = true;
        st.snappedShape = null;
        const isHl = p.activeTool === 'HIGHLIGHTER';
        const isShape = p.activeTool === 'SHAPE';
        const penType = isHl ? 'HIGHLIGHTER' : isShape ? 'BALLPOINT' : p.penSettings.penType;
        const colorArgb = isHl ? p.highlighterSettings.colorArgb : p.penSettings.colorArgb;
        const width = isHl ? p.highlighterSettings.widthPt : p.penSettings.widthPt;
        const alpha = isHl ? p.highlighterSettings.alpha : isShape ? 1.0 : p.penSettings.alpha;
        const lineStyle = isHl ? 'SOLID' : p.penSettings.lineStyle;

        // Ruler edge snap check
        let startX = px;
        let startY = py;
        st.isSnappingRuler = false;
        if (p.rulerVisible) {
          const rad = (-st.rulerAngleDeg * Math.PI) / 180;
          const dx = px - st.rulerX;
          const dy = py - st.rulerY;
          const lx = dx * Math.cos(rad) - dy * Math.sin(rad);
          const ly = dx * Math.sin(rad) + dy * Math.cos(rad);
          if (Math.abs(lx) <= 160 && Math.abs(ly - -18) <= 16) {
            st.isSnappingRuler = true;
            const fwd = (st.rulerAngleDeg * Math.PI) / 180;
            const sy = -18 - width * 0.5;
            startX = st.rulerX + lx * Math.cos(fwd) - sy * Math.sin(fwd);
            startY = st.rulerY + lx * Math.sin(fwd) + sy * Math.cos(fwd);
          }
        }

        st.straightStartX = startX;
        st.straightStartY = startY;
        st.holdAnchorX = startX;
        st.holdAnchorY = startY;

        const isPrecisionPointer = (isPen || e.pointerType === 'mouse') && p.inputMode !== 'FINGER';
        st.stabSessionId = SharedEngine.startStabilizer(
          p.stabilizationConfig,
          penType,
          width,
          isPrecisionPointer
        );
        const pressure = e.pressure > 0 ? e.pressure : 0.5;
        const downTs = Math.round(performance.now());
        lastSampleTsRef.current = downTs;
        const pts = SharedEngine.addStabilizerPoint(
          st.stabSessionId,
          startX,
          startY,
          pressure,
          downTs
        );
        st.activeStroke = {
          id: uid(),
          penType,
          colorArgb,
          baseWidth: width,
          alpha,
          points: pts,
          lineStyle,
          fillAlpha: 0,
        };
        if (p.holdToSnapEnabled || p.page.pdfFileName) {
          if (st.holdTimer !== null) window.clearTimeout(st.holdTimer);
          st.holdTimer = window.setTimeout(triggerHoldSnap, p.holdToSnapDelayMs || 450);
        }
        redraw(true);
      } else if (p.activeTool === 'ERASER') {
        st.isErasing = true;
        st.eraserX = px;
        st.eraserY = py;
        p.onEraseAt(px, py, p.eraserRadiusPt / Math.max(0.5, v.scale), p.eraserMode);
        redraw();
      } else if (p.activeTool === 'LASSO') {
        const sb = p.lassoSelection?.bounds;
        const hitR = Math.max(10, 18 / v.scale);
        let handled = false;
        if (sb) {
          const cx = (sb.left + sb.right) * 0.5;
          const cy = (sb.top + sb.bottom) * 0.5;
          const rotY = sb.top - 24 / v.scale;
          if (Math.hypot(px - cx, py - rotY) <= hitR) {
            st.selTransformMode = 'ROTATE';
            st.selPivot = { x: cx, y: cy };
            st.selStartAngle = (Math.atan2(py - cy, px - cx) * 180) / Math.PI;
            st.selPreviewAngle = 0;
            handled = true;
          } else {
            const corners: [number, number, number, number][] = [
              [sb.left, sb.top, sb.right, sb.bottom],
              [sb.right, sb.top, sb.left, sb.bottom],
              [sb.left, sb.bottom, sb.right, sb.top],
              [sb.right, sb.bottom, sb.left, sb.top],
            ];
            for (const [hx, hy, pivX, pivY] of corners) {
              if (Math.hypot(px - hx, py - hy) <= hitR) {
                st.selTransformMode = 'CORNER';
                st.selPivot = { x: pivX, y: pivY };
                st.selStartDist = Math.max(8, Math.hypot(hx - pivX, hy - pivY));
                st.selPreviewScaleX = 1;
                st.selPreviewScaleY = 1;
                handled = true;
                break;
              }
            }
          }
          if (!handled) {
            const isRectOnly =
              p.lassoSelection &&
              p.lassoSelection.textBoxIds.length === 0 &&
              p.lassoSelection.strokeIds.every((sid) => {
                const s = p.page.strokes.find((x) => x.id === sid);
                return s?.shapeLabel === '四角形';
              }) &&
              (p.lassoSelection.strokeIds.length > 0 || p.lassoSelection.imageIds.length > 0);
            if (isRectOnly) {
              if (Math.hypot(px - cx, py - sb.top) <= hitR) {
                st.selTransformMode = 'EDGE_T';
                st.selPivot = { x: cx, y: sb.bottom };
                st.selStartDist = Math.max(8, sb.bottom - sb.top);
                handled = true;
              } else if (Math.hypot(px - cx, py - sb.bottom) <= hitR) {
                st.selTransformMode = 'EDGE_B';
                st.selPivot = { x: cx, y: sb.top };
                st.selStartDist = Math.max(8, sb.bottom - sb.top);
                handled = true;
              } else if (Math.hypot(px - sb.left, py - cy) <= hitR) {
                st.selTransformMode = 'EDGE_L';
                st.selPivot = { x: sb.right, y: cy };
                st.selStartDist = Math.max(8, sb.right - sb.left);
                handled = true;
              } else if (Math.hypot(px - sb.right, py - cy) <= hitR) {
                st.selTransformMode = 'EDGE_R';
                st.selPivot = { x: sb.left, y: cy };
                st.selStartDist = Math.max(8, sb.right - sb.left);
                handled = true;
              }
              if (handled) {
                st.selPreviewScaleX = 1;
                st.selPreviewScaleY = 1;
              }
            }
          }
          if (!handled && px >= sb.left && px <= sb.right && py >= sb.top && py <= sb.bottom) {
            st.isMovingSelection = true;
            st.selMoveStart = { x: px, y: py };
            st.selMoveOffset = { x: 0, y: 0 };
            handled = true;
          }
        }
        if (!handled) {
          p.onSelectionCleared();
          if (st.emptyLongPressTimer !== null) window.clearTimeout(st.emptyLongPressTimer);
          st.emptyLongPressFired = false;
          st.emptyLongPressStart = { x: cssX, y: cssY };
          const hitAny =
            p.page.textBoxes.some((tb) => px >= tb.x - 8 && px <= tb.x + 200 && py >= tb.y - 8 && py <= tb.y + tb.fontSizePt * 2.5) ||
            p.page.images.some((im) => px >= im.x && px <= im.x + im.width && py >= im.y && py <= im.y + im.height) ||
            p.page.maskTapes.some((mt) => px >= mt.x && px <= mt.x + mt.width && py >= mt.y && py <= mt.y + mt.height);
          if (!hitAny && p.onEmptyAreaLongPress) {
            st.emptyLongPressTimer = window.setTimeout(() => {
              st.emptyLongPressTimer = null;
              if (!st.isMultiTouch) {
                st.emptyLongPressFired = true;
                st.isDraggingLassoPoly = false;
                st.isDraggingLassoRect = false;
                st.lassoPoly = [];
                propsRef.current.onEmptyAreaLongPress?.(cssX, cssY, px, py);
                redraw();
              }
            }, 500);
          }
          if (p.lassoMode === 'RECTANGLE') {
            st.isDraggingLassoRect = true;
            st.lassoRectStart = { x: px, y: py };
            st.lassoRectEnd = { x: px, y: py };
          } else {
            st.isDraggingLassoPoly = true;
            st.lassoPoly = [{ x: px, y: py }];
          }
        }
        redraw();
      } else if (p.activeTool === 'TEXT') {
        const hitTb = [...p.page.textBoxes].reverse().find((tb) => {
          const lines = tb.text.split('\n');
          const boxW = Math.max(tb.maxWidthPt ?? 220, tb.isVertical ? lines.length * tb.fontSizePt * 1.35 + 16 : 160);
          const boxH = tb.isVertical
            ? Math.max(60, Math.max(...lines.map((l) => l.length), 1) * tb.fontSizePt * 1.15 + 16)
            : Math.max(tb.fontSizePt * 2.5, lines.length * tb.fontSizePt * 1.45 + 12);
          return px >= tb.x - 10 && px <= tb.x + boxW + 10 && py >= tb.y - 10 && py <= tb.y + boxH + 10;
        });
        p.onTextTap(px, py, hitTb, cssX, cssY);
      } else if (p.activeTool === 'TAPE') {
        const hitTape = [...p.page.maskTapes].reverse().find(
          (t) => px >= t.x - 4 && px <= t.x + t.width + 4 && py >= t.y - 4 && py <= t.y + t.height + 4
        );
        if (hitTape) {
          p.onMaskTapeToggle(hitTape.id);
        } else {
          st.isDraggingTape = true;
          st.tapeStart = { x: px, y: py };
          st.tapeEnd = { x: px, y: py };
        }
        redraw();
      } else if (p.activeTool === 'LASER') {
        st.isLaser = true;
        st.laserTrail.push({ x: px, y: py, t: performance.now() });
        redraw();
      }
    },
    [viewToPage, cancelActiveStroke, redraw]
  );

  const handlePointerMove = useCallback(
    (e: React.PointerEvent<HTMLCanvasElement>) => {
      const canvas = canvasRef.current;
      if (!canvas) return;
      const rect = canvas.getBoundingClientRect();
      const cssX = e.clientX - rect.left;
      const cssY = e.clientY - rect.top;
      const p = propsRef.current;
      const st = stateRef.current;
      const v = viewRef.current;

      if (e.pointerType === 'touch' && st.activeStylusId >= 0) return;

      if (st.activePointers.has(e.pointerId)) {
        st.activePointers.set(e.pointerId, { x: cssX, y: cssY, type: e.pointerType });
      }

      if (st.emptyLongPressTimer !== null && Math.hypot(cssX - st.emptyLongPressStart.x, cssY - st.emptyLongPressStart.y) > 10) {
        window.clearTimeout(st.emptyLongPressTimer);
        st.emptyLongPressTimer = null;
      }

      if (st.isMultiTouch && st.activePointers.size >= 2) {
        const pts = Array.from(st.activePointers.values());
        const dist = Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y);
        const midX = (pts[0].x + pts[1].x) * 0.5;
        const midY = (pts[0].y + pts[1].y) * 0.5;
        const dx = midX - st.pinchLastMidX;
        const dy = midY - st.pinchLastMidY;
        const nowTs = performance.now();
        const dtSec = Math.max(0.004, (nowTs - st.lastPanTs) / 1000);
        st.panVelX = st.panVelX * 0.4 + (dx / dtSec) * 0.6;
        st.panVelY = st.panVelY * 0.4 + (dy / dtSec) * 0.6;
        st.lastPanTs = nowTs;
        st.multiTouchMoved += Math.hypot(dx, dy);

        if (!st.lockedPanForThreeFinger) {
          if (!p.zoomLockEnabled && st.pinchStartDist > 10) {
            const pinchRatio = dist / st.pinchStartDist;
            if (Math.abs(pinchRatio - 1) > 0.03) {
              st.didPinchInMultiTouch = true;
            }
            const maxScale = Math.max(v.fitScale * 6.0, 12.0);
            const newScale = Math.max(0.35, Math.min(maxScale, st.pinchStartScale * pinchRatio));
            const ratio = newScale / v.scale;
            v.panX = midX - (midX - v.panX) * ratio + dx;
            v.panY = midY - (midY - v.panY) * ratio + dy;
            v.scale = newScale;
            p.onZoomPercentChanged?.(Math.round((v.scale / v.fitScale) * 100));
          } else {
            v.panY += dy;
          }
          clampPan();
          checkContinuousScrollPageSwitch();
          ensurePdfRendered();
          redraw();
        }
        st.pinchLastMidX = midX;
        st.pinchLastMidY = midY;
        return;
      }

      if (st.isSinglePanning) {
        if (Math.hypot(cssX - st.panStartX, cssY - st.panStartY) > 8) {
          st.panMoved = true;
        }
        if (st.panMoved) {
          const dx = cssX - st.panLastX;
          const dy = cssY - st.panLastY;
          const nowTs = performance.now();
          const dtSec = Math.max(0.004, (nowTs - st.lastPanTs) / 1000);
          st.panVelX = st.panVelX * 0.4 + (dx / dtSec) * 0.6;
          st.panVelY = st.panVelY * 0.4 + (dy / dtSec) * 0.6;
          st.lastPanTs = nowTs;
          if (!p.zoomLockEnabled) v.panX += dx;
          v.panY += dy;
          clampPan();
          st.panLastX = cssX;
          st.panLastY = cssY;
          checkContinuousScrollPageSwitch();
          redraw();
        }
        return;
      }

      const [px, py] = viewToPage(cssX, cssY);

      if (st.draggingVertexIdx >= 0 && st.postSnapStroke && st.postSnapKind) {
        const rebuilt = SharedEngine.rebuildShapeFromVertexDrag(
          st.postSnapKind,
          st.postSnapVertices,
          st.draggingVertexIdx,
          px,
          py,
          st.postSnapStroke.baseWidth
        );
        if (rebuilt && rebuilt.points.length >= 2) {
          st.postSnapVertices = rebuilt.vertices;
          st.postSnapStroke = { ...st.postSnapStroke, points: rebuilt.points };
          p.onStrokeUpdated(st.postSnapStroke);
          redraw();
        }
        return;
      }

      if (st.isRotatingRuler) {
        let deg = (Math.atan2(py - st.rulerY, px - st.rulerX) * 180) / Math.PI;
        const near15 = Math.round(deg / 15) * 15;
        if (Math.abs(deg - near15) <= 3.5) deg = near15;
        st.rulerAngleDeg = deg;
        redraw();
        return;
      }
      if (st.isDraggingRuler) {
        st.rulerX += px - st.rulerLastX;
        st.rulerY += py - st.rulerLastY;
        st.rulerLastX = px;
        st.rulerLastY = py;
        redraw();
        return;
      }
      if (st.isResizingZoomTarget && p.zoomBoxTargetRect) {
        const zr = p.zoomBoxTargetRect;
        const newRight = Math.max(zr.left + 32, Math.min(p.page.widthPt, px));
        const newBottom = Math.max(zr.top + 24, Math.min(p.page.heightPt, py));
        p.onZoomTargetMoved({ left: zr.left, top: zr.top, right: newRight, bottom: newBottom });
        return;
      }
      if (st.isDraggingZoomTarget && p.zoomBoxTargetRect) {
        const zr = p.zoomBoxTargetRect;
        const dx = px - st.zoomDragLastX;
        const dy = py - st.zoomDragLastY;
        st.zoomDragLastX = px;
        st.zoomDragLastY = py;
        const w = zr.right - zr.left;
        const h = zr.bottom - zr.top;
        const nl = Math.max(0, Math.min(p.page.widthPt - w, zr.left + dx));
        const nt = Math.max(0, Math.min(p.page.heightPt - h, zr.top + dy));
        p.onZoomTargetMoved({ left: nl, top: nt, right: nl + w, bottom: nt + h });
        return;
      }

      if (st.isDrawing && st.activeStroke) {
        // Ruler edge snapping
        if (st.isSnappingRuler && p.rulerVisible) {
          const rad = (-st.rulerAngleDeg * Math.PI) / 180;
          const lx = (px - st.rulerX) * Math.cos(rad) - (py - st.rulerY) * Math.sin(rad);
          const fwd = (st.rulerAngleDeg * Math.PI) / 180;
          const sy = -18 - st.activeStroke.baseWidth * 0.5;
          const ex = st.rulerX + lx * Math.cos(fwd) - sy * Math.sin(fwd);
          const ey = st.rulerY + lx * Math.sin(fwd) + sy * Math.cos(fwd);
          st.activeStroke = {
            ...st.activeStroke,
            points: SharedEngine.generateLinePoints(
              st.straightStartX,
              st.straightStartY,
              ex,
              ey,
              st.activeStroke.baseWidth
            ),
            isShapeSnapped: true,
          };
          redraw();
          return;
        }

        // Dedicated Shape Tool: live drag preview for Rectangle and Ellipse modes
        if (p.activeTool === 'SHAPE' && (p.shapeToolMode === 'RECTANGLE' || p.shapeToolMode === 'ELLIPSE')) {
          const pts =
            p.shapeToolMode === 'RECTANGLE'
              ? buildWebDragRect(st.straightStartX, st.straightStartY, px, py, st.activeStroke.baseWidth)
              : buildWebDragEllipse(st.straightStartX, st.straightStartY, px, py, st.activeStroke.baseWidth);
          st.activeStroke = {
            ...st.activeStroke,
            points: pts,
            isShapeSnapped: true,
            fillAlpha: p.autoFillClosedShapes ? 0.22 : 0,
          };
          redraw();
          return;
        }

        // Highlighter straight-line lock
        if (p.activeTool === 'HIGHLIGHTER' && p.highlighterSettings.straightLineMode) {
          const dx = px - st.straightStartX;
          const dy = py - st.straightStartY;
          const dist = Math.hypot(dx, dy);
          let ex = px;
          let ey = py;
          if (dist > 6) {
            const deg = (Math.atan2(dy, dx) * 180) / Math.PI;
            const near45 = Math.round(deg / 45) * 45;
            if (Math.abs(deg - near45) <= 8) {
              const rad = (near45 * Math.PI) / 180;
              ex = st.straightStartX + dist * Math.cos(rad);
              ey = st.straightStartY + dist * Math.sin(rad);
            }
          }
          st.activeStroke = {
            ...st.activeStroke,
            points: SharedEngine.generateLinePoints(
              st.straightStartX,
              st.straightStartY,
              ex,
              ey,
              st.activeStroke.baseWidth
            ),
            isShapeSnapped: true,
          };
          redraw();
          return;
        }

        // Live endpoint drag after shape snap
        if (st.snappedShape) {
          const adjusted = SharedEngine.adjustSnappedShape(
            st.snappedShape,
            px,
            py,
            p.page.strokes,
            st.activeStroke.baseWidth
          );
          if (adjusted) {
            st.snappedShape = adjusted;
            st.activeStroke = {
              ...st.activeStroke,
              points: adjusted.points,
              isShapeSnapped: true,
              shapeLabel: adjusted.labelJa,
            };
            redraw();
          }
          return;
        }

        // Feed high-frequency coalesced events with monotonic performance.now() timestamps
        const nativeEvt = e.nativeEvent as PointerEvent;
        const coalesced = typeof nativeEvt.getCoalescedEvents === 'function' ? nativeEvt.getCoalescedEvents() : [nativeEvt];
        const samples = coalesced.length > 0 ? coalesced : [nativeEvt];
        const nowMs = Math.round(performance.now());
        const prevTs = lastSampleTsRef.current || nowMs - 4;
        const span = Math.max(samples.length, nowMs - prevTs);
        let latestPts = st.activeStroke.points;
        for (let i = 0; i < samples.length; i++) {
          const s = samples[i];
          const [sx, sy] = viewToPage(s.clientX - rect.left, s.clientY - rect.top);
          const pr = s.pressure > 0 ? s.pressure : 0.5;
          const sampleTs = Math.round(prevTs + (span * (i + 1)) / samples.length);
          latestPts = SharedEngine.addStabilizerPoint(st.stabSessionId, sx, sy, pr, sampleTs);
        }
        lastSampleTsRef.current = Math.max(nowMs, prevTs + samples.length);
        st.activeStroke = { ...st.activeStroke, points: latestPts };

        if (p.holdToSnapEnabled) {
          if (Math.hypot(px - st.holdAnchorX, py - st.holdAnchorY) > 4.5) {
            st.holdAnchorX = px;
            st.holdAnchorY = py;
            if (st.holdTimer !== null) window.clearTimeout(st.holdTimer);
            st.holdTimer = window.setTimeout(triggerHoldSnap, p.holdToSnapDelayMs || 450);
          }
        }
        scheduleLiveRedraw();
      } else if (st.isPdfSelecting) {
        st.pdfSelEnd = { x: px, y: py };
        redraw();
      } else if (st.selTransformMode !== 'NONE') {
        if (st.selTransformMode === 'ROTATE') {
          const curAngle = (Math.atan2(py - st.selPivot.y, px - st.selPivot.x) * 180) / Math.PI;
          st.selPreviewAngle = curAngle - st.selStartAngle;
        } else if (st.selTransformMode === 'CORNER') {
          const d = Math.max(8, Math.hypot(px - st.selPivot.x, py - st.selPivot.y));
          const s = Math.max(0.2, Math.min(5, d / st.selStartDist));
          st.selPreviewScaleX = s;
          st.selPreviewScaleY = s;
        } else if (st.selTransformMode === 'EDGE_L' || st.selTransformMode === 'EDGE_R') {
          const d = Math.max(8, Math.abs(px - st.selPivot.x));
          st.selPreviewScaleX = Math.max(0.2, Math.min(5, d / st.selStartDist));
          st.selPreviewScaleY = 1;
        } else if (st.selTransformMode === 'EDGE_T' || st.selTransformMode === 'EDGE_B') {
          const d = Math.max(8, Math.abs(py - st.selPivot.y));
          st.selPreviewScaleX = 1;
          st.selPreviewScaleY = Math.max(0.2, Math.min(5, d / st.selStartDist));
        }
        redraw();
      } else if (st.isErasing) {
        st.eraserX = px;
        st.eraserY = py;
        p.onEraseAt(px, py, p.eraserRadiusPt / Math.max(0.5, v.scale), p.eraserMode);
        redraw();
      } else if (st.isMovingSelection) {
        const rawDx = px - st.selMoveStart.x;
        const rawDy = py - st.selMoveStart.y;
        const sb = p.lassoSelection?.bounds;
        if (sb) {
          const threshold = Math.max(2.5, Math.min(10, 6.5 / Math.max(0.3, v.scale)));
          const candL = sb.left + rawDx;
          const candT = sb.top + rawDy;
          const candR = sb.right + rawDx;
          const candB = sb.bottom + rawDy;
          const candCx = (candL + candR) * 0.5;
          const candCy = (candT + candB) * 0.5;
          const exclImgs = new Set(p.lassoSelection?.imageIds ?? []);
          const exclTbs = new Set(p.lassoSelection?.textBoxIds ?? []);

          const xTargets: { pos: number; y1: number; y2: number }[] = [
            { pos: p.page.widthPt * 0.5, y1: 0, y2: p.page.heightPt },
          ];
          const yTargets: { pos: number; x1: number; x2: number }[] = [
            { pos: p.page.heightPt * 0.5, x1: 0, x2: p.page.widthPt },
          ];

          for (const img of p.page.images) {
            if (exclImgs.has(img.id)) continue;
            const l = img.x, r = img.x + img.width, t = img.y, b = img.y + img.height;
            xTargets.push({ pos: l, y1: t, y2: b }, { pos: (l + r) * 0.5, y1: t, y2: b }, { pos: r, y1: t, y2: b });
            yTargets.push({ pos: t, x1: l, x2: r }, { pos: (t + b) * 0.5, x1: l, x2: r }, { pos: b, x1: l, x2: r });
          }
          for (const tb of p.page.textBoxes) {
            if (exclTbs.has(tb.id)) continue;
            const lines = (tb.text || ' ').split('\n');
            const maxChars = Math.max(1, ...lines.map((ln) => ln.length));
            const estW = tb.isVertical
              ? Math.max(tb.fontSizePt * 1.4, lines.length * tb.fontSizePt * 1.35)
              : Math.min(tb.maxWidthPt ?? 420, Math.max(tb.fontSizePt * 2, maxChars * tb.fontSizePt * 0.68));
            const estH = tb.isVertical
              ? Math.max(tb.fontSizePt * 2, maxChars * tb.fontSizePt * 1.05)
              : Math.max(tb.fontSizePt * 1.4, lines.length * tb.fontSizePt * 1.35);
            const l = tb.x, r = tb.x + estW, t = tb.y, b = tb.y + estH;
            xTargets.push({ pos: l, y1: t, y2: b }, { pos: (l + r) * 0.5, y1: t, y2: b }, { pos: r, y1: t, y2: b });
            yTargets.push({ pos: t, x1: l, x2: r }, { pos: (t + b) * 0.5, x1: l, x2: r }, { pos: b, x1: l, x2: r });
          }

          let bestDx = 0, bestDistX = threshold + 0.001;
          let bestXLine: { isVertical: boolean; pos: number; start: number; end: number } | null = null;
          for (const mx of [candL, candCx, candR]) {
            for (const t of xTargets) {
              const d = Math.abs(t.pos - mx);
              if (d < bestDistX) {
                bestDistX = d;
                bestDx = t.pos - mx;
                bestXLine = {
                  isVertical: true,
                  pos: t.pos,
                  start: Math.max(0, Math.min(candT, t.y1) - 12),
                  end: Math.min(p.page.heightPt, Math.max(candB, t.y2) + 12),
                };
              }
            }
          }

          let bestDy = 0, bestDistY = threshold + 0.001;
          let bestYLine: { isVertical: boolean; pos: number; start: number; end: number } | null = null;
          for (const my of [candT, candCy, candB]) {
            for (const t of yTargets) {
              const d = Math.abs(t.pos - my);
              if (d < bestDistY) {
                bestDistY = d;
                bestDy = t.pos - my;
                bestYLine = {
                  isVertical: false,
                  pos: t.pos,
                  start: Math.max(0, Math.min(candL, t.x1) - 12),
                  end: Math.min(p.page.widthPt, Math.max(candR, t.x2) + 12),
                };
              }
            }
          }

          const guides: { isVertical: boolean; pos: number; start: number; end: number }[] = [];
          if (bestXLine) guides.push(bestXLine);
          if (bestYLine) guides.push(bestYLine);
          st.alignmentGuides = guides;
          st.selMoveOffset = { x: rawDx + bestDx, y: rawDy + bestDy };
        } else {
          st.alignmentGuides = [];
          st.selMoveOffset = { x: rawDx, y: rawDy };
        }
        redraw();
      } else if (st.isDraggingLassoRect) {
        st.lassoRectEnd = { x: px, y: py };
        redraw();
      } else if (st.isDraggingLassoPoly) {
        const last = st.lassoPoly[st.lassoPoly.length - 1];
        if (!last || Math.hypot(px - last.x, py - last.y) > 3) {
          st.lassoPoly.push({ x: px, y: py });
          redraw();
        }
      } else if (st.isDraggingTape) {
        st.tapeEnd = { x: px, y: py };
        redraw();
      } else if (st.isLaser) {
        st.laserTrail.push({ x: px, y: py, t: performance.now() });
        redraw();
      }
    },
    [viewToPage, ensurePdfRendered, redraw, triggerHoldSnap]
  );

  const handlePointerUp = useCallback(
    (e: React.PointerEvent<HTMLCanvasElement>) => {
      const p = propsRef.current;
      const st = stateRef.current;

      if (st.emptyLongPressTimer !== null) {
        window.clearTimeout(st.emptyLongPressTimer);
        st.emptyLongPressTimer = null;
      }
      if (st.emptyLongPressFired) {
        st.emptyLongPressFired = false;
        st.activePointers.delete(e.pointerId);
        return;
      }

      if (e.pointerId === st.activeStylusId) {
        st.activeStylusId = -1;
        st.lastStylusUpMs = performance.now();
      }
      st.activePointers.delete(e.pointerId);

      if (st.isMultiTouch) {
        if (st.activePointers.size === 0) {
          const dur = performance.now() - st.multiTouchStartMs;
          const swipeDx = st.pinchLastMidX - st.multiTouchStartMidX;
          const swipeDy = st.pinchLastMidY - st.multiTouchStartMidY;
          const isThreeFingerHorizontalSwipe =
            p.hasThreeFingerSwipeAction !== false &&
            st.multiTouchMaxCount >= 3 &&
            !st.didPinchInMultiTouch &&
            dur <= 500 &&
            Math.abs(swipeDx) >= 52 &&
            Math.abs(swipeDx) > Math.abs(swipeDy) * 1.4;

          if (isThreeFingerHorizontalSwipe) {
            if (swipeDx < 0) p.onThreeFingerSwipeLeft?.();
            else p.onThreeFingerSwipeRight?.();
          } else if (!st.didPinchInMultiTouch && dur <= 240 && st.multiTouchMoved < 18) {
            if (st.multiTouchMaxCount === 2) p.onTwoFingerUndo?.();
            else if (st.multiTouchMaxCount >= 3) p.onThreeFingerRedo?.();
          } else if (!st.lockedPanForThreeFinger && st.multiTouchMoved >= 24) {
            startMomentumScroll(st.panVelX, st.panVelY, () => redraw());
          }
          st.panVelX = 0;
          st.panVelY = 0;
          st.isMultiTouch = false;
          st.multiTouchMaxCount = 0;
          st.multiTouchMoved = 0;
          st.didPinchInMultiTouch = false;
          st.lockedPanForThreeFinger = false;
        }
        return;
      }

      const wasSinglePanMoved = st.isSinglePanning && st.panMoved;
      const wasSingleTap = st.isSinglePanning && !st.panMoved;
      const endVx = st.panVelX;
      const endVy = st.panVelY;
      st.panVelX = 0;
      st.panVelY = 0;
      st.isSinglePanning = false;
      st.panMoved = false;
      if (wasSinglePanMoved) {
        startMomentumScroll(endVx, endVy, () => redraw());
        return;
      }
      if (wasSingleTap) {
        const rect = canvasRef.current?.getBoundingClientRect();
        if (rect) {
          const tapViewX = e.clientX - rect.left;
          const tapViewY = e.clientY - rect.top;
          const [px, py] = viewToPage(tapViewX, tapViewY);
          if (p.lassoSelection) {
            const sb = p.lassoSelection.bounds || p.lassoSelection.regionBounds;
            const hitSel = sb && px >= sb.left - 10 && px <= sb.right + 10 && py >= sb.top - 10 && py <= sb.bottom + 10;
            if (!hitSel) {
              p.onSelectionCleared();
              redraw();
              return;
            }
          }
          const hitTb = [...p.page.textBoxes].reverse().find((tb) => {
            const lines = tb.text.split('\n');
            const boxW = Math.max(tb.maxWidthPt ?? 220, tb.isVertical ? lines.length * tb.fontSizePt * 1.35 + 16 : 160);
            const boxH = tb.isVertical
              ? Math.max(60, Math.max(...lines.map((l) => l.length), 1) * tb.fontSizePt * 1.15 + 16)
              : Math.max(tb.fontSizePt * 2.5, lines.length * tb.fontSizePt * 1.45 + 12);
            return px >= tb.x - 10 && px <= tb.x + boxW + 10 && py >= tb.y - 10 && py <= tb.y + boxH + 10;
          });
          if (hitTb) {
            p.onTextTap(px, py, hitTb, tapViewX, tapViewY);
            redraw();
            return;
          }
        }
      }
      st.isDraggingRuler = false;
      st.isRotatingRuler = false;
      st.isDraggingZoomTarget = false;
      st.isResizingZoomTarget = false;
      st.draggingVertexIdx = -1;

      if (st.holdTimer !== null) {
        window.clearTimeout(st.holdTimer);
        st.holdTimer = null;
      }

      if (st.isPdfSelecting) {
        st.isPdfSelecting = false;
        const dist = Math.hypot(st.pdfSelEnd.x - st.pdfSelStart.x, st.pdfSelEnd.y - st.pdfSelStart.y);
        const region: RectBounds =
          dist < 14
            ? {
                left: Math.max(0, st.pdfSelStart.x - 48),
                top: Math.max(0, st.pdfSelStart.y - 12),
                right: Math.min(p.page.widthPt, st.pdfSelStart.x + 48),
                bottom: Math.min(p.page.heightPt, st.pdfSelStart.y + 12),
              }
            : {
                left: Math.max(0, Math.min(st.pdfSelStart.x, st.pdfSelEnd.x)),
                top: Math.max(0, Math.min(st.pdfSelStart.y, st.pdfSelEnd.y) - 6),
                right: Math.min(p.page.widthPt, Math.max(st.pdfSelStart.x, st.pdfSelEnd.x)),
                bottom: Math.min(p.page.heightPt, Math.max(st.pdfSelStart.y, st.pdfSelEnd.y) + 6),
              };
        p.onPdfRegionSelected?.(region);
        redraw();
        return;
      }

      if (st.selTransformMode !== 'NONE') {
        const mode = st.selTransformMode;
        st.selTransformMode = 'NONE';
        if (mode === 'ROTATE') {
          if (Math.abs(st.selPreviewAngle) > 0.5) {
            p.onSelectionRotated?.(st.selPivot.x, st.selPivot.y, st.selPreviewAngle);
          }
        } else {
          if (Math.abs(st.selPreviewScaleX - 1) > 0.01 || Math.abs(st.selPreviewScaleY - 1) > 0.01) {
            const preserveW = mode !== 'CORNER';
            p.onSelectionScaledXY?.(st.selPivot.x, st.selPivot.y, st.selPreviewScaleX, st.selPreviewScaleY, preserveW);
          }
        }
        st.selPreviewScaleX = 1;
        st.selPreviewScaleY = 1;
        st.selPreviewAngle = 0;
        redraw();
        return;
      }

      if (st.isDrawing && st.activeStroke) {
        st.isDrawing = false;
        let finalStroke = st.activeStroke;
        if (!finalStroke.isShapeSnapped && st.stabSessionId >= 0) {
          const canvas = canvasRef.current;
          if (canvas) {
            const rect = canvas.getBoundingClientRect();
            const [upX, upY] = viewToPage(e.clientX - rect.left, e.clientY - rect.top);
            const upPr = e.pressure > 0 ? e.pressure : 0.5;
            const upTs = Math.max(Math.round(performance.now()), lastSampleTsRef.current + 1);
            SharedEngine.addStabilizerPoint(st.stabSessionId, upX, upY, upPr, upTs);
          }
          const finalPts = SharedEngine.finishStabilizer(st.stabSessionId);
          st.stabSessionId = -1;
          if (finalPts.length > 0) {
            finalStroke = { ...finalStroke, points: finalPts };
          }
        } else if (st.stabSessionId >= 0) {
          SharedEngine.cancelStabilizer(st.stabSessionId);
          st.stabSessionId = -1;
        }

        // Dedicated Shape Tool: instant conversion on pointer-up (no long-press needed!)
        if (p.activeTool === 'SHAPE') {
          const shapeMode = p.shapeToolMode ?? 'LINE_CURVE_ARROW';
          // Allow scratch-to-erase in freehand shape modes (LINE_CURVE_ARROW / CURVE)
          if (
            p.scratchToEraseEnabled !== false &&
            (shapeMode === 'LINE_CURVE_ARROW' || shapeMode === 'CURVE') &&
            SharedEngine.isScratchOut(finalStroke.points, viewRef.current.scale)
          ) {
            let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
            for (const pt of finalStroke.points) {
              if (pt.x < minX) minX = pt.x;
              if (pt.y < minY) minY = pt.y;
              if (pt.x > maxX) maxX = pt.x;
              if (pt.y > maxY) maxY = pt.y;
            }
            const hasHit = p.page.strokes.some((existing) =>
              existing.points.some(
                (pt) => pt.x >= minX - 3 && pt.x <= maxX + 3 && pt.y >= minY - 3 && pt.y <= maxY + 3
              )
            );
            if (hasHit) {
              st.activeStroke = null;
              st.snappedShape = null;
              p.onScratchEraseStrokes({ left: minX, top: minY, right: maxX, bottom: maxY });
              redraw();
              return;
            }
          }
          const { points: shapePts, isClosed } = finalizeWebShapeStroke(
            finalStroke.points,
            shapeMode,
            p.shapeArrowMode ?? 'NONE',
            finalStroke.baseWidth,
            p.shapeCurvePreset ?? 'PARABOLA'
          );
          finalStroke = {
            ...finalStroke,
            penType: 'BALLPOINT',
            points: shapePts,
            isShapeSnapped: true,
            fillAlpha: isClosed && p.autoFillClosedShapes ? 0.22 : 0,
          };
          st.activeStroke = null;
          st.snappedShape = null;
          if (finalStroke.points.length >= 2) {
            p.onStrokeCompleted(finalStroke);
          }
          redraw();
          return;
        }

        // Scratch-out erase check (only when enabled in settings and overlapping existing strokes)
        if (
          p.scratchToEraseEnabled !== false &&
          !finalStroke.isShapeSnapped &&
          finalStroke.penType !== 'HIGHLIGHTER' &&
          SharedEngine.isScratchOut(finalStroke.points, viewRef.current.scale)
        ) {
          let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
          for (const pt of finalStroke.points) {
            if (pt.x < minX) minX = pt.x;
            if (pt.y < minY) minY = pt.y;
            if (pt.x > maxX) maxX = pt.x;
            if (pt.y > maxY) maxY = pt.y;
          }
          const hasHit = p.page.strokes.some((existing) =>
            existing.points.some(
              (pt) => pt.x >= minX - 3 && pt.x <= maxX + 3 && pt.y >= minY - 3 && pt.y <= maxY + 3
            )
          );
          if (hasHit) {
            p.onScratchEraseStrokes({ left: minX, top: minY, right: maxX, bottom: maxY });
            st.activeStroke = null;
            st.snappedShape = null;
            redraw();
            return;
          }
        }

        if (st.snappedShape && st.snappedShape.vertices.length >= 2) {
          st.postSnapStroke = finalStroke;
          st.postSnapKind = st.snappedShape.kind;
          st.postSnapVertices = st.snappedShape.vertices;
        } else {
          st.postSnapStroke = null;
          st.postSnapKind = '';
          st.postSnapVertices = [];
        }

        st.activeStroke = null;
        st.snappedShape = null;
        p.onStrokeCompleted(finalStroke);
        redraw();
      }

      if (st.isErasing) {
        st.isErasing = false;
        p.onEraseFinished();
        redraw();
      }

      if (st.isMovingSelection) {
        st.isMovingSelection = false;
        st.alignmentGuides = [];
        if (Math.hypot(st.selMoveOffset.x, st.selMoveOffset.y) > 1) {
          p.onSelectionMoved(st.selMoveOffset.x, st.selMoveOffset.y);
        }
        st.selMoveOffset = { x: 0, y: 0 };
        redraw();
      }

      if (st.isDraggingLassoPoly) {
        st.isDraggingLassoPoly = false;
        if (st.lassoPoly.length >= 3) p.onLassoPolygonCompleted(st.lassoPoly);
        st.lassoPoly = [];
        redraw();
      }

      if (st.isDraggingLassoRect) {
        st.isDraggingLassoRect = false;
        const l = Math.min(st.lassoRectStart.x, st.lassoRectEnd.x);
        const t = Math.min(st.lassoRectStart.y, st.lassoRectEnd.y);
        const r = Math.max(st.lassoRectStart.x, st.lassoRectEnd.x);
        const b = Math.max(st.lassoRectStart.y, st.lassoRectEnd.y);
        if (r - l > 6 && b - t > 6) {
          p.onLassoRectCompleted({ left: l, top: t, right: r, bottom: b });
        }
        redraw();
      }

      if (st.isDraggingTape) {
        st.isDraggingTape = false;
        const l = Math.min(st.tapeStart.x, st.tapeEnd.x);
        const r = Math.max(st.tapeStart.x, st.tapeEnd.x);
        const midY = (st.tapeStart.y + st.tapeEnd.y) * 0.5;
        const h = Math.max(18, Math.abs(st.tapeEnd.y - st.tapeStart.y));
        if (r - l >= 12) {
          p.onMaskTapeCreated({ left: l, top: midY - h * 0.5, right: r, bottom: midY + h * 0.5 });
        }
        redraw();
      }

      if (st.isLaser) {
        st.isLaser = false;
        redraw();
      }
    },
    [redraw]
  );

  // Non-passive native wheel, Safari gesturestart/gesturechange (macOS trackpad & iOS/iPadOS),
  // and multi-touch preventDefault listeners so Safari never hijacks pinch-zoom.
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    let gestureStartScale = 1;
    let gestureAnchorX = 0;
    let gestureAnchorY = 0;
    let isSafariGesture = false;

    const onNativeWheel = (e: WheelEvent) => {
      e.preventDefault();
      const rect = canvas.getBoundingClientRect();
      const cssX = e.clientX - rect.left;
      const cssY = e.clientY - rect.top;
      const v = viewRef.current;
      const p = propsRef.current;

      if (e.ctrlKey || e.metaKey) {
        if (p.zoomLockEnabled) return;
        const factor = Math.exp(-e.deltaY * 0.008);
        const clampedFactor = Math.max(0.8, Math.min(1.25, factor));
        const maxScale = Math.max(v.fitScale * 6.0, 12.0);
        const newScale = Math.max(0.35, Math.min(maxScale, v.scale * clampedFactor));
        const ratio = newScale / v.scale;
        v.panX = cssX - (cssX - v.panX) * ratio;
        v.panY = cssY - (cssY - v.panY) * ratio;
        v.scale = newScale;
        clampPan();
        p.onZoomPercentChanged?.(Math.round((v.scale / v.fitScale) * 100));
        ensurePdfRendered();
      } else {
        if (!p.zoomLockEnabled) v.panX -= e.deltaX;
        v.panY -= e.deltaY;
        clampPan();
        checkContinuousScrollPageSwitch();
      }
      redraw();
    };

    type SafariGestureEvent = Event & { scale?: number; clientX?: number; clientY?: number };

    const onGestureStart = (ev: Event) => {
      ev.preventDefault();
      const e = ev as SafariGestureEvent;
      const rect = canvas.getBoundingClientRect();
      gestureStartScale = viewRef.current.scale;
      gestureAnchorX = typeof e.clientX === 'number' && e.clientX > 0 ? e.clientX - rect.left : rect.width * 0.5;
      gestureAnchorY = typeof e.clientY === 'number' && e.clientY > 0 ? e.clientY - rect.top : rect.height * 0.5;
      isSafariGesture = true;
    };

    const onGestureChange = (ev: Event) => {
      ev.preventDefault();
      if (!isSafariGesture) return;
      // On iOS touchscreens where 2+ pointers are already actively pinching, avoid double-zooming.
      if (stateRef.current.activePointers.size >= 2) return;
      const p = propsRef.current;
      if (p.zoomLockEnabled) return;
      const e = ev as SafariGestureEvent;
      const gScale = typeof e.scale === 'number' && e.scale > 0 ? e.scale : 1;
      const rect = canvas.getBoundingClientRect();
      const cssX = typeof e.clientX === 'number' && e.clientX > 0 ? e.clientX - rect.left : gestureAnchorX;
      const cssY = typeof e.clientY === 'number' && e.clientY > 0 ? e.clientY - rect.top : gestureAnchorY;
      const v = viewRef.current;
      const maxScale = Math.max(v.fitScale * 6.0, 12.0);
      const newScale = Math.max(0.35, Math.min(maxScale, gestureStartScale * gScale));
      const ratio = newScale / v.scale;
      v.panX = cssX - (cssX - v.panX) * ratio;
      v.panY = cssY - (cssY - v.panY) * ratio;
      v.scale = newScale;
      clampPan();
      p.onZoomPercentChanged?.(Math.round((v.scale / v.fitScale) * 100));
      ensurePdfRendered();
      redraw();
    };

    const onGestureEnd = (ev: Event) => {
      ev.preventDefault();
      isSafariGesture = false;
    };

    const onTouchMovePrevent = (ev: TouchEvent) => {
      // Prevent iOS Safari native rubber-banding / page zoom on canvas touches
      if (ev.touches.length >= 2 || stateRef.current.isDrawing || stateRef.current.isSinglePanning) {
        ev.preventDefault();
      }
    };

    canvas.addEventListener('wheel', onNativeWheel, { passive: false });
    canvas.addEventListener('gesturestart', onGestureStart, { passive: false });
    canvas.addEventListener('gesturechange', onGestureChange, { passive: false });
    canvas.addEventListener('gestureend', onGestureEnd, { passive: false });
    canvas.addEventListener('touchmove', onTouchMovePrevent, { passive: false });

    return () => {
      canvas.removeEventListener('wheel', onNativeWheel);
      canvas.removeEventListener('gesturestart', onGestureStart);
      canvas.removeEventListener('gesturechange', onGestureChange);
      canvas.removeEventListener('gestureend', onGestureEnd);
      canvas.removeEventListener('touchmove', onTouchMovePrevent);
    };
  }, [ensurePdfRendered, redraw]);

  const handleContextMenu = useCallback(
    (e: React.MouseEvent<HTMLCanvasElement>) => {
      const canvas = canvasRef.current;
      if (!canvas) return;
      const rect = canvas.getBoundingClientRect();
      const [px, py] = viewToPage(e.clientX - rect.left, e.clientY - rect.top);
      const p = propsRef.current;
      const hitTape = [...p.page.maskTapes].reverse().find(
        (t) => px >= t.x - 4 && px <= t.x + t.width + 4 && py >= t.y - 4 && py <= t.y + t.height + 4
      );
      if (hitTape && p.onMaskTapeDelete) {
        e.preventDefault();
        p.onMaskTapeDelete(hitTape.id);
      }
    },
    [viewToPage]
  );

  const handlePointerCancel = useCallback(
    (e: React.PointerEvent<HTMLCanvasElement>) => {
      const st = stateRef.current;
      if (e.pointerId === st.activeStylusId) {
        st.activeStylusId = -1;
        st.lastStylusUpMs = performance.now();
      }
      st.activePointers.delete(e.pointerId);
      if (st.activePointers.size === 0) {
        st.isMultiTouch = false;
        st.isSinglePanning = false;
      }
      st.draggingVertexIdx = -1;
      st.isDraggingRuler = false;
      st.isRotatingRuler = false;
      st.isDraggingZoomTarget = false;
      st.isResizingZoomTarget = false;
      st.isPdfSelecting = false;
      st.selTransformMode = 'NONE';
      st.isMovingSelection = false;
      st.alignmentGuides = [];
      cancelActiveStroke();
    },
    [cancelActiveStroke]
  );

  return (
    <canvas
      ref={canvasRef}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerCancel}
      onContextMenu={handleContextMenu}
      style={{
        width: '100%',
        height: '100%',
        display: 'block',
        touchAction: 'none',
        cursor: props.isEyedropperMode
          ? 'crosshair'
          : props.activeTool === 'HAND' || props.isReadOnlyMode
          ? 'grab'
          : 'crosshair',
      }}
    />
  );
};
