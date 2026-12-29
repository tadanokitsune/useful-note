import type {
  MaskTapeItem,
  PageData,
  PastedImage,
  Stroke,
  StrokeLineStyle,
  TextBoxItem,
  WritingGuideStyle,
} from '../types/models';
import { argbToRgba, PAPER_BG_COLORS } from '../types/models';

export interface RenderPageOptions {
  pdfCanvas?: HTMLCanvasElement | null;
  imageMap?: Map<string, HTMLImageElement>;
  guideStyle?: WritingGuideStyle;
  includePaperBackground?: boolean;
  includeMaskTapes?: boolean;
  highlightStrokeIds?: Set<string>;
  hiddenTextBoxId?: string | null;
}

/**
 * High-precision vector Canvas2D renderer matching Android StrokeRenderer.kt:
 * - Crisp HiDPI vector strokes at any zoom level
 * - Smooth fountain & brush entry taper (subtle rounded entry + smooth body + tome/harai ending)
 * - Solid / Dashed / Dotted line styles
 * - Closed-shape semi-transparent auto-fill underneath outline
 * - True multiply highlighter blending
 * - Z-ordered images & horizontal/vertical Japanese text boxes with hyperlink underlines
 */
export function renderPageVector(
  ctx: CanvasRenderingContext2D,
  page: PageData,
  opts: RenderPageOptions = {}
): void {
  const {
    pdfCanvas = null,
    imageMap = new Map(),
    guideStyle = 'NONE',
    includePaperBackground = true,
    includeMaskTapes = true,
    highlightStrokeIds,
    hiddenTextBoxId = null,
  } = opts;

  const w = page.widthPt;
  const h = page.heightPt;

  ctx.save();
  ctx.beginPath();
  ctx.rect(0, 0, w, h);
  ctx.clip();

  // 1. Paper background or PDF background
  if (includePaperBackground) {
    if (pdfCanvas) {
      ctx.imageSmoothingEnabled = true;
      ctx.imageSmoothingQuality = 'high';
      ctx.drawImage(pdfCanvas, 0, 0, w, h);
    } else {
      drawPaperTemplate(ctx, page);
    }
  }

  // 2. Z-ordered images & text boxes (below strokes if zIndex < 0, or sorted cleanly)
  type LayerItem =
    | { kind: 'image'; z: number; item: PastedImage }
    | { kind: 'text'; z: number; item: TextBoxItem };

  const layers: LayerItem[] = [
    ...page.images.map((item, i) => ({ kind: 'image' as const, z: item.zIndex ?? i, item })),
    ...page.textBoxes.map((item, i) => ({ kind: 'text' as const, z: item.zIndex ?? 1000 + i, item })),
  ].sort((a, b) => a.z - b.z);

  for (const l of layers) {
    if (l.kind === 'image') {
      drawPastedImage(ctx, l.item, imageMap);
    }
  }

  // 3. Highlighter strokes first (multiply blend so PDF & text remain razor-sharp)
  for (const stroke of page.strokes) {
    if (stroke.penType === 'HIGHLIGHTER') {
      drawStroke(ctx, stroke, highlightStrokeIds?.has(stroke.id) ?? false);
    }
  }

  // 4. Pen strokes (fountain, ballpoint, brush, pencil)
  for (const stroke of page.strokes) {
    if (stroke.penType !== 'HIGHLIGHTER') {
      drawStroke(ctx, stroke, highlightStrokeIds?.has(stroke.id) ?? false);
    }
  }

  // 5. Text boxes above strokes
  for (const l of layers) {
    if (l.kind === 'text' && l.item.id !== hiddenTextBoxId) {
      drawTextBox(ctx, l.item);
    }
  }

  // 6. Study mask tapes
  if (includeMaskTapes) {
    for (const tape of page.maskTapes) {
      drawMaskTape(ctx, tape);
    }
  }

  // 7. Writing guide overlay
  if (guideStyle !== 'NONE') {
    drawWritingGuide(ctx, w, h, guideStyle);
  }

  ctx.restore();
}

