import * as pdfjsLib from 'pdfjs-dist';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import type { Notebook, PageData } from '../types/models';
import { uid } from '../types/models';
import { NoteStorage } from '../storage/db';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;

type PdfDoc = pdfjsLib.PDFDocumentProxy;

const docCache = new Map<string, Promise<PdfDoc>>();
const pageBitmapCache = new Map<string, HTMLCanvasElement>();

function resolvePdfJsAssetUrl(relPath: string): string {
  const base =
    typeof document !== 'undefined' && document.baseURI
      ? document.baseURI
      : typeof window !== 'undefined'
      ? window.location.href
      : './';
  try {
    return new URL(relPath, base).toString();
  } catch {
    return relPath;
  }
}

function pdfDocParams(data: ArrayBuffer) {
  return {
    data,
    // Must be absolute URLs: pdf.js v4 fetches CMaps & standard fonts inside the Web Worker
    // (hosted at ./assets/pdf.worker.min-*.mjs), where relative './pdfjs/...' would resolve to
    // './assets/pdfjs/...' and 404, causing Japanese/CJK and standard PDF text to disappear.
    cMapUrl: resolvePdfJsAssetUrl('./pdfjs/cmaps/'),
    cMapPacked: true,
    standardFontDataUrl: resolvePdfJsAssetUrl('./pdfjs/standard_fonts/'),
    useSystemFonts: true,
  };
}

async function loadPdfDocument(pdfFileName: string): Promise<PdfDoc | null> {
  if (docCache.has(pdfFileName)) {
    return docCache.get(pdfFileName)!;
  }
  const blob = await NoteStorage.getBlob(pdfFileName);
  if (!(blob instanceof ArrayBuffer)) return null;
  const copy = blob.slice(0);
  const promise = pdfjsLib.getDocument(pdfDocParams(copy)).promise;
  docCache.set(pdfFileName, promise);
  return promise;
}

/**
 * Imports a user-selected PDF into IndexedDB, extracts searchable text from every page,
 * and creates a UsefulNote Notebook with exact page dimensions.
 */
export async function importPdfFile(file: File, folderName = ''): Promise<Notebook> {
  const buf = await file.arrayBuffer();
  const pdfFileName = `pdf_${uid()}.pdf`;
  await NoteStorage.saveBlob(pdfFileName, buf);

  const doc = await pdfjsLib.getDocument(pdfDocParams(buf.slice(0))).promise;
  docCache.set(pdfFileName, Promise.resolve(doc));

  const pages: PageData[] = [];
  for (let i = 1; i <= doc.numPages; i++) {
    const page = await doc.getPage(i);
    const vp = page.getViewport({ scale: 1.0 });
    let extractedText = '';
    try {
      const tc = await page.getTextContent();
      extractedText = tc.items
        .map((it) => ('str' in it ? it.str : ''))
        .join(' ')
        .trim();
    } catch {
      extractedText = '';
    }
    pages.push({
      id: uid(),
      widthPt: vp.width,
      heightPt: vp.height,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      pdfFileName,
      pdfPageIndex: i - 1,
      strokes: [],
      images: [],
      textBoxes: [],
      maskTapes: [],
      recognizedText: extractedText || null,
    });
  }

  const title = file.name.replace(/\.pdf$/i, '') || 'PDFノート';
  const now = Date.now();
  const nb: Notebook = {
    id: uid(),
    title,
    createdAt: now,
    updatedAt: now,
    defaultPaperSize: 'A4',
    defaultOrientation: pages[0] && pages[0].widthPt > pages[0].heightPt ? 'LANDSCAPE' : 'PORTRAIT',
    defaultTemplate: 'BLANK',
    defaultBackgroundColor: 'WHITE',
    folderName,
    isPinned: false,
    pages,
  };
  await NoteStorage.saveNotebook(nb);
  return nb;
}

/**
 * Renders a PDF page at adaptive Ultra-HD resolution (matches zoom * devicePixelRatio, up to 4.0x / ~288+ DPI)
 * so text and diagrams stay razor-sharp even when zoomed in deeply.
 */
export async function renderPdfPageHiDpi(
  pdfFileName: string,
  pageIndex: number,
  renderScale: number
): Promise<HTMLCanvasElement | null> {
  // Quantize scale bucket (1.5..6.0) to keep zoomed PDF text razor-sharp while avoiding redundant re-renders
  const bucket = Math.min(6.0, Math.max(1.5, Math.ceil(renderScale * 2) / 2));
  const key = `${pdfFileName}#${pageIndex}@${bucket.toFixed(1)}`;
  const cached = pageBitmapCache.get(key);
  if (cached) return cached;

  const doc = await loadPdfDocument(pdfFileName);
  if (!doc) return null;
  const page = await doc.getPage(pageIndex + 1);
  const vp = page.getViewport({ scale: bucket });

  // Clamp canvas max dimension to 4096px for Safari/iOS GPU memory safety
  const maxDim = 4096;
  const clampFactor = Math.min(1, maxDim / Math.max(vp.width, vp.height, 1));
  const finalVp = clampFactor < 1 ? page.getViewport({ scale: bucket * clampFactor }) : vp;

  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(finalVp.width));
  canvas.height = Math.max(1, Math.round(finalVp.height));
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;

  ctx.fillStyle = '#ffffff';
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  await page.render({ canvasContext: ctx, viewport: finalVp }).promise;

  // Keep cache bounded (~24 high-res pages)
  if (pageBitmapCache.size > 24) {
    const firstKey = pageBitmapCache.keys().next().value;
    if (firstKey) pageBitmapCache.delete(firstKey);
  }
  pageBitmapCache.set(key, canvas);
  return canvas;
}

/**
 * Extracts text inside a specific PDF page rectangle (in page pt coordinates) for pen-mode PDF gesture annotation.
 */
export async function extractPdfTextInRegion(
  pdfFileName: string,
  pageIndex: number,
  region: { left: number; top: number; right: number; bottom: number }
): Promise<string> {
  const doc = await loadPdfDocument(pdfFileName);
  if (!doc) return '';
  const page = await doc.getPage(pageIndex + 1);
  const vp = page.getViewport({ scale: 1.0 });
  const tc = await page.getTextContent();
  const hits: string[] = [];
  for (const item of tc.items) {
    if (!('str' in item) || !item.str.trim()) continue;
    const tx = item.transform[4];
    const ty = vp.height - item.transform[5];
    const w = item.width || 12;
    const h = item.height || 12;
    const cx = tx + w * 0.5;
    const cy = ty - h * 0.3;
    if (
      cx >= region.left - 8 &&
      cx <= region.right + 8 &&
      cy >= region.top - 10 &&
      cy <= region.bottom + 10
    ) {
      hits.push(item.str);
    }
  }
  return hits.join(' ').trim();
}
