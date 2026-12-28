import JSZip from 'jszip';
import { PDFDocument } from 'pdf-lib';
import type { Notebook, PageData, PastedImage } from '../types/models';
import { uid } from '../types/models';
import { NoteStorage } from '../storage/db';
import { importPdfFile } from './PdfEngine';

const IMAGE_EXTS = new Set(['png', 'jpg', 'jpeg', 'webp', 'gif', 'bmp']);
const DOC_FONT_FAMILY =
  '"Noto Sans JP", "Hiragino Sans", "Yu Gothic", "Meiryo", "Noto Sans SC", "Noto Sans TC", "Noto Sans KR", -apple-system, BlinkMacSystemFont, sans-serif';

function getExt(fileName: string): string {
  const idx = fileName.lastIndexOf('.');
  return idx >= 0 ? fileName.slice(idx + 1).toLowerCase() : '';
}

function stripExt(fileName: string): string {
  const idx = fileName.lastIndexOf('.');
  return idx > 0 ? fileName.slice(0, idx) : fileName;
}

function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.onerror = () => reject(reader.error || new Error('Failed to read file'));
    reader.readAsDataURL(file);
  });
}

function loadImageElement(dataUrl: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = dataUrl;
  });
}

function mimeFromExt(ext: string): string {
  switch (ext.toLowerCase()) {
    case 'jpg':
    case 'jpeg':
      return 'image/jpeg';
    case 'webp':
      return 'image/webp';
    case 'gif':
      return 'image/gif';
    case 'bmp':
      return 'image/bmp';
    default:
      return 'image/png';
  }
}

function measureWrappedLines(
  ctx: CanvasRenderingContext2D,
  text: string,
  maxWidth: number
): string[] {
  const out: string[] = [];
  for (const rawLine of text.split('\n')) {
    if (!rawLine) {
      out.push('');
      continue;
    }
    let cur = '';
    for (const ch of rawLine) {
      const next = cur + ch;
      if (cur.length > 0 && ctx.measureText(next).width > maxWidth) {
        out.push(cur);
        cur = ch;
      } else {
        cur = next;
      }
    }
    if (cur) out.push(cur);
  }
  return out;
}

async function canvasToPngBytes(canvas: HTMLCanvasElement): Promise<Uint8Array> {
  const blob = await new Promise<Blob | null>((res) => canvas.toBlob(res, 'image/png'));
  if (!blob) throw new Error('Canvas PNG export failed');
  return new Uint8Array(await blob.arrayBuffer());
}

/**
 * Unified document uploader supporting PDF, Images (PNG/JPG/WebP/GIF), PPTX, and DOCX.
 * PPTX and DOCX are rendered cleanly into real multi-page PDF documents (0 stray text boxes!)
 * with full-text search index preserved in recognizedText.
 */
export async function importDocumentFile(file: File, folderName = ''): Promise<Notebook> {
  const ext = getExt(file.name);
  if (ext === 'pdf' || file.type === 'application/pdf') {
    return importPdfFile(file, folderName);
  }
  if (IMAGE_EXTS.has(ext) || file.type.startsWith('image/')) {
    return importImageAsNotebook(file, folderName);
  }
  if (ext === 'pptx' || file.type === 'application/vnd.openxmlformats-officedocument.presentationml.presentation') {
    return importPptxAsPdfNotebook(file, folderName);
  }
  if (ext === 'docx' || file.type === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document') {
    return importDocxAsPdfNotebook(file, folderName);
  }
  throw new Error(`未対応のファイル形式です: .${ext || 'unknown'} (PDF / 画像 / PPTX / DOCX に対応)`);
}

async function importImageAsNotebook(file: File, folderName: string): Promise<Notebook> {
  const dataUrl = await readFileAsDataUrl(file);
  const imgEl = await loadImageElement(dataUrl);
  const width = imgEl?.naturalWidth || 595;
  const height = imgEl?.naturalHeight || 842;
  const isLandscape = width > height;
  const pageW = isLandscape ? 842 : 595;
  const ratio = height / Math.max(1, width);
  const pageH = Math.max(320, Math.min(1400, Math.round(pageW * ratio)));

  const imgFileName = `img_upload_${uid()}.${getExt(file.name) || 'png'}`;
  await NoteStorage.saveBlob(imgFileName, dataUrl);

  const imgItem: PastedImage = {
    id: uid(),
    fileName: imgFileName,
    x: 0,
    y: 0,
    width: pageW,
    height: pageH,
    zIndex: 0,
  };

  const now = Date.now();
  const nb: Notebook = {
    id: uid(),
    title: stripExt(file.name),
    createdAt: now,
    updatedAt: now,
    defaultPaperSize: 'A4',
    defaultOrientation: isLandscape ? 'LANDSCAPE' : 'PORTRAIT',
    defaultTemplate: 'BLANK',
    defaultBackgroundColor: 'WHITE',
    folderName,
    isPinned: false,
    coverTemplate: null,
    pages: [
      {
        id: uid(),
        widthPt: pageW,
        heightPt: pageH,
        template: 'BLANK',
        backgroundColor: 'WHITE',
        strokes: [],
        images: [imgItem],
        textBoxes: [],
        maskTapes: [],
      },
    ],
  };
  await NoteStorage.saveNotebook(nb);
  return nb;
}