export function drawPaperTemplate(ctx: CanvasRenderingContext2D, page: PageData): void {
  const bg = PAPER_BG_COLORS[page.backgroundColor] || PAPER_BG_COLORS.WHITE;
  ctx.fillStyle = bg.hex;
  ctx.fillRect(0, 0, page.widthPt, page.heightPt);

  if (page.template === 'BLANK') return;

  const w = page.widthPt;
  const h = page.heightPt;
  ctx.save();
  ctx.strokeStyle = bg.lineHex;
  ctx.fillStyle = bg.lineHex;
  ctx.lineWidth = 0.65;

  if (page.template === 'RULED_7MM') {
    const step = 20; // ~7mm in pt
    ctx.beginPath();
    for (let y = 44; y < h - 20; y += step) {
      ctx.moveTo(24, y);
      ctx.lineTo(w - 24, y);
    }
    ctx.stroke();
    // Red margin line
    ctx.strokeStyle = bg.dark ? 'rgba(248,113,113,0.35)' : 'rgba(239,68,68,0.28)';
    ctx.beginPath();
    ctx.moveTo(54, 24);
    ctx.lineTo(54, h - 24);
    ctx.stroke();
  } else if (page.template === 'GRID_5MM') {
    const step = 14.17; // 5mm in pt
    ctx.beginPath();
    for (let x = step; x < w; x += step) {
      ctx.moveTo(x, 0);
      ctx.lineTo(x, h);
    }
    for (let y = step; y < h; y += step) {
      ctx.moveTo(0, y);
      ctx.lineTo(w, y);
    }
    ctx.stroke();
  } else if (page.template === 'DOT_5MM') {
    const step = 14.17;
    for (let y = step; y < h; y += step) {
      for (let x = step; x < w; x += step) {
        ctx.beginPath();
        ctx.arc(x, y, 0.9, 0, Math.PI * 2);
        ctx.fill();
      }
    }
  } else if (page.template === 'CORNELL') {
    const headerY = 72;
    const footerY = h - 110;
    const cueX = w * 0.28;
    ctx.beginPath();
    for (let y = headerY + 20; y < footerY; y += 20) {
      ctx.moveTo(cueX, y);
      ctx.lineTo(w - 24, y);
    }
    ctx.stroke();
    ctx.strokeStyle = bg.dark ? 'rgba(148,163,184,0.5)' : 'rgba(100,116,139,0.45)';
    ctx.lineWidth = 1.1;
    ctx.beginPath();
    ctx.moveTo(20, headerY);
    ctx.lineTo(w - 20, headerY);
    ctx.moveTo(20, footerY);
    ctx.lineTo(w - 20, footerY);
    ctx.moveTo(cueX, headerY);
    ctx.lineTo(cueX, footerY);
    ctx.stroke();
  }
  ctx.restore();
}

export function drawStroke(ctx: CanvasRenderingContext2D, stroke: Stroke, isHighlighted = false): void {
  const pts = stroke.points;
  if (!pts || pts.length === 0) return;

  ctx.save();

  // Closed-shape semi-transparent fill underneath outline
  if ((stroke.fillAlpha ?? 0) > 0 && pts.length >= 3) {
    ctx.save();
    ctx.fillStyle = argbToRgba(stroke.colorArgb, stroke.fillAlpha);
    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < pts.length; i++) {
      ctx.lineTo(pts[i].x, pts[i].y);
    }
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }

  const alpha = stroke.penType === 'PENCIL' ? Math.min(stroke.alpha, 0.82) : stroke.alpha;
  const rgba = argbToRgba(stroke.colorArgb, alpha);
  const lineStyle: StrokeLineStyle = stroke.lineStyle || 'SOLID';

  if (stroke.penType === 'HIGHLIGHTER') {
    ctx.globalCompositeOperation = 'multiply';
    ctx.strokeStyle = rgba;
    ctx.lineWidth = stroke.baseWidth;
    ctx.lineCap = 'butt';
    ctx.lineJoin = 'round';
    strokeSmoothPath(ctx, pts);
    ctx.restore();
    return;
  }

  if (isHighlighted) {
    ctx.save();
    ctx.strokeStyle = 'rgba(37, 99, 235, 0.32)';
    ctx.lineWidth = stroke.baseWidth + 5;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    strokeSmoothPath(ctx, pts);
    ctx.restore();
  }

  // Single dot
  if (pts.length === 1) {
    ctx.fillStyle = rgba;
    ctx.beginPath();
    ctx.arc(pts[0].x, pts[0].y, Math.max(0.5, pts[0].width * 0.5), 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
    return;
  }

  // Dashed / Dotted or Ballpoint / Pencil / Shape-snapped uniform strokes
  const useVariableWidth =
    !stroke.isShapeSnapped &&
    lineStyle === 'SOLID' &&
    (stroke.penType === 'FOUNTAIN' || stroke.penType === 'BRUSH');

  if (!useVariableWidth) {
    ctx.strokeStyle = rgba;
    ctx.lineWidth = stroke.baseWidth;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    if (lineStyle === 'DASHED') {
      ctx.setLineDash([Math.max(4, stroke.baseWidth * 3.0), Math.max(3, stroke.baseWidth * 2.0)]);
    } else if (lineStyle === 'DOTTED') {
      ctx.setLineDash([0.1, Math.max(3, stroke.baseWidth * 2.2)]);
    }
    strokeSmoothPath(ctx, pts);
    ctx.restore();
    return;
  }

  // Variable-width smooth ribbon for Fountain & Brush (matches Android StrokeRenderer.kt refined entry taper!)
  drawCalligraphyRibbon(ctx, stroke, rgba);
  ctx.restore();
}

