import { PDFDocument } from 'pdf-lib';
import type { Notebook, PageData, RectBounds } from '../types/models';
import { renderPageVector } from './CanvasRenderer';
import { renderPdfPageHiDpi } from './PdfEngine';

/**
 * Renders a full page to an ultra-high-resolution Canvas (3x..4x DPI) for crisp PNG/JPEG/PDF export.
 */
export async function renderPageToHiResCanvas(
  page: PageData,
  imageMap: Map<string, HTMLImageElement>,
  includePaperBackground: boolean,
  scale = 3.0
): Promise<HTMLCanvasElement> {
  const maxDim = 3600;
  const clampedScale = Math.min(scale, maxDim / Math.max(page.widthPt, page.heightPt, 1));
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(page.widthPt * clampedScale));
  canvas.height = Math.max(1, Math.round(page.heightPt * clampedScale));
  const ctx = canvas.getContext('2d')!;

  let pdfCanvas: HTMLCanvasElement | null = null;
  if (includePaperBackground && page.pdfFileName != null && page.pdfPageIndex != null) {
    pdfCanvas = await renderPdfPageHiDpi(page.pdfFileName, page.pdfPageIndex, clampedScale);
  }

  if (!includePaperBackground) {
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
  }

  ctx.save();
  ctx.scale(clampedScale, clampedScale);
  renderPageVector(ctx, page, {
    pdfCanvas,
    imageMap,
    includePaperBackground,
    includeMaskTapes: false,
  });
  ctx.restore();
  return canvas;
}

/**
 * Ultra-HD cropped screenshot of a lasso selection (includes original PDF + handwriting + images + text).
 */
export async function captureLassoRegionHiRes(
  page: PageData,
  bounds: RectBounds,
  imageMap: Map<string, HTMLImageElement>,
  includePaperBackground = true
): Promise<string> {
  const pad = 4;
  const l = Math.max(0, bounds.left - pad);
  const t = Math.max(0, bounds.top - pad);
  const r = Math.min(page.widthPt, bounds.right + pad);
  const b = Math.min(page.heightPt, bounds.bottom + pad);
  const cw = Math.max(16, r - l);
  const ch = Math.max(16, b - t);

  const scale = Math.min(6.0, Math.max(3.5, 2200 / Math.max(cw, ch)));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(cw * scale);
  canvas.height = Math.round(ch * scale);
  const ctx = canvas.getContext('2d')!;

  let pdfCanvas: HTMLCanvasElement | null = null;
  if (includePaperBackground && page.pdfFileName != null && page.pdfPageIndex != null) {
    pdfCanvas = await renderPdfPageHiDpi(page.pdfFileName, page.pdfPageIndex, scale);
  }

  ctx.save();
  ctx.scale(scale, scale);
  ctx.translate(-l, -t);
  renderPageVector(ctx, page, {
    pdfCanvas,
    imageMap,
    includePaperBackground,
    includeMaskTapes: false,
  });
  ctx.restore();
  return canvas.toDataURL('image/png');
}

export async function exportPagesAsPdf(
  notebook: Notebook,
  pageIndices: number[],
  imageMap: Map<string, HTMLImageElement>,
  includePaperBackground: boolean,
  options?: { flattened?: boolean; includeSearchableOcr?: boolean; title?: string }
): Promise<Uint8Array> {
  const pdfDoc = await PDFDocument.create();
  if (options?.title) {
    pdfDoc.setTitle(options.title);
  }
  const ocrKeywords: string[] = [];
  const scale = options?.flattened === false ? 3.5 : 2.5;
  for (const idx of pageIndices) {
    const page = notebook.pages[idx];
    if (!page) continue;
    const hiResCanvas = await renderPageToHiResCanvas(page, imageMap, includePaperBackground, scale);
    const pngDataUrl = hiResCanvas.toDataURL('image/png');
    const pngBytes = await fetch(pngDataUrl).then((r) => r.arrayBuffer());
    const embedded = await pdfDoc.embedPng(pngBytes);
    const pdfPage = pdfDoc.addPage([page.widthPt, page.heightPt]);
    pdfPage.drawImage(embedded, {
      x: 0,
      y: 0,
      width: page.widthPt,
      height: page.heightPt,
    });
    if (options?.includeSearchableOcr !== false) {
      if (page.recognizedText?.trim()) ocrKeywords.push(page.recognizedText.trim());
      for (const tb of page.textBoxes || []) {
        if (tb.text?.trim()) ocrKeywords.push(tb.text.trim());
      }
    }
  }
  if (ocrKeywords.length > 0) {
    pdfDoc.setSubject(ocrKeywords.join(' ').slice(0, 2000));
    pdfDoc.setKeywords(ocrKeywords.slice(0, 40));
  }
  return pdfDoc.save();
}

export async function printNotebookPages(
  notebook: Notebook,
  pageIndices: number[],
  imageMap: Map<string, HTMLImageElement>,
  includePaperBackground: boolean
): Promise<void> {
  const dataUrls: string[] = [];
  for (const idx of pageIndices) {
    const page = notebook.pages[idx];
    if (!page) continue;
    const canvas = await renderPageToHiResCanvas(page, imageMap, includePaperBackground, 2.5);
    dataUrls.push(canvas.toDataURL('image/png'));
  }
  if (dataUrls.length === 0) return;

  const iframe = document.createElement('iframe');
  iframe.style.position = 'fixed';
  iframe.style.right = '0';
  iframe.style.bottom = '0';
  iframe.style.width = '0';
  iframe.style.height = '0';
  iframe.style.border = '0';
  document.body.appendChild(iframe);

  const doc = iframe.contentDocument || iframe.contentWindow?.document;
  if (!doc) {
    iframe.remove();
    return;
  }
  const imgsHtml = dataUrls
    .map((src) => `<div class="print-page"><img src="${src}" /></div>`)
    .join('');
  doc.open();
  doc.write(`<!doctype html><html><head><title>${notebook.title}</title><style>
    @page { margin: 0; }
    html, body { margin: 0; padding: 0; background: #fff; }
    .print-page { page-break-after: always; break-after: page; display: flex; justify-content: center; align-items: center; width: 100vw; height: 100vh; }
    .print-page:last-child { page-break-after: auto; break-after: auto; }
    .print-page img { max-width: 100%; max-height: 100%; object-fit: contain; }
  </style></head><body>${imgsHtml}</body></html>`);
  doc.close();

  await new Promise<void>((resolve) => {
    setTimeout(() => {
      iframe.contentWindow?.focus();
      iframe.contentWindow?.print();
      setTimeout(() => {
        iframe.remove();
        resolve();
      }, 1500);
    }, 350);
  });
}

export function triggerDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}
