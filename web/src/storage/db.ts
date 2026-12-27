import type { AppPreferences, Notebook, PageData, StickerItem } from '../types/models';
import { SharedEngine } from '../engine/SharedBridge';

const DB_NAME = 'usefulnote-web-db';
const DB_VERSION = 1;

const STORE_NOTEBOOKS = 'notebooks';
const STORE_BLOBS = 'blobs'; // PDFs & pasted images keyed by fileName
const STORE_META = 'meta'; // preferences, stickers

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NOTEBOOKS)) {
        db.createObjectStore(STORE_NOTEBOOKS, { keyPath: 'id' });
      }
      if (!db.objectStoreNames.contains(STORE_BLOBS)) {
        db.createObjectStore(STORE_BLOBS);
      }
      if (!db.objectStoreNames.contains(STORE_META)) {
        db.createObjectStore(STORE_META);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbGet<T>(storeName: string, key: IDBValidKey): Promise<T | undefined> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readonly');
    const req = tx.objectStore(storeName).get(key);
    req.onsuccess = () => resolve(req.result as T | undefined);
    req.onerror = () => reject(req.error);
  });
}

async function idbGetAll<T>(storeName: string): Promise<T[]> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readonly');
    const req = tx.objectStore(storeName).getAll();
    req.onsuccess = () => resolve((req.result as T[]) || []);
    req.onerror = () => reject(req.error);
  });
}

async function idbPut(storeName: string, value: unknown, key?: IDBValidKey): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readwrite');
    const store = tx.objectStore(storeName);
    if (key !== undefined) store.put(value, key);
    else store.put(value);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