function strokeSmoothPath(ctx: CanvasRenderingContext2D, pts: Stroke['points']): void {
  ctx.beginPath();
  ctx.moveTo(pts[0].x, pts[0].y);
  if (pts.length === 2) {
    ctx.lineTo(pts[1].x, pts[1].y);
  } else {
    for (let i = 1; i < pts.length - 1; i++) {
      const mx = (pts[i].x + pts[i + 1].x) * 0.5;
      const my = (pts[i].y + pts[i + 1].y) * 0.5;
      ctx.quadraticCurveTo(pts[i].x, pts[i].y, mx, my);
    }
    const last = pts[pts.length - 1];
    ctx.lineTo(last.x, last.y);
  }
  ctx.stroke();
}

function drawCalligraphyRibbon(ctx: CanvasRenderingContext2D, stroke: Stroke, fillStyle: string): void {
  const pts = stroke.points;
  const n = pts.length;
  const isBrush = stroke.penType === 'BRUSH';

  // Compute cumulative arc length
  const cumLen = new Float32Array(n);
  for (let i = 1; i < n; i++) {
    cumLen[i] = cumLen[i - 1] + Math.hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y);
  }
  const totalLen = cumLen[n - 1];
  if (totalLen < 0.2) {
    ctx.fillStyle = fillStyle;
    ctx.beginPath();
    ctx.arc(pts[0].x, pts[0].y, stroke.baseWidth * 0.5, 0, Math.PI * 2);
    ctx.fill();
    return;
  }

  // Detect harai (fast flick ending) vs tome (firm stop)
  const tailWindow = Math.min(5, n - 1);
  let tailSpeed = 0;
  for (let i = n - tailWindow; i < n; i++) {
    const dt = Math.max(1, (pts[i].timestampMs || 0) - (pts[i - 1].timestampMs || 0));
    tailSpeed += Math.hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y) / dt;
  }
  tailSpeed /= Math.max(1, tailWindow);
  const isHarai = tailSpeed > (isBrush ? 0.55 : 0.72) && totalLen > stroke.baseWidth * 3.5;

  // Compute refined per-point half-width (exact subtle swell & smooth cap matching commit 1a97364)
  const radii = new Float32Array(n);
  const startLen = Math.min(totalLen * 0.3, Math.max(stroke.baseWidth * (isBrush ? 2.2 : 1.7), 6));
  const endLen = Math.min(totalLen * 0.25, Math.max(stroke.baseWidth * (isBrush ? 2.8 : 2.0), 8));
  const swellFactor = isBrush ? 1.15 : 1.09;

  for (let i = 0; i < n; i++) {
    let w = pts[i].width || stroke.baseWidth;
    const dStart = cumLen[i];
    const dEnd = totalLen - cumLen[i];

    // Subtle rounded entry swell -> smooth taper into body
    if (dStart < startLen && startLen > 0.1) {
      const t = dStart / startLen;
      const smooth = t * t * (3 - 2 * t);
      const mult = swellFactor * (1 - smooth) + 1.0 * smooth;
      w *= mult;
    }

    // Ending: harai tapers smoothly; tome keeps rounded body
    if (dEnd < endLen && endLen > 0.1) {
      const t = dEnd / endLen;
      const smooth = t * t * (3 - 2 * t);
      if (isHarai) {
        w *= 0.18 + 0.82 * smooth;
      } else {
        w *= 0.92 + 0.08 * smooth;
      }
    }

    radii[i] = Math.max(0.25, w * 0.5);
  }

  // Smooth radii slightly to eliminate any width jitter
  for (let pass = 0; pass < 2; pass++) {
    for (let i = 1; i < n - 1; i++) {
      radii[i] = radii[i - 1] * 0.22 + radii[i] * 0.56 + radii[i + 1] * 0.22;
    }
  }

  // Build left & right outline polygon
  const leftX = new Float32Array(n);
  const leftY = new Float32Array(n);
  const rightX = new Float32Array(n);
  const rightY = new Float32Array(n);

  for (let i = 0; i < n; i++) {
    const prev = pts[Math.max(0, i - 1)];
    const next = pts[Math.min(n - 1, i + 1)];
    let dx = next.x - prev.x;
    let dy = next.y - prev.y;
    const len = Math.hypot(dx, dy);
    if (len < 1e-4) {
      dx = 1;
      dy = 0;
    } else {
      dx /= len;
      dy /= len;
    }
    const nx = -dy;
    const ny = dx;
    const r = radii[i];
    leftX[i] = pts[i].x + nx * r;
    leftY[i] = pts[i].y + ny * r;
    rightX[i] = pts[i].x - nx * r;
    rightY[i] = pts[i].y - ny * r;
  }

  ctx.fillStyle = fillStyle;
  ctx.beginPath();
  ctx.moveTo(leftX[0], leftY[0]);
  for (let i = 1; i < n; i++) {
    ctx.lineTo(leftX[i], leftY[i]);
  }
  for (let i = n - 1; i >= 0; i--) {
    ctx.lineTo(rightX[i], rightY[i]);
  }
  ctx.closePath();
  ctx.fill();

  // Smooth rounded caps at start and end
  ctx.beginPath();
  ctx.arc(pts[0].x, pts[0].y, radii[0], 0, Math.PI * 2);
  ctx.fill();

  ctx.beginPath();
  ctx.arc(pts[n - 1].x, pts[n - 1].y, radii[n - 1], 0, Math.PI * 2);
  ctx.fill();
}

