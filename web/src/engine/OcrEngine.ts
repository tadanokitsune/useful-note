import type { AppLanguage } from '../types/models';

export const OCR_LANG_MAP: Record<AppLanguage, string> = {
  SYSTEM: 'jpn+eng',
  JA: 'jpn+eng',
  EN: 'eng',
  ZH_CN: 'chi_sim+eng',
  ZH_TW: 'chi_tra+eng',
  KO: 'kor+eng',
  ES: 'spa+eng',
  FR: 'fra+eng',
  DE: 'deu+eng',
};

/**
 * Lazy-loaded on-device Web OCR powered by Tesseract.js supporting major global languages
 * (Japanese, English, Simplified/Traditional Chinese, Korean, Spanish, French, German).
 */
export async function recognizeCanvasText(
  imageSource: string | HTMLCanvasElement,
  language: AppLanguage = 'SYSTEM',
  onProgress?: (label: string) => void
): Promise<string> {
  const tessLang = OCR_LANG_MAP[language] || 'jpn+eng';
  onProgress?.('OCRエンジンを読み込んでいます...');
  const Tesseract = await import('tesseract.js');
  const result = await Tesseract.recognize(imageSource, tessLang, {
    logger: (m) => {
      if (m.status === 'recognizing text') {
        onProgress?.(`文字認識中 (${tessLang})... ${Math.round((m.progress || 0) * 100)}%`);
      } else if (m.status === 'loading language traineddata') {
        onProgress?.(`言語データ読込中 (${tessLang})... ${Math.round((m.progress || 0) * 100)}%`);
      }
    },
  });
  return (result.data.text || '').trim();
}