async function importPptxAsPdfNotebook(file: File, folderName: string): Promise<Notebook> {
  const buf = await file.arrayBuffer();
  const zip = await JSZip.loadAsync(buf);
  const parser = new DOMParser();

  const slidePaths = Object.keys(zip.files)
    .filter((p) => /^ppt\/slides\/slide\d+\.xml$/i.test(p))
    .sort((a, b) => {
      const na = parseInt(a.match(/slide(\d+)\.xml/i)?.[1] || '0', 10);
      const nb = parseInt(b.match(/slide(\d+)\.xml/i)?.[1] || '0', 10);
      return na - nb;
    });

  const slideW = 792;
  const slideH = 446; // 16:9 widescreen slide in pt
  const renderScale = 2.2;
  const pdfDoc = await PDFDocument.create();
  const pdfFileName = `pptx_${uid()}.pdf`;
  const pages: PageData[] = [];

  for (let sIdx = 0; sIdx < slidePaths.length; sIdx++) {
    const slidePath = slidePaths[sIdx];
    const xmlStr = await zip.file(slidePath)!.async('string');
    const doc = parser.parseFromString(xmlStr, 'application/xml');

    const paragraphs: string[] = [];
    const pNodes = Array.from(doc.getElementsByTagName('*')).filter((el) => el.localName === 'p');
    for (const pNode of pNodes) {
      const tNodes = Array.from(pNode.getElementsByTagName('*')).filter((el) => el.localName === 't');
      const line = tNodes.map((t) => t.textContent || '').join('').trim();
      if (line) paragraphs.push(line);
    }

    // Load slide images via _rels
    const slideImages: HTMLImageElement[] = [];
    const slideFile = slidePath.split('/').pop()!;
    const relsEntry = zip.file(`ppt/slides/_rels/${slideFile}.rels`);
    if (relsEntry) {
      const relsXml = await relsEntry.async('string');
      const relsDoc = parser.parseFromString(relsXml, 'application/xml');
      const rels = Array.from(relsDoc.getElementsByTagName('*')).filter((el) => el.localName === 'Relationship');
      for (const rel of rels) {
        const target = rel.getAttribute('Target') || '';
        const type = rel.getAttribute('Type') || '';
        if (!type.includes('/image') && !/\.(png|jpe?g|webp|gif|bmp)$/i.test(target)) continue;
        const normalized = target.replace(/^(\.\.\/)+/, 'ppt/');
        const mediaEntry = zip.file(normalized) || zip.file(`ppt/media/${target.split('/').pop()}`);
        if (!mediaEntry) continue;
        const ext = getExt(normalized) || 'png';
        if (!IMAGE_EXTS.has(ext)) continue;
        const base64 = await mediaEntry.async('base64');
        const img = await loadImageElement(`data:${mimeFromExt(ext)};base64,${base64}`);
        if (img) slideImages.push(img);
        if (slideImages.length >= 4) break;
      }
    }

    // Render slide onto HiDPI canvas -> embed into PDF page (0 stray text boxes!)
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(slideW * renderScale);
    canvas.height = Math.round(slideH * renderScale);
    const ctx = canvas.getContext('2d')!;
    ctx.scale(renderScale, renderScale);

    // Clean slide background + subtle accent bar
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, slideW, slideH);
    ctx.fillStyle = '#2563eb';
    ctx.fillRect(0, 0, slideW, 6);

    // Draw embedded images cleanly on right (or centered if no text)
    if (slideImages.length > 0) {
      const maxW = paragraphs.length > 0 ? slideW * 0.42 : slideW * 0.80;
      const maxH = slideH * 0.68;
      slideImages.forEach((img, idx) => {
        const sc = Math.min(maxW / Math.max(1, img.naturalWidth), maxH / Math.max(1, img.naturalHeight));
        const w = img.naturalWidth * sc;
        const h = img.naturalHeight * sc;
        const x = paragraphs.length > 0 ? slideW - w - 32 : (slideW - w) * 0.5;
        const y = 74 + idx * 24;
        ctx.drawImage(img, x, y, w, h);
      });
    }

    // Draw typography
    let curY = 44;
    const textMaxW = slideImages.length > 0 ? slideW * 0.50 : slideW - 80;
    ctx.textBaseline = 'top';
    paragraphs.forEach((para, idx) => {
      if (curY > slideH - 36) return;
      const isHeading = idx === 0;
      const fontSize = isHeading ? 24 : 14;
      ctx.font = `${isHeading ? '700' : '400'} ${fontSize}px ${DOC_FONT_FAMILY}`;
      ctx.fillStyle = isHeading ? '#0f172a' : '#334155';
      const lines = measureWrappedLines(ctx, isHeading ? para : `• ${para}`, textMaxW);
      for (const line of lines) {
        if (curY > slideH - 32) break;
        ctx.fillText(line, 40, curY);
        curY += fontSize * 1.48;
      }
      if (isHeading) {
        ctx.strokeStyle = '#e2e8f0';
        ctx.lineWidth = 1;
        ctx.beginPath();
        ctx.moveTo(40, curY + 4);
        ctx.lineTo(40 + textMaxW, curY + 4);
        ctx.stroke();
        curY += 18;
      } else {
        curY += 6;
      }
    });

    // Slide number footer
    ctx.font = `500 10px ${DOC_FONT_FAMILY}`;
    ctx.fillStyle = '#94a3b8';
    ctx.fillText(`${sIdx + 1} / ${slidePaths.length}`, slideW - 54, slideH - 22);

    const pngBytes = await canvasToPngBytes(canvas);
    const pngImg = await pdfDoc.embedPng(pngBytes);
    const pdfPage = pdfDoc.addPage([slideW, slideH]);
    pdfPage.drawImage(pngImg, { x: 0, y: 0, width: slideW, height: slideH });

    pages.push({
      id: uid(),
      widthPt: slideW,
      heightPt: slideH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      pdfFileName,
      pdfPageIndex: sIdx,
      strokes: [],
      images: [],
      textBoxes: [],
      maskTapes: [],
      recognizedText: paragraphs.join('\n'),
    });
  }

  if (pages.length === 0) {
    pdfDoc.addPage([slideW, slideH]);
    pages.push({
      id: uid(),
      widthPt: slideW,
      heightPt: slideH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      pdfFileName,
      pdfPageIndex: 0,
      strokes: [],
      images: [],
      textBoxes: [],
      maskTapes: [],
    });
  }

  const pdfBytes = await pdfDoc.save();
  const ab = pdfBytes.buffer.slice(pdfBytes.byteOffset, pdfBytes.byteOffset + pdfBytes.byteLength) as ArrayBuffer;
  await NoteStorage.saveBlob(pdfFileName, ab);

  const now = Date.now();
  const nb: Notebook = {
    id: uid(),
    title: stripExt(file.name),
    createdAt: now,
    updatedAt: now,
    defaultPaperSize: 'A4',
    defaultOrientation: 'LANDSCAPE',
    defaultTemplate: 'BLANK',
    defaultBackgroundColor: 'WHITE',
    folderName,
    isPinned: false,
    coverTemplate: null,
    pages,
  };
  await NoteStorage.saveNotebook(nb);
  return nb;
}