function drawPastedImage(
  ctx: CanvasRenderingContext2D,
  imgItem: PastedImage,
  imageMap: Map<string, HTMLImageElement>
): void {
  const el = imageMap.get(imgItem.fileName);
  if (!el || !el.complete) return;
  ctx.save();
  const cx = imgItem.x + imgItem.width * 0.5;
  const cy = imgItem.y + imgItem.height * 0.5;
  ctx.translate(cx, cy);
  if (imgItem.rotationDeg) {
    ctx.rotate((imgItem.rotationDeg * Math.PI) / 180);
  }
  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(el, -imgItem.width * 0.5, -imgItem.height * 0.5, imgItem.width, imgItem.height);
  ctx.restore();
}

function formatListText(raw: string, listStyle?: string): string {
  if (!listStyle || listStyle === 'NONE') return raw;
  return raw
    .split('\n')
    .map((line, idx) => {
      const tr = line.trim();
      if (!tr) return line;
      if (listStyle === 'BULLET') return tr.startsWith('• ') || tr.startsWith('・') ? line : `• ${line}`;
      if (listStyle === 'NUMBERED') {
        const pref = `${idx + 1}. `;
        return tr.startsWith(pref) ? line : `${pref}${line}`;
      }
      if (listStyle === 'CHECKLIST') return tr.startsWith('☐ ') || tr.startsWith('☑ ') ? line : `☐ ${line}`;
      return line;
    })
    .join('\n');
}

function resolveCssFontFamily(fontFamily?: string): string {
  return fontFamily === 'SERIF'
    ? '"Noto Serif JP", "Hiragino Mincho ProN", "Yu Mincho", Georgia, serif'
    : fontFamily === 'MONOSPACE'
    ? 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace'
    : fontFamily === 'ROUNDED'
    ? '"Hiragino Maru Gothic ProN", "Yu Gothic", "Rounded Mplus 1c", sans-serif'
    : '"Noto Sans JP", "Hiragino Sans", "Yu Gothic", "Meiryo", -apple-system, BlinkMacSystemFont, sans-serif';
}