async function idbDelete(storeName: string, key: IDBValidKey): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readwrite');
    tx.objectStore(storeName).delete(key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export const NoteStorage = {
  async listNotebooks(): Promise<Notebook[]> {
    const list = await idbGetAll<Notebook>(STORE_NOTEBOOKS);
    return list.sort((a, b) => {
      if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
      return (b.updatedAt || 0) - (a.updatedAt || 0);
    });
  },

  async saveNotebook(nb: Notebook): Promise<void> {
    await idbPut(STORE_NOTEBOOKS, { ...nb, updatedAt: Date.now() });
  },

  async deleteNotebook(id: string): Promise<void> {
    await idbDelete(STORE_NOTEBOOKS, id);
  },

  async saveBlob(key: string, data: ArrayBuffer | string): Promise<void> {
    await idbPut(STORE_BLOBS, data, key);
  },

  async getBlob(key: string): Promise<ArrayBuffer | string | undefined> {
    return idbGet<ArrayBuffer | string>(STORE_BLOBS, key);
  },

  async loadPreferences(): Promise<AppPreferences> {
    const defaults = SharedEngine.defaultPreferences();
    const saved = await idbGet<Partial<AppPreferences>>(STORE_META, 'preferences');
    if (!saved) return defaults;
    return {
      ...defaults,
      ...saved,
      stabilization: { ...defaults.stabilization, ...(saved.stabilization || {}) },
      penStabilizations: { ...(defaults.penStabilizations || {}), ...(saved.penStabilizations || {}) },
      penBarConfigs: { ...(defaults.penBarConfigs || {}), ...(saved.penBarConfigs || {}) },
    };
  },

  async savePreferences(prefs: AppPreferences): Promise<void> {
    await idbPut(STORE_META, prefs, 'preferences');
  },

  async loadStickers(): Promise<StickerItem[]> {
    const saved = await idbGet<StickerItem[]>(STORE_META, 'stickers');
    if (saved && saved.length > 0) return saved;
    const defaults = SharedEngine.defaultStickers();
    await idbPut(STORE_META, defaults, 'stickers');
    return defaults;
  },

  async saveStickers(stickers: StickerItem[]): Promise<void> {
    await idbPut(STORE_META, stickers, 'stickers');
  },

  /**
   * Conflict-safe page-level & item-level merge (matches Android CloudSyncManager algorithm)
   * so Android <-> Web bidirectional sync never overwrites each other's strokes.
   */
  mergeNotebooksConflictSafe(localNb: Notebook, remoteNb: Notebook): Notebook {
    const pageMap = new Map<string, PageData>();
    for (const p of localNb.pages) pageMap.set(p.id, p);
    const mergedPages: PageData[] = [];
    const seen = new Set<string>();

    const baseOrder = remoteNb.updatedAt >= localNb.updatedAt ? remoteNb.pages : localNb.pages;
    const otherMap = new Map<string, PageData>();
    for (const p of remoteNb.updatedAt >= localNb.updatedAt ? localNb.pages : remoteNb.pages) {
      otherMap.set(p.id, p);
    }

    for (const p of baseOrder) {
      seen.add(p.id);
      const other = otherMap.get(p.id);
      if (!other) {
        mergedPages.push(p);
      } else {
        const strokeMap = new Map(other.strokes.map((s) => [s.id, s]));
        for (const s of p.strokes) strokeMap.set(s.id, s);
        const imgMap = new Map(other.images.map((im) => [im.id, im]));
        for (const im of p.images) imgMap.set(im.id, im);
        const tbMap = new Map(other.textBoxes.map((t) => [t.id, t]));
        for (const t of p.textBoxes) tbMap.set(t.id, t);
        const tapeMap = new Map(other.maskTapes.map((t) => [t.id, t]));
        for (const t of p.maskTapes) tapeMap.set(t.id, t);
        mergedPages.push({
          ...p,
          strokes: Array.from(strokeMap.values()),
          images: Array.from(imgMap.values()),
          textBoxes: Array.from(tbMap.values()),
          maskTapes: Array.from(tapeMap.values()),
          recognizedText: p.recognizedText || other.recognizedText,
          bookmarkLabel: p.bookmarkLabel || other.bookmarkLabel,
        });
      }
    }
    for (const [id, p] of otherMap.entries()) {
      if (!seen.has(id)) mergedPages.push(p);
    }

    const newer = remoteNb.updatedAt >= localNb.updatedAt ? remoteNb : localNb;
    return {
      ...newer,
      updatedAt: Math.max(localNb.updatedAt, remoteNb.updatedAt),
      pages: mergedPages,
    };
  },

  /**
   * Bidirectional sync with any cloud-synced local folder (Google Drive / OneDrive / iCloud Drive)
   * via Browser File System Access API.
   */
  async syncWithCloudFolder(): Promise<{ uploaded: number; downloaded: number; merged: number; folderName: string }> {
    const picker = (window as unknown as { showDirectoryPicker?: (opts?: unknown) => Promise<FileSystemDirectoryHandle> })
      .showDirectoryPicker;
    if (!picker) {
      throw new Error('このブラウザはフォルダ直接同期に未対応です（Chrome / Edge / PCブラウザ推奨、その他はバックアップ書き出し/復元をご利用ください）');
    }
    const dirHandle = await picker({ mode: 'readwrite' });
    const localList = await this.listNotebooks();
    const localMap = new Map(localList.map((n) => [n.id, n]));
    let uploaded = 0;
    let downloaded = 0;
    let merged = 0;

    // 1. Read remote JSON files
    const remoteIds = new Set<string>();
    for await (const [name, handle] of (dirHandle as unknown as AsyncIterable<[string, FileSystemHandle]>)) {
      if (handle.kind === 'file' && name.endsWith('.json') && name.startsWith('notebook_')) {
        try {
          const file = await (handle as FileSystemFileHandle).getFile();
          const remoteNb = JSON.parse(await file.text()) as Notebook;
          if (!remoteNb.id) continue;
          remoteIds.add(remoteNb.id);
          const localNb = localMap.get(remoteNb.id);
          if (!localNb) {
            await this.saveNotebook(remoteNb);
            localMap.set(remoteNb.id, remoteNb);
            downloaded++;
          } else if (remoteNb.updatedAt !== localNb.updatedAt) {
            const combined = this.mergeNotebooksConflictSafe(localNb, remoteNb);
            await this.saveNotebook(combined);
            localMap.set(combined.id, combined);
            const fh = await dirHandle.getFileHandle(name, { create: true });
            const writable = await fh.createWritable();
            await writable.write(JSON.stringify(combined, null, 2));
            await writable.close();
            merged++;
          }
        } catch {
          // skip unreadable file
        }
      }
    }

    // 2. Upload local-only notebooks
    for (const nb of localMap.values()) {
      if (!remoteIds.has(nb.id)) {
        const fh = await dirHandle.getFileHandle(`notebook_${nb.id}.json`, { create: true });
        const writable = await fh.createWritable();
        await writable.write(JSON.stringify(nb, null, 2));
        await writable.close();
        uploaded++;
      }
    }

    return { uploaded, downloaded, merged, folderName: dirHandle.name };
  },

  async exportBackupJson(): Promise<string> {
    const notebooks = await this.listNotebooks();
    const preferences = await this.loadPreferences();
    const stickers = await this.loadStickers();
    return JSON.stringify(
      {
        version: 2,
        exportedAt: Date.now(),
        notebooks,
        preferences,
        stickers,
      },
      null,
      2
    );
  },

  async importBackupJson(jsonText: string): Promise<number> {
    const parsed = JSON.parse(jsonText) as {
      notebooks?: Notebook[];
      preferences?: AppPreferences;
      stickers?: StickerItem[];
      id?: string;
      pages?: PageData[];
    };
    let count = 0;
    if (Array.isArray(parsed.notebooks)) {
      for (const nb of parsed.notebooks) {
        if (nb.id && Array.isArray(nb.pages)) {
          await this.saveNotebook(nb);
          count++;
        }
      }
      if (parsed.preferences) await this.savePreferences(parsed.preferences);
      if (parsed.stickers) await this.saveStickers(parsed.stickers);
    } else if (parsed.id && Array.isArray(parsed.pages)) {
      // Single Android notebook.json direct import!
      await this.saveNotebook(parsed as unknown as Notebook);
      count = 1;
    }
    return count;
  },
};
