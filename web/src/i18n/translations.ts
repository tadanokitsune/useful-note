import type { AppLanguage } from '../types/models';
import { SharedEngine } from '../engine/SharedBridge';

export const APP_LANGUAGE_LIST: { id: AppLanguage; label: string }[] = [
  { id: 'SYSTEM', label: '自動 / Auto' },
  { id: 'JA', label: '日本語' },
  { id: 'EN', label: 'English' },
  { id: 'ZH_CN', label: '简体中文' },
  { id: 'ZH_TW', label: '繁體中文' },
  { id: 'KO', label: '한국어' },
  { id: 'ES', label: 'Español' },
  { id: 'FR', label: 'Français' },
  { id: 'DE', label: 'Deutsch' },
];

const cache = new Map<string, Record<string, string>>();

export function getTranslator(lang: AppLanguage | undefined): (key: string) => string {
  const code = lang || 'SYSTEM';
  let dict = cache.get(code);
  if (!dict) {
    dict = SharedEngine.getTranslations(code);
    cache.set(code, dict);
  }
  const activeDict = dict;
  return (key: string) => activeDict[key] ?? key;
}