function drawTextBox(ctx: CanvasRenderingContext2D, tb: TextBoxItem): void {
  if (!tb.text) return;
  ctx.save();
  const hasLink = Boolean(tb.linkUrl && tb.linkUrl.trim());
  const baseFamily = resolveCssFontFamily(tb.fontFamily);
  ctx.fillStyle = hasLink ? '#2563eb' : argbToRgba(tb.colorArgb, 1);
  ctx.font = `${tb.isItalic ? 'italic ' : ''}${tb.isBold ? '700 ' : ''}${tb.fontSizePt}px ${baseFamily}`;
  ctx.textBaseline = 'top';

  const displayText = formatListText(tb.text, tb.listStyle);

  if (tb.isVertical) {
    const colStep = tb.fontSizePt * 1.35;
    const charStep = tb.fontSizePt * 1.08;
    const lines = displayText.split('\n');
    const boxW = Math.max(tb.maxWidthPt ?? 220, lines.length * colStep + tb.fontSizePt * 0.4);
    lines.forEach((line, colIdx) => {
      const cx = tb.x + boxW - (colIdx + 1) * colStep + tb.fontSizePt * 0.15;
      for (let i = 0; i < line.length; i++) {
        ctx.fillText(line[i], cx, tb.y + i * charStep);
      }
    });
  } else if (!tb.spans || tb.spans.length === 0) {
    const lines = displayText.split('\n');
    const lineH = tb.fontSizePt * 1.35;
    const boxW = tb.maxWidthPt ?? 220;
    const align = tb.textAlign ?? 'LEFT';
    ctx.textAlign = align === 'CENTER' ? 'center' : align === 'RIGHT' ? 'right' : 'left';
    const baseX = align === 'CENTER' ? tb.x + boxW * 0.5 : align === 'RIGHT' ? tb.x + boxW : tb.x;
    lines.forEach((line, idx) => {
      const ly = tb.y + idx * lineH;
      ctx.fillText(line, baseX, ly);
      if (hasLink || tb.isUnderline) {
        const w = ctx.measureText(line).width;
        const startX = align === 'CENTER' ? baseX - w * 0.5 : align === 'RIGHT' ? baseX - w : baseX;
        ctx.strokeStyle = hasLink ? '#2563eb' : argbToRgba(tb.colorArgb, 1);
        ctx.lineWidth = Math.max(0.8, tb.fontSizePt * 0.06);
        ctx.beginPath();
        ctx.moveTo(startX, ly + tb.fontSizePt + 1.5);
        ctx.lineTo(startX + w, ly + tb.fontSizePt + 1.5);
        ctx.stroke();
      }
    });
  } else {
    // Rich per-span run rendering
    const rawLines = tb.text.split('\n');
    ctx.textAlign = 'left';
    let rawOffset = 0;
    let curY = tb.y;
    rawLines.forEach((line, idx) => {
      const tr = line.trim();
      let prefix = '';
      if (tr && tb.listStyle && tb.listStyle !== 'NONE') {
        if (tb.listStyle === 'BULLET' && !tr.startsWith('• ') && !tr.startsWith('・')) prefix = '• ';
        else if (tb.listStyle === 'NUMBERED' && !tr.startsWith(`${idx + 1}. `)) prefix = `${idx + 1}. `;
        else if (tb.listStyle === 'CHECKLIST' && !tr.startsWith('☐ ') && !tr.startsWith('☑ ')) prefix = '☐ ';
      }

      // Resolve style per character in this line and coalesce into contiguous runs
      type CharStyle = { fontFamily: string; fontSizePt: number; colorArgb: number; isBold: boolean; isItalic: boolean; isUnderline: boolean };
      const runs: { text: string; style: CharStyle }[] = [];
      const baseStyle: CharStyle = {
        fontFamily: tb.fontFamily ?? 'SYSTEM',
        fontSizePt: tb.fontSizePt,
        colorArgb: tb.colorArgb,
        isBold: !!tb.isBold,
        isItalic: !!tb.isItalic,
        isUnderline: !!tb.isUnderline || hasLink,
      };
      if (prefix) {
        runs.push({ text: prefix, style: baseStyle });
      }
      for (let i = 0; i < line.length; i++) {
        const absIdx = rawOffset + i;
        const st: CharStyle = { ...baseStyle };
        for (const sp of tb.spans!) {
          if (absIdx >= sp.start && absIdx < sp.end) {
            if (sp.fontFamily !== undefined) st.fontFamily = sp.fontFamily;
            if (sp.fontSizePt !== undefined) st.fontSizePt = sp.fontSizePt;
            if (sp.colorArgb !== undefined && !hasLink) st.colorArgb = sp.colorArgb;
            if (sp.isBold !== undefined) st.isBold = sp.isBold;
            if (sp.isItalic !== undefined) st.isItalic = sp.isItalic;
            if (sp.isUnderline !== undefined) st.isUnderline = sp.isUnderline || hasLink;
          }
        }
        const prev = runs[runs.length - 1];
        if (
          prev &&
          prev.style.fontFamily === st.fontFamily &&
          prev.style.fontSizePt === st.fontSizePt &&
          prev.style.colorArgb === st.colorArgb &&
          prev.style.isBold === st.isBold &&
          prev.style.isItalic === st.isItalic &&
          prev.style.isUnderline === st.isUnderline
        ) {
          prev.text += line[i];
        } else {
          runs.push({ text: line[i], style: st });
        }
      }

      let maxLineSz = tb.fontSizePt;
      for (const r of runs) if (r.style.fontSizePt > maxLineSz) maxLineSz = r.style.fontSizePt;
      let curX = tb.x;
      for (const r of runs) {
        ctx.font = `${r.style.isItalic ? 'italic ' : ''}${r.style.isBold ? '700 ' : ''}${r.style.fontSizePt}px ${resolveCssFontFamily(r.style.fontFamily)}`;
        ctx.fillStyle = hasLink ? '#2563eb' : argbToRgba(r.style.colorArgb, 1);
        const yOff = (maxLineSz - r.style.fontSizePt) * 0.82;
        ctx.fillText(r.text, curX, curY + yOff);
        const w = ctx.measureText(r.text).width;
        if (r.style.isUnderline) {
          ctx.strokeStyle = hasLink ? '#2563eb' : argbToRgba(r.style.colorArgb, 1);
          ctx.lineWidth = Math.max(0.8, r.style.fontSizePt * 0.06);
          ctx.beginPath();
          ctx.moveTo(curX, curY + yOff + r.style.fontSizePt + 1.5);
          ctx.lineTo(curX + w, curY + yOff + r.style.fontSizePt + 1.5);
          ctx.stroke();
        }
        curX += w;
      }
      curY += maxLineSz * 1.35;
      rawOffset += line.length + 1;
    });
  }
  ctx.restore();
}

