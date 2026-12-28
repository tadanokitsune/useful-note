/**
 * Lazy-loaded on-device Web OCR powered by Tesseract.js (Japanese + English).
 * Loaded dynamically only when the user invokes OCR so initial app load stays fast.
 */
export async function recognizeCanvasTextJaEn(
  imageSource: string | HTMLCanvasElement,
  onProgress?: (label: string) => void
): Promise<string> {
  onProgress?.('OCRエンジンを読み込んでいます...');
  const Tesseract = await import('tesseract.js');
  const result = await Tesseract.recognize(imageSource, 'jpn+eng', {
    logger: (m) => {
      if (m.status === 'recognizing text') {
        onProgress?.(`文字認識中... ${Math.round((m.progress || 0) * 100)}%`);
      } else if (m.status === 'loading language traineddata') {
        onProgress?.(`日本語モデル読込中... ${Math.round((m.progress || 0) * 100)}%`);
      }
    },
  });
  return (result.data.text || '').trim();
}
