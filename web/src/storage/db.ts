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
    const prefs = await this.loadPreferences();
    await this.savePreferences({
      ...prefs,
      deletedNotebookIds: {
        ...(prefs.deletedNotebookIds || {}),
        [id]: Date.now(),
      },
    });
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
   * Bidirectional sync 100% compatible with Android CloudSyncManager.kt layout:
   *   <selected>/UsefulNoteSync/
   *     manifest.json
   *     notebooks/<notebookId>/
   *       notebook.json
   *       <pdfFileName>.pdf
   *       assets/<imageFileName>
   * Also supports selecting `UsefulNoteSync` directly.
   */
  async syncWithCloudFolder(forcePickFolder = false): Promise<{
    uploaded: number;
    downloaded: number;
    merged: number;
    deleted: number;
    mergedFolders: string[];
    folderName: string;
    syncedAt: number;
    summary: string;
  }> {
    if (!forcePickFolder) {
      const targetKind = await idbGet<string>(STORE_META, 'cloudSyncTargetKind');
      if (targetKind === 'file') {
        return this.syncWithSingleFile('saved');
      }
    }

    const picker = (
      window as unknown as {
        showDirectoryPicker?: (opts?: unknown) => Promise<FileSystemDirectoryHandle>;
      }
    ).showDirectoryPicker;
    if (!picker) {
      throw new Error(
        'このブラウザはフォルダ直接同期に未対応です（PC版 Chrome / Edge を推奨。Safari等はバックアップ書き出し/復元をご利用ください）'
      );
    }

    type PermHandle = FileSystemDirectoryHandle & {
      queryPermission?: (opts: { mode: string }) => Promise<string>;
      requestPermission?: (opts: { mode: string }) => Promise<string>;
    };

    let rootHandle: FileSystemDirectoryHandle | null = null;
    if (!forcePickFolder) {
      try {
        const saved = await idbGet<PermHandle>(STORE_META, 'cloudSyncDirHandle');
        if (saved) {
          let perm = saved.queryPermission ? await saved.queryPermission({ mode: 'readwrite' }) : 'granted';
          if (perm !== 'granted' && saved.requestPermission) {
            perm = await saved.requestPermission({ mode: 'readwrite' });
          }
          if (perm === 'granted') {
            rootHandle = saved;
          }
        }
      } catch {
        rootHandle = null;
      }
    }
    if (!rootHandle) {
      rootHandle = await picker({ mode: 'readwrite' });
      try {
        await idbPut(STORE_META, rootHandle, 'cloudSyncDirHandle');
        await idbPut(STORE_META, 'folder', 'cloudSyncTargetKind');
      } catch {
        // Ignore if browser restricts storing handles
      }
    }

    const arrayBufferToDataUrl = (buf: ArrayBuffer, mime: string): Promise<string> =>
      new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(reader.result as string);
        reader.onerror = () => reject(reader.error);
        reader.readAsDataURL(new Blob([buf], { type: mime }));
      });

    const dataUrlToBlob = async (dataUrl: string): Promise<Blob> => {
      const res = await fetch(dataUrl);
      return res.blob();
    };

    const guessImageMime = (name: string): string => {
      const lower = name.toLowerCase();
      if (lower.endsWith('.jpg') || lower.endsWith('.jpeg')) return 'image/jpeg';
      if (lower.endsWith('.webp')) return 'image/webp';
      return 'image/png';
    };

    const hasSubdir = async (dir: FileSystemDirectoryHandle, name: string): Promise<boolean> => {
      try {
        await dir.getDirectoryHandle(name, { create: false });
        return true;
      } catch {
        return false;
      }
    };

    // Resolve sync directory (supports picking parent folder, UfulNoteSync, or legacy UsefulNoteSync)
    let syncDir: FileSystemDirectoryHandle;
    if (
      rootHandle.name === 'UfulNoteSync' ||
      rootHandle.name === 'UsefulNoteSync' ||
      (await hasSubdir(rootHandle, 'notebooks'))
    ) {
      syncDir = rootHandle;
    } else if (await hasSubdir(rootHandle, 'UsefulNoteSync')) {
      syncDir = await rootHandle.getDirectoryHandle('UsefulNoteSync', { create: false });
    } else {
      syncDir = await rootHandle.getDirectoryHandle('UfulNoteSync', { create: true });
    }

    const notebooksDir = await syncDir.getDirectoryHandle('notebooks', { create: true });

    // 1. Read & merge manifest.json (folder list + deletion tombstones) + any existing UfulNoteSync.json bridge
    const prefs = await this.loadPreferences();
    let remoteFolders: string[] = [];
    let remoteDeletedNotebooks: Record<string, number> = {};
    try {
      const mfHandle = await syncDir.getFileHandle('manifest.json', { create: false });
      const mfText = await (await mfHandle.getFile()).text();
      const mf = JSON.parse(mfText) as {
        folders?: string[];
        deletedNotebooks?: Record<string, number>;
      };
      if (Array.isArray(mf.folders)) remoteFolders = mf.folders;
      if (mf.deletedNotebooks && typeof mf.deletedNotebooks === 'object') {
        remoteDeletedNotebooks = mf.deletedNotebooks;
      }
    } catch {
      // manifest not yet created
    }

    type BridgeArchive = {
      formatVersion?: number;
      updatedAtEpochMs?: number;
      folders?: string[];
      deletedNotebooks?: Record<string, number>;
      notebooks?: Notebook[];
      blobs?: Record<string, string>;
    };
    const readBridgeFrom = async (dir: FileSystemDirectoryHandle): Promise<BridgeArchive | null> => {
      try {
        const fh = await dir.getFileHandle('UfulNoteSync.json', { create: false });
        const txt = await (await fh.getFile()).text();
        if (!txt.trim()) return null;
        return JSON.parse(txt) as BridgeArchive;
      } catch {
        return null;
      }
    };
    const bridgeInSync = await readBridgeFrom(syncDir);
    const bridgeInRoot = syncDir !== rootHandle ? await readBridgeFrom(rootHandle) : null;
    const hasRootBridge = bridgeInRoot !== null;
    const bridgeArchive: BridgeArchive | null =
      bridgeInSync && bridgeInRoot
        ? (bridgeInSync.updatedAtEpochMs ?? 0) >= (bridgeInRoot.updatedAtEpochMs ?? 0)
          ? bridgeInSync
          : bridgeInRoot
        : bridgeInSync ?? bridgeInRoot;

    const mergedFolders = Array.from(
      new Set(
        [...(prefs.customFolders || []), ...remoteFolders, ...(bridgeArchive?.folders || [])]
          .map((s) => s.trim())
          .filter((s) => s.length > 0)
      )
    ).sort();

    const retentionCutoffMs = Date.now() - 180 * 24 * 60 * 60 * 1000;
    const mergedDeletedNotebooks: Record<string, number> = {};
    for (const [id, ts] of Object.entries(prefs.deletedNotebookIds || {})) {
      if (typeof ts === 'number' && ts > retentionCutoffMs) {
        mergedDeletedNotebooks[id] = Math.max(mergedDeletedNotebooks[id] || 0, ts);
      }
    }
    for (const [id, ts] of Object.entries(remoteDeletedNotebooks)) {
      if (typeof ts === 'number' && ts > retentionCutoffMs) {
        mergedDeletedNotebooks[id] = Math.max(mergedDeletedNotebooks[id] || 0, ts);
      }
    }
    for (const [id, ts] of Object.entries(bridgeArchive?.deletedNotebooks || {})) {
      if (typeof ts === 'number' && ts > retentionCutoffMs) {
        mergedDeletedNotebooks[id] = Math.max(mergedDeletedNotebooks[id] || 0, ts);
      }
    }

    // 1b. Pre-merge newer notebooks from UfulNoteSync.json (e.g. edited on iOS Google Drive) into local IDB
    if (bridgeArchive && Array.isArray(bridgeArchive.notebooks)) {
      const preLocals = await idbGetAll<Notebook>(STORE_NOTEBOOKS);
      const preLocalMap = new Map(preLocals.map((n) => [n.id, n]));
      for (const remoteNb of bridgeArchive.notebooks) {
        const delAt = mergedDeletedNotebooks[remoteNb.id] || 0;
        if (delAt > 0 && remoteNb.updatedAt <= delAt + 1000) continue;
        const localNb = preLocalMap.get(remoteNb.id);
        if (!localNb || remoteNb.updatedAt > localNb.updatedAt + 1000) {
          if (bridgeArchive.blobs) {
            const pref = `${remoteNb.id}/`;
            for (const [k, b64] of Object.entries(bridgeArchive.blobs)) {
              if (!k.startsWith(pref)) continue;
              const rel = k.slice(pref.length);
              const fileName = rel.startsWith('assets/') ? rel.slice('assets/'.length) : rel;
              const existingBlob = await this.getBlob(fileName);
              if (!existingBlob) {
                try {
                  if (rel.startsWith('assets/')) {
                    const lower = fileName.toLowerCase();
                    const mime = lower.endsWith('.jpg') || lower.endsWith('.jpeg') ? 'image/jpeg' : lower.endsWith('.webp') ? 'image/webp' : 'image/png';
                    await this.saveBlob(fileName, `data:${mime};base64,${b64}`);
                  } else {
                    const bin = atob(b64);
                    const arr = new Uint8Array(bin.length);
                    for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
                    await this.saveBlob(fileName, arr.buffer);
                  }
                } catch {
                  // skip malformed blob
                }
              }
            }
          }
          await idbPut(STORE_NOTEBOOKS, remoteNb);
        }
      }
    }

    // Helper: download PDFs & assets/ from remote notebook folder into IndexedDB
    const downloadNotebookAssets = async (nbDirHandle: FileSystemDirectoryHandle) => {
      for await (const [name, handle] of nbDirHandle as unknown as AsyncIterable<
        [string, FileSystemHandle]
      >) {
        if (handle.kind === 'file' && name.toLowerCase().endsWith('.pdf')) {
          const existing = await this.getBlob(name);
          if (!(existing instanceof ArrayBuffer)) {
            const file = await (handle as FileSystemFileHandle).getFile();
            await this.saveBlob(name, await file.arrayBuffer());
          }
        } else if (handle.kind === 'directory' && name === 'assets') {
          const assetsDir = handle as FileSystemDirectoryHandle;
          for await (const [assetName, assetHandle] of assetsDir as unknown as AsyncIterable<
            [string, FileSystemHandle]
          >) {
            if (assetHandle.kind === 'file') {
              const existing = await this.getBlob(assetName);
              if (typeof existing !== 'string') {
                const f = await (assetHandle as FileSystemFileHandle).getFile();
                const dataUrl = await arrayBufferToDataUrl(
                  await f.arrayBuffer(),
                  f.type || guessImageMime(assetName)
                );
                await this.saveBlob(assetName, dataUrl);
              }
            }
          }
        }
      }
    };

    // Helper: upload notebook.json, PDFs, and assets/ to remote notebook folder
    const uploadNotebookDir = async (nbDirHandle: FileSystemDirectoryHandle, nb: Notebook) => {
      const nbFile = await nbDirHandle.getFileHandle('notebook.json', { create: true });
      const writable = await nbFile.createWritable();
      await writable.write(JSON.stringify(nb));
      await writable.close();

      // Upload referenced PDFs
      const pdfNames = new Set<string>();
      const imgNames = new Set<string>();
      for (const pg of nb.pages) {
        if (pg.pdfFileName) pdfNames.add(pg.pdfFileName);
        for (const im of pg.images) {
          if (im.fileName) imgNames.add(im.fileName);
        }
      }

      for (const pdfName of pdfNames) {
        const blob = await this.getBlob(pdfName);
        if (blob instanceof ArrayBuffer) {
          let exists = false;
          try {
            const f = await (await nbDirHandle.getFileHandle(pdfName, { create: false })).getFile();
            if (f.size === blob.byteLength) exists = true;
          } catch {
            exists = false;
          }
          if (!exists) {
            const fh = await nbDirHandle.getFileHandle(pdfName, { create: true });
            const w = await fh.createWritable();
            await w.write(blob);
            await w.close();
          }
        }
      }

      if (imgNames.size > 0) {
        const assetsDir = await nbDirHandle.getDirectoryHandle('assets', { create: true });
        for (const imgName of imgNames) {
          const data = await this.getBlob(imgName);
          if (typeof data === 'string') {
            let exists = false;
            try {
              await assetsDir.getFileHandle(imgName, { create: false });
              exists = true;
            } catch {
              exists = false;
            }
            if (!exists) {
              const imgBlob = await dataUrlToBlob(data);
              const fh = await assetsDir.getFileHandle(imgName, { create: true });
              const w = await fh.createWritable();
              await w.write(imgBlob);
              await w.close();
            }
          }
        }
      }
    };

    // 2. Index local & remote notebooks (UsefulNoteSync/notebooks/<id>/notebook.json)
    const localList = await this.listNotebooks();
    const localMap = new Map(localList.map((n) => [n.id, n]));
    const remoteDirMap = new Map<string, FileSystemDirectoryHandle>();

    for await (const [name, handle] of notebooksDir as unknown as AsyncIterable<
      [string, FileSystemHandle]
    >) {
      if (handle.kind === 'directory') {
        remoteDirMap.set(name, handle as FileSystemDirectoryHandle);
      }
    }

    const allIds = Array.from(
      new Set([...localMap.keys(), ...remoteDirMap.keys(), ...Object.keys(mergedDeletedNotebooks)])
    );
    let uploaded = 0;
    let downloaded = 0;
    let merged = 0;
    let deleted = 0;

    for (const nbId of allIds) {
      const localNb = localMap.get(nbId);
      const remoteDir = remoteDirMap.get(nbId);
      let remoteNb: Notebook | null = null;
      if (remoteDir) {
        try {
          const nbFile = await remoteDir.getFileHandle('notebook.json', { create: false });
          const text = await (await nbFile.getFile()).text();
          remoteNb = JSON.parse(text) as Notebook;
        } catch {
          remoteNb = null;
        }
      }

      // 2a. Tombstone reconciliation: propagate notebook deletions bidirectionally
      const deletedAt = mergedDeletedNotebooks[nbId] || 0;
      if (deletedAt > 0) {
        const localNewer = !!localNb && (localNb.updatedAt || 0) > deletedAt + 1000;
        const remoteNewer = !!remoteNb && (remoteNb.updatedAt || 0) > deletedAt + 1000;
        if (!localNewer && !remoteNewer) {
          let didDelete = false;
          if (localNb) {
            await idbDelete(STORE_NOTEBOOKS, nbId);
            didDelete = true;
          }
          if (remoteDir) {
            try {
              await notebooksDir.removeEntry(nbId, { recursive: true });
              didDelete = true;
            } catch {
              // Ignore if already removed by another device
            }
          }
          if (didDelete) deleted++;
          continue;
        } else {
          delete mergedDeletedNotebooks[nbId];
        }
      }

      if (localNb && remoteNb && remoteDir) {
        if (Math.abs((localNb.updatedAt || 0) - (remoteNb.updatedAt || 0)) > 1000) {
          await downloadNotebookAssets(remoteDir);
          const combined = this.mergeNotebooksConflictSafe(localNb, remoteNb);
          await idbPut(STORE_NOTEBOOKS, combined);
          await uploadNotebookDir(remoteDir, combined);
          merged++;
        } else {
          // Ensure any missing binary assets are downloaded locally
          await downloadNotebookAssets(remoteDir);
        }
      } else if (remoteNb && remoteDir && !localNb) {
        await downloadNotebookAssets(remoteDir);
        await idbPut(STORE_NOTEBOOKS, remoteNb);
        downloaded++;
      } else if (localNb && !remoteNb) {
        const targetDir = remoteDir ?? (await notebooksDir.getDirectoryHandle(nbId, { create: true }));
        await uploadNotebookDir(targetDir, localNb);
        uploaded++;
      }
    }

    // 3. Write updated manifest.json & save merged folders + deletion tombstones to preferences
    const manifestHandle = await syncDir.getFileHandle('manifest.json', { create: true });
    const mw = await manifestHandle.createWritable();
    await mw.write(
      JSON.stringify({
        formatVersion: 1,
        updatedAtEpochMs: Date.now(),
        folders: mergedFolders,
        deletedNotebooks: mergedDeletedNotebooks,
      })
    );
    await mw.close();

    // 4. Write UfulNoteSync.json bridge archive so iOS Google Drive / OneDrive single-file sync stays 100% synced
    try {
      const latestNotebooks = await idbGetAll<Notebook>(STORE_NOTEBOOKS);
      const bridgeBlobs: Record<string, string> = {};
      const arrayBufToBase64 = (buf: ArrayBuffer): string => {
        const bytes = new Uint8Array(buf);
        let bin = '';
        const chunk = 0x8000;
        for (let i = 0; i < bytes.length; i += chunk) {
          bin += String.fromCharCode(...bytes.subarray(i, i + chunk));
        }
        return btoa(bin);
      };
      for (const nb of latestNotebooks) {
        const seen = new Set<string>();
        for (const pg of nb.pages) {
          if (pg.pdfFileName && !seen.has(pg.pdfFileName)) {
            seen.add(pg.pdfFileName);
            const b = await this.getBlob(pg.pdfFileName);
            if (b instanceof ArrayBuffer) {
              bridgeBlobs[`${nb.id}/${pg.pdfFileName}`] = arrayBufToBase64(b);
            }
          }
          for (const im of pg.images) {
            if (im.fileName && !seen.has(im.fileName)) {
              seen.add(im.fileName);
              const b = await this.getBlob(im.fileName);
              if (typeof b === 'string') {
                const comma = b.indexOf(',');
                bridgeBlobs[`${nb.id}/assets/${im.fileName}`] = comma >= 0 ? b.slice(comma + 1) : b;
              } else if (b instanceof ArrayBuffer) {
                bridgeBlobs[`${nb.id}/assets/${im.fileName}`] = arrayBufToBase64(b);
              }
            }
          }
        }
      }
      const bridgeJson = JSON.stringify({
        formatVersion: 2,
        updatedAtEpochMs: Date.now(),
        folders: mergedFolders,
        deletedNotebooks: mergedDeletedNotebooks,
        notebooks: latestNotebooks,
        blobs: bridgeBlobs,
      });
      const bHandle = await syncDir.getFileHandle('UfulNoteSync.json', { create: true });
      const bw = await bHandle.createWritable();
      await bw.write(bridgeJson);
      await bw.close();
      if (hasRootBridge) {
        const rHandle = await rootHandle.getFileHandle('UfulNoteSync.json', { create: true });
        const rw = await rHandle.createWritable();
        await rw.write(bridgeJson);
        await rw.close();
      }
    } catch {
      // Non-fatal if bridge write is skipped
    }

    const syncedAt = Date.now();
    const parts: string[] = [];
    if (uploaded > 0) parts.push(`↑${uploaded}件アップロード`);
    if (downloaded > 0) parts.push(`↓${downloaded}件ダウンロード`);
    if (merged > 0) parts.push(`⇄${merged}件自動マージ`);
    if (deleted > 0) parts.push(`🗑${deleted}件削除`);
    const summary = parts.length > 0 ? parts.join(' / ') : '最新の状態です';

    await this.savePreferences({
      ...prefs,
      customFolders: mergedFolders,
      deletedNotebookIds: mergedDeletedNotebooks,
      cloudSyncFolderName: rootHandle.name,
      lastCloudSyncAt: syncedAt,
      lastCloudSyncSummary: summary,
    });

    return {
      uploaded,
      downloaded,
      merged,
      deleted,
      mergedFolders,
      folderName: rootHandle.name,
      syncedAt,
      summary,
    };
  },

  /**
   * Single-file bidirectional sync (UfulNoteSync.json, PortableSyncArchive v2)
   * 100% compatible with iOS/iPadOS & Android Google Drive / OneDrive single-file sync.
   */
  async syncWithSingleFile(mode: 'saved' | 'open' | 'create' = 'saved'): Promise<{
    uploaded: number;
    downloaded: number;
    merged: number;
    deleted: number;
    mergedFolders: string[];
    folderName: string;
    syncedAt: number;
    summary: string;
  }> {
    type PermFileHandle = FileSystemFileHandle & {
      queryPermission?: (opts: { mode: string }) => Promise<string>;
      requestPermission?: (opts: { mode: string }) => Promise<string>;
    };
    const w = window as unknown as {
      showOpenFilePicker?: (opts?: unknown) => Promise<PermFileHandle[]>;
      showSaveFilePicker?: (opts?: unknown) => Promise<PermFileHandle>;
    };

    let fileHandle: PermFileHandle | null = null;
    if (mode === 'saved') {
      try {
        const saved = await idbGet<PermFileHandle>(STORE_META, 'cloudSyncFileHandle');
        if (saved) {
          let perm = saved.queryPermission ? await saved.queryPermission({ mode: 'readwrite' }) : 'granted';
          if (perm !== 'granted' && saved.requestPermission) {
            perm = await saved.requestPermission({ mode: 'readwrite' });
          }
          if (perm === 'granted') {
            fileHandle = saved;
          }
        }
      } catch {
        fileHandle = null;
      }
    }

    if (!fileHandle) {
      if (mode === 'create') {
        if (!w.showSaveFilePicker) {
          throw new Error(
            'このブラウザは同期ファイル直接保存に未対応です（PC版 Chrome / Edge を推奨します）'
          );
        }
        fileHandle = await w.showSaveFilePicker({
          suggestedName: 'UfulNoteSync.json',
          types: [{ description: 'UfulNote Sync File', accept: { 'application/json': ['.json'] } }],
        });
      } else {
        if (!w.showOpenFilePicker) {
          throw new Error(
            'このブラウザは同期ファイル直接選択に未対応です（PC版 Chrome / Edge を推奨します）'
          );
        }
        const [picked] = await w.showOpenFilePicker({
          multiple: false,
          types: [{ description: 'UfulNote Sync File', accept: { 'application/json': ['.json'] } }],
        });
        fileHandle = picked;
      }
      try {
        await idbPut(STORE_META, fileHandle, 'cloudSyncFileHandle');
        await idbPut(STORE_META, 'file', 'cloudSyncTargetKind');
      } catch {
        // Ignore if browser restricts storing handles
      }
    }

    const arrayBufferToBase64 = (buf: ArrayBuffer): string => {
      const bytes = new Uint8Array(buf);
      let binary = '';
      const chunk = 0x8000;
      for (let i = 0; i < bytes.length; i += chunk) {
        binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
      }
      return btoa(binary);
    };

    const base64ToArrayBuffer = (b64: string): ArrayBuffer => {
      const binary = atob(b64);
      const bytes = new Uint8Array(binary.length);
      for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
      }
      return bytes.buffer;
    };

    const guessImageMime = (name: string): string => {
      const lower = name.toLowerCase();
      if (lower.endsWith('.jpg') || lower.endsWith('.jpeg')) return 'image/jpeg';
      if (lower.endsWith('.webp')) return 'image/webp';
      return 'image/png';
    };

    const dataUrlToBase64 = (dataUrl: string): string => {
      const idx = dataUrl.indexOf(',');
      return idx >= 0 ? dataUrl.slice(idx + 1) : dataUrl;
    };

    interface PortableSyncArchive {
      formatVersion?: number;
      updatedAtEpochMs?: number;
      folders?: string[];
      deletedNotebooks?: Record<string, number>;
      notebooks?: Notebook[] | Record<string, Notebook>;
      blobs?: Record<string, string>;
    }

    // 1. Read existing archive if present and non-empty
    let remoteArchive: PortableSyncArchive = {};
    try {
      const file = await fileHandle.getFile();
      const text = (await file.text()).trim();
      if (text.length > 0) {
        remoteArchive = JSON.parse(text) as PortableSyncArchive;
      }
    } catch {
      remoteArchive = {};
    }

    const prefs = await this.loadPreferences();
    const remoteFolders = Array.isArray(remoteArchive.folders) ? remoteArchive.folders : [];
    const remoteDeletedNotebooks =
      remoteArchive.deletedNotebooks && typeof remoteArchive.deletedNotebooks === 'object'
        ? remoteArchive.deletedNotebooks
        : {};
    const remoteNotebooks: Record<string, Notebook> = {};
    if (Array.isArray(remoteArchive.notebooks)) {
      for (const nb of remoteArchive.notebooks) {
        if (nb && nb.id) remoteNotebooks[nb.id] = nb;
      }
    } else if (remoteArchive.notebooks && typeof remoteArchive.notebooks === 'object') {
      for (const [k, nb] of Object.entries(remoteArchive.notebooks)) {
        if (nb && nb.id) remoteNotebooks[nb.id] = nb;
        else if (nb) remoteNotebooks[k] = nb;
      }
    }
    const remoteBlobs: Record<string, string> =
      remoteArchive.blobs && typeof remoteArchive.blobs === 'object' ? { ...remoteArchive.blobs } : {};

    const mergedFolders = Array.from(
      new Set(
        [...(prefs.customFolders || []), ...remoteFolders]
          .map((s) => s.trim())
          .filter((s) => s.length > 0)
      )
    ).sort();

    const retentionCutoffMs = Date.now() - 180 * 24 * 60 * 60 * 1000;
    const mergedDeletedNotebooks: Record<string, number> = {};
    for (const [id, ts] of Object.entries(prefs.deletedNotebookIds || {})) {
      if (typeof ts === 'number' && ts > retentionCutoffMs) {
        mergedDeletedNotebooks[id] = Math.max(mergedDeletedNotebooks[id] || 0, ts);
      }
    }
    for (const [id, ts] of Object.entries(remoteDeletedNotebooks)) {
      if (typeof ts === 'number' && ts > retentionCutoffMs) {
        mergedDeletedNotebooks[id] = Math.max(mergedDeletedNotebooks[id] || 0, ts);
      }
    }

    const pullNotebookBlobs = async (nbId: string) => {
      const prefix = `${nbId}/`;
      for (const [key, b64] of Object.entries(remoteBlobs)) {
        if (!key.startsWith(prefix)) continue;
        const rel = key.slice(prefix.length);
        if (rel.startsWith('assets/')) {
          const assetName = rel.slice('assets/'.length);
          const existing = await this.getBlob(assetName);
          if (typeof existing !== 'string') {
            const mime = guessImageMime(assetName);
            await this.saveBlob(assetName, `data:${mime};base64,${b64}`);
          }
        } else if (rel.toLowerCase().endsWith('.pdf')) {
          const existing = await this.getBlob(rel);
          if (!(existing instanceof ArrayBuffer)) {
            await this.saveBlob(rel, base64ToArrayBuffer(b64));
          }
        }
      }
    };

    const pushNotebookBlobs = async (nb: Notebook) => {
      for (const pg of nb.pages) {
        if (pg.pdfFileName) {
          const k = `${nb.id}/${pg.pdfFileName}`;
          if (!remoteBlobs[k]) {
            const blob = await this.getBlob(pg.pdfFileName);
            if (blob instanceof ArrayBuffer) {
              remoteBlobs[k] = arrayBufferToBase64(blob);
            }
          }
        }
        for (const im of pg.images) {
          if (im.fileName) {
            const k = `${nb.id}/assets/${im.fileName}`;
            if (!remoteBlobs[k]) {
              const data = await this.getBlob(im.fileName);
              if (typeof data === 'string') {
                remoteBlobs[k] = dataUrlToBase64(data);
              }
            }
          }
        }
      }
    };

    const localList = await this.listNotebooks();
    const localMap = new Map(localList.map((n) => [n.id, n]));
    const allIds = Array.from(
      new Set([...localMap.keys(), ...Object.keys(remoteNotebooks), ...Object.keys(mergedDeletedNotebooks)])
    );

    let uploaded = 0;
    let downloaded = 0;
    let merged = 0;
    let deleted = 0;

    for (const nbId of allIds) {
      const localNb = localMap.get(nbId);
      const remoteNb = remoteNotebooks[nbId];
      const deletedAt = mergedDeletedNotebooks[nbId] || 0;

      if (deletedAt > 0) {
        const localNewer = !!localNb && (localNb.updatedAt || 0) > deletedAt + 1000;
        const remoteNewer = !!remoteNb && (remoteNb.updatedAt || 0) > deletedAt + 1000;
        if (!localNewer && !remoteNewer) {
          let didDelete = false;
          if (localNb) {
            await idbDelete(STORE_NOTEBOOKS, nbId);
            didDelete = true;
          }
          if (remoteNb) {
            delete remoteNotebooks[nbId];
            for (const k of Object.keys(remoteBlobs)) {
              if (k.startsWith(`${nbId}/`)) delete remoteBlobs[k];
            }
            didDelete = true;
          }
          if (didDelete) deleted++;
          continue;
        } else {
          delete mergedDeletedNotebooks[nbId];
        }
      }

      if (localNb && remoteNb) {
        await pullNotebookBlobs(nbId);
        if (Math.abs((localNb.updatedAt || 0) - (remoteNb.updatedAt || 0)) > 1000) {
          const combined = this.mergeNotebooksConflictSafe(localNb, remoteNb);
          await idbPut(STORE_NOTEBOOKS, combined);
          remoteNotebooks[nbId] = combined;
          await pushNotebookBlobs(combined);
          merged++;
        } else {
          await pushNotebookBlobs(localNb);
        }
      } else if (remoteNb && !localNb) {
        await pullNotebookBlobs(nbId);
        await idbPut(STORE_NOTEBOOKS, remoteNb);
        downloaded++;
      } else if (localNb && !remoteNb) {
        remoteNotebooks[nbId] = localNb;
        await pushNotebookBlobs(localNb);
        uploaded++;
      }
    }

    const syncedAt = Date.now();
    const outArchive: PortableSyncArchive = {
      formatVersion: 2,
      updatedAtEpochMs: syncedAt,
      folders: mergedFolders,
      deletedNotebooks: mergedDeletedNotebooks,
      notebooks: Object.values(remoteNotebooks),
      blobs: remoteBlobs,
    };

    const writable = await fileHandle.createWritable();
    await writable.write(JSON.stringify(outArchive));
    await writable.close();

    const parts: string[] = [];
    if (uploaded > 0) parts.push(`↑${uploaded}件アップロード`);
    if (downloaded > 0) parts.push(`↓${downloaded}件ダウンロード`);
    if (merged > 0) parts.push(`⇄${merged}件自動マージ`);
    if (deleted > 0) parts.push(`🗑${deleted}件削除`);
    const summary = parts.length > 0 ? parts.join(' / ') : '最新の状態です';

    await this.savePreferences({
      ...prefs,
      customFolders: mergedFolders,
      deletedNotebookIds: mergedDeletedNotebooks,
      cloudSyncFolderName: fileHandle.name,
      lastCloudSyncAt: syncedAt,
      lastCloudSyncSummary: summary,
    });

    return {
      uploaded,
      downloaded,
      merged,
      deleted,
      mergedFolders,
      folderName: fileHandle.name,
      syncedAt,
      summary,
    };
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
