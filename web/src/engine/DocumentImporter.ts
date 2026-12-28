import JSZip from 'jszip';
import type { Notebook, PageData, PastedImage, TextBoxItem } from '../types/models';
import { uid } from '../types/models';
import { NoteStorage } from '../storage/db';
import { importPdfFile } from './PdfEngine';

const IMAGE_EXTS = new Set(['png', 'jpg', 'jpeg', 'webp', 'gif', 'bmp']);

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

function loadImageSize(dataUrl: string): Promise<{ width: number; height: number }> {
  return new Promise((resolve) => {
    const img = new Image();
    img.onload = () => resolve({ width: img.naturalWidth || 595, height: img.naturalHeight || 842 });
    img.onerror = () => resolve({ width: 595, height: 842 });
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

/**
 * Unified document uploader supporting PDF, Images (PNG/JPG/WebP/GIF), PPTX, and DOCX.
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
    return importPptxAsNotebook(file, folderName);
  }
  if (ext === 'docx' || file.type === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document') {
    return importDocxAsNotebook(file, folderName);
  }
  throw new Error(`未対応のファイル形式です: .${ext || 'unknown'} (PDF / 画像 / PPTX / DOCX に対応)`);
}

async function importImageAsNotebook(file: File, folderName: string): Promise<Notebook> {
  const dataUrl = await readFileAsDataUrl(file);
  const { width, height } = await loadImageSize(dataUrl);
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

async function importPptxAsNotebook(file: File, folderName: string): Promise<Notebook> {
  const buf = await file.arrayBuffer();
  const zip = await JSZip.loadAsync(buf);
  const parser = new DOMParser();

  // Discover slides in numeric order (ppt/slides/slide1.xml, slide2.xml, ...)
  const slidePaths = Object.keys(zip.files)
    .filter((p) => /^ppt\/slides\/slide\d+\.xml$/i.test(p))
    .sort((a, b) => {
      const na = parseInt(a.match(/slide(\d+)\.xml/i)?.[1] || '0', 10);
      const nb = parseInt(b.match(/slide(\d+)\.xml/i)?.[1] || '0', 10);
      return na - nb;
    });

  const slideW = 792;
  const slideH = 446; // 16:9 widescreen slide in pt
  const pages: PageData[] = [];

  for (const slidePath of slidePaths) {
    const xmlStr = await zip.file(slidePath)!.async('string');
    const doc = parser.parseFromString(xmlStr, 'application/xml');

    // Extract text paragraphs from DrawingML (<a:p> -> <a:t>)
    const paragraphs: string[] = [];
    const pNodes = Array.from(doc.getElementsByTagName('*')).filter((el) => el.localName === 'p');
    for (const pNode of pNodes) {
      const tNodes = Array.from(pNode.getElementsByTagName('*')).filter((el) => el.localName === 't');
      const line = tNodes.map((t) => t.textContent || '').join('').trim();
      if (line) paragraphs.push(line);
    }

    // Extract embedded images via slide _rels
    const images: PastedImage[] = [];
    const slideFile = slidePath.split('/').pop()!;
    const relsPath = `ppt/slides/_rels/${slideFile}.rels`;
    const relsEntry = zip.file(relsPath);
    if (relsEntry) {
      const relsXml = await relsEntry.async('string');
      const relsDoc = parser.parseFromString(relsXml, 'application/xml');
      const rels = Array.from(relsDoc.getElementsByTagName('*')).filter((el) => el.localName === 'Relationship');
      let imgIdx = 0;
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
        const dataUrl = `data:${mimeFromExt(ext)};base64,${base64}`;
        const dim = await loadImageSize(dataUrl);
        const fn = `pptx_img_${uid()}.${ext}`;
        await NoteStorage.saveBlob(fn, dataUrl);
        const maxW = paragraphs.length > 0 ? slideW * 0.42 : slideW * 0.78;
        const maxH = slideH * 0.65;
        const scale = Math.min(maxW / Math.max(1, dim.width), maxH / Math.max(1, dim.height));
        const w = Math.round(dim.width * scale);
        const h = Math.round(dim.height * scale);
        images.push({
          id: uid(),
          fileName: fn,
          x: paragraphs.length > 0 ? slideW - w - 28 : (slideW - w) * 0.5,
          y: 74 + imgIdx * 24,
          width: w,
          height: h,
          zIndex: imgIdx,
        });
        imgIdx++;
        if (imgIdx >= 4) break;
      }
    }

    const textBoxes: TextBoxItem[] = [];
    let curY = 36;
    const textMaxW = images.length > 0 ? slideW * 0.50 : slideW - 72;
    paragraphs.forEach((para, idx) => {
      if (curY > slideH - 36) return;
      const isHeading = idx === 0;
      const fontSize = isHeading ? 22 : 14;
      const wrapped = wrapTextToWidth(para, textMaxW, fontSize);
      textBoxes.push({
        id: uid(),
        text: wrapped,
        x: 36,
        y: curY,
        fontSizePt: fontSize,
        colorArgb: isHeading ? (0xff0f172a | 0) : (0xff334155 | 0),
        maxWidthPt: textMaxW,
        zIndex: 10 + idx,
      });
      const lineCount = wrapped.split('\n').length;
      curY += lineCount * (fontSize * 1.45) + (isHeading ? 16 : 8);
    });

    pages.push({
      id: uid(),
      widthPt: slideW,
      heightPt: slideH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      strokes: [],
      images,
      textBoxes,
      maskTapes: [],
      recognizedText: paragraphs.join('\n'),
    });
  }

  if (pages.length === 0) {
    pages.push({
      id: uid(),
      widthPt: slideW,
      heightPt: slideH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      strokes: [],
      images: [],
      textBoxes: [],
      maskTapes: [],
    });
  }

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

async function importDocxAsNotebook(file: File, folderName: string): Promise<Notebook> {
  const buf = await file.arrayBuffer();
  const zip = await JSZip.loadAsync(buf);
  const parser = new DOMParser();

  const docEntry = zip.file('word/document.xml');
  if (!docEntry) throw new Error('word/document.xml が見つかりません');
  const xmlStr = await docEntry.async('string');
  const doc = parser.parseFromString(xmlStr, 'application/xml');

  const paragraphs: { text: string; isHeading: boolean }[] = [];
  const pNodes = Array.from(doc.getElementsByTagName('*')).filter((el) => el.localName === 'p');
  for (const pNode of pNodes) {
    const tNodes = Array.from(pNode.getElementsByTagName('*')).filter((el) => el.localName === 't');
    const text = tNodes.map((t) => t.textContent || '').join('').trim();
    if (!text) continue;
    const styleEl = Array.from(pNode.getElementsByTagName('*')).find((el) => el.localName === 'pStyle');
    const styleVal = (styleEl?.getAttribute('w:val') || styleEl?.getAttribute('val') || '').toLowerCase();
    const isHeading = styleVal.includes('heading') || styleVal.includes('title') || styleVal.includes('見出し');
    paragraphs.push({ text, isHeading });
  }

  // Extract any embedded images from word/media/*
  const embeddedImages: { fileName: string; width: number; height: number }[] = [];
  const mediaPaths = Object.keys(zip.files).filter((p) => /^word\/media\/.+\.(png|jpe?g|webp|gif|bmp)$/i.test(p));
  for (const mp of mediaPaths.slice(0, 12)) {
    const ext = getExt(mp) || 'png';
    const base64 = await zip.file(mp)!.async('base64');
    const dataUrl = `data:${mimeFromExt(ext)};base64,${base64}`;
    const dim = await loadImageSize(dataUrl);
    const fn = `docx_img_${uid()}.${ext}`;
    await NoteStorage.saveBlob(fn, dataUrl);
    embeddedImages.push({ fileName: fn, width: dim.width, height: dim.height });
  }

  const pageW = 595;
  const pageH = 842;
  const marginX = 48;
  const marginTop = 52;
  const marginBottom = 52;
  const contentW = pageW - marginX * 2;

  const pages: PageData[] = [];
  let curTextBoxes: TextBoxItem[] = [];
  let curTextList: string[] = [];
  let curY = marginTop;

  const flushPage = (imgs: PastedImage[] = []) => {
    pages.push({
      id: uid(),
      widthPt: pageW,
      heightPt: pageH,
      template: 'BLANK',
      backgroundColor: 'WHITE',
      strokes: [],
      images: imgs,
      textBoxes: curTextBoxes,
      maskTapes: [],
      recognizedText: curTextList.join('\n'),
    });
    curTextBoxes = [];
    curTextList = [];
    curY = marginTop;
  };

  paragraphs.forEach((p, idx) => {
    const fontSize = p.isHeading ? 18 : 13;
    const wrapped = wrapTextToWidth(p.text, contentW, fontSize);
    const blockH = wrapped.split('\n').length * (fontSize * 1.48) + (p.isHeading ? 14 : 8);
    if (curY + blockH > pageH - marginBottom && curTextBoxes.length > 0) {
      flushPage();
    }
    curTextBoxes.push({
      id: uid(),
      text: wrapped,
      x: marginX,
      y: curY,
      fontSizePt: fontSize,
      colorArgb: p.isHeading ? (0xff0f172a | 0) : (0xff1e293b | 0),
      maxWidthPt: contentW,
      zIndex: 10 + idx,
    });
    curTextList.push(p.text);
    curY += blockH;
  });

  if (curTextBoxes.length > 0 || pages.length === 0) {
    flushPage();
  }

  // Append embedded images cleanly on dedicated or trailing space
  if (embeddedImages.length > 0) {
    let imgY = marginTop;
    let imgBatch: PastedImage[] = [];
    for (const im of embeddedImages) {
      const scale = Math.min(contentW / Math.max(1, im.width), 300 / Math.max(1, im.height));
      const w = Math.round(im.width * scale);
      const h = Math.round(im.height * scale);
      if (imgY + h > pageH - marginBottom && imgBatch.length > 0) {
        pages.push({
          id: uid(),
          widthPt: pageW,
          heightPt: pageH,
          template: 'BLANK',
          backgroundColor: 'WHITE',
          strokes: [],
          images: imgBatch,
          textBoxes: [],
          maskTapes: [],
        });
        imgBatch = [];
        imgY = marginTop;
      }
      imgBatch.push({
        id: uid(),
        fileName: im.fileName,
        x: (pageW - w) * 0.5,
        y: imgY,
        width: w,
        height: h,
        zIndex: imgBatch.length,
      });
      imgY += h + 20;
    }
    if (imgBatch.length > 0) {
      pages.push({
        id: uid(),
        widthPt: pageW,
        heightPt: pageH,
        template: 'BLANK',
        backgroundColor: 'WHITE',
        strokes: [],
        images: imgBatch,
        textBoxes: [],
        maskTapes: [],
      });
    }
  }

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

function wrapTextToWidth(text: string, maxWidthPt: number, fontSizePt: number): string {
  const approxCharW = fontSizePt * 0.85;
  const maxChars = Math.max(10, Math.floor(maxWidthPt / approxCharW));
  const out: string[] = [];
  for (const rawLine of text.split('\n')) {
    let cur = '';
    for (const ch of rawLine) {
      cur += ch;
      if (cur.length >= maxChars) {
        out.push(cur);
        cur = '';
      }
    }
    if (cur) out.push(cur);
  }
  return out.join('\n');
}