function drawMaskTape(ctx: CanvasRenderingContext2D, tape: MaskTapeItem): void {
  ctx.save();
  if (tape.isRevealed) {
    ctx.fillStyle = tape.colorArgb ? argbToRgba(tape.colorArgb, 0.14) : 'rgba(249, 115, 22, 0.14)';
    ctx.beginPath();
    ctx.roundRect(tape.x, tape.y, tape.width, tape.height, 4);
    ctx.fill();
    ctx.strokeStyle = 'rgba(234, 88, 12, 0.8)';
    ctx.lineWidth = 1.2;
    ctx.setLineDash([4, 3]);
    ctx.strokeRect(tape.x, tape.y, tape.width, tape.height);
  } else {
    // 100% opaque solid fill so underlying PDF/handwriting never bleeds through
    ctx.globalCompositeOperation = 'source-over';
    ctx.globalAlpha = 1.0;
    ctx.fillStyle = tape.colorArgb ? argbToRgba(tape.colorArgb, 1.0) : '#f97316';
    ctx.beginPath();
    ctx.roundRect(tape.x, tape.y, tape.width, tape.height, 4);
    ctx.fill();
    ctx.strokeStyle = 'rgba(154, 52, 18, 0.35)';
    ctx.lineWidth = 0.8;
    ctx.stroke();
  }
  ctx.restore();
}

function drawWritingGuide(ctx: CanvasRenderingContext2D, w: number, h: number, style: WritingGuideStyle): void {
  ctx.save();
  ctx.strokeStyle = 'rgba(37, 99, 235, 0.25)';
  ctx.lineWidth = 0.8;
  ctx.setLineDash([4, 4]);
  ctx.beginPath();
  if (style === 'QUAD_BOX' || style === 'HORIZONTAL_LINE') {
    for (let y = 40; y < h; y += 40) {
      ctx.moveTo(0, y);
      ctx.lineTo(w, y);
    }
  }
  if (style === 'QUAD_BOX' || style === 'VERTICAL_LINE') {
    for (let x = 40; x < w; x += 40) {
      ctx.moveTo(x, 0);
      ctx.lineTo(x, h);
    }
  }
  ctx.stroke();
  ctx.restore();
}