async function importDocxAsPdfNotebook(file: File, folderName: string): Promise<Notebook> {
  const buf = await file.arrayBuffer();
  const zip = await JSZip.loadAsync(buf);
  const parser = new DOMParser();

  const docEntry = zip.file('word/document.xml');
  if (!docEntry) throw new Error('word/document.xml が見つかりません');
  const xmlStr = await docEntry.async('string');
  const doc = parser.parseFromString(xmlStr, 'application/xml');

  const paragraphs: { text: string; isHeading: boolean; level: number }[] = [];
  const pNodes = Array.from(doc.getElementsByTagName('*')).filter((el) => el.localName === 'p');
  for (const pNode of pNodes) {
    const tNodes = Array.from(pNode.getElementsByTagName('*')).filter((el) => el.localName === 't');
    const text = tNodes.map((t) => t.textContent || '').join('').trim();
    if (!text) continue;
    const styleEl = Array.from(pNode.getElementsByTagName('*')).find((el) => el.localName === 'pStyle');
    const styleVal = (styleEl?.getAttribute('w:val') || styleEl?.getAttribute('val') || '').toLowerCase();
    const isTitle = styleVal.includes('title') || styleVal === 'heading1' || styleVal === '1';
    const isHeading = isTitle || styleVal.includes('heading') || styleVal.includes('見出し');
    paragraphs.push({ text, isHeading, level: isTitle ? 1 : isHeading ? 2 : 0 });
  }

  // Load embedded images from word/media/*
  const embeddedImgs: HTMLImageElement[] = [];
  const mediaPaths = Object.keys(zip.files).filter((p) => /^word\/media\/.+\.(png|jpe?g|webp|gif|bmp)$/i.test(p));
  for (const mp of mediaPaths.slice(0, 12)) {
    const ext = getExt(mp) || 'png';
    const base64 = await zip.file(mp)!.async('base64');
    const img = await loadImageElement(`data:${mimeFromExt(ext)};base64,${base64}`);
    if (img) embeddedImgs.push(img);
  }

  const pageW = 595;
  const pageH = 842;
  const marginX = 52;
  const marginTop = 56;
  const marginBottom = 56;
  const contentW = pageW - marginX * 2;
  const renderScale = 2.2;

  const pdfDoc = await PDFDocument.create();
  const pdfFileName = `docx_${uid()}.pdf`;
  const pages: PageData[] = [];

  const createBlankCanvas = () => {
    const c = document.createElement('canvas');
    c.width = Math.round(pageW * renderScale);
    c.height = Math.round(pageH * renderScale);
    const ctx = c.getContext('2d')!;
    ctx.scale(renderScale, renderScale);
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, pageW, pageH);
    ctx.textBaseline = 'top';
    return { canvas: c, ctx };
  };

  let cur = createBlankCanvas();
  let curY = marginTop;
  let curTexts: string[] = [];
  let pageCount = 0;

  const commitPage = async () => {
    // Subtle page number footer
    cur.ctx.font = `400 9.5px ${DOC_FONT_FAMILY}`;
    cur.ctx.fillStyle = '#94a3b8';
    cur.ctx.fillText(`${pageCount + 1}`, pageW * 0.5 - 4, pageH - 28);

    const pngBytes = await canvasToPngBytes(cur.canvas);
    const pngImg = await pdfDoc.embedPng(pngBytes);
    const pdfPage = pdfDoc.addPage([pageW, pageH]);
    pdfPage.drawImage(pngImg, { x: 0, y: 0, width: pageW, height: pageH });

    pages.push({
      id: uid(),
      widthPt: pageW,
      heightPt: pageH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      pdfFileName,
      pdfPageIndex: pageCount,
      strokes: [],
      images: [],
      textBoxes: [],
      maskTapes: [],
      recognizedText: curTexts.join('\n'),
    });
    pageCount++;
    cur = createBlankCanvas();
    curY = marginTop;
    curTexts = [];
  };

  for (const para of paragraphs) {
    const fontSize = para.level === 1 ? 18 : para.level === 2 ? 15 : 11.5;
    const weight = para.isHeading ? '700' : '400';
    cur.ctx.font = `${weight} ${fontSize}px ${DOC_FONT_FAMILY}`;
    cur.ctx.fillStyle = para.isHeading ? '#0f172a' : '#1e293b';
    const lineH = fontSize * 1.58;
    const lines = measureWrappedLines(cur.ctx, para.text, contentW);

    if (para.isHeading && curY > marginTop + 8) {
      curY += 8;
    }

    for (const line of lines) {
      if (curY + lineH > pageH - marginBottom) {
        await commitPage();
        cur.ctx.font = `${weight} ${fontSize}px ${DOC_FONT_FAMILY}`;
        cur.ctx.fillStyle = para.isHeading ? '#0f172a' : '#1e293b';
      }
      cur.ctx.fillText(line, marginX, curY);
      curY += lineH;
    }
    curTexts.push(para.text);
    curY += para.isHeading ? 8 : 6;
  }

  // Draw embedded images inline after text (auto-paginating)
  for (const img of embeddedImgs) {
    const sc = Math.min(contentW / Math.max(1, img.naturalWidth), 320 / Math.max(1, img.naturalHeight));
    const w = img.naturalWidth * sc;
    const h = img.naturalHeight * sc;
    if (curY + h > pageH - marginBottom && curY > marginTop + 10) {
      await commitPage();
    }
    cur.ctx.drawImage(img, (pageW - w) * 0.5, curY, w, h);
    curY += h + 18;
  }

  if (curTexts.length > 0 || embeddedImgs.length > 0 || pages.length === 0) {
    await commitPage();
  }

  const pdfBytes = await pdfDoc.save();
  const ab = pdfBytes.buffer.slice(pdfBytes.byteOffset, pdfBytes.byteOffset + pdfBytes.byteLength) as ArrayBuffer;
  await NoteStorage.saveBlob(pdfFileName, ab);

  const now = Date.now();
  const nb: Notebook = {
    id: uid(),
    title: stripExt(file.name),
    createdAt: now,
    updatedAt: now,
    defaultPaperSize: 'A4',
    defaultOrientation: 'PORTRAIT',
    defaultTemplate: 'BLANK',
    defaultBackgroundColor: 'WHITE',
    folderName,
    isPinned: false,
    coverTemplate: null,
    pages,
  };
  await NoteStorage.saveNotebook(nb);
  return nb;
}
