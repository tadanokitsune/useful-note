import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import path from 'node:path';
import fs from 'node:fs';

/**
 * Copies pdfjs-dist CMap files (Japanese, Chinese, Korean, and global scripts)
 * and standard fonts into public/pdfjs (for dev) and dist/pdfjs (for production)
 * so non-embedded CJK/multilingual PDF text always renders crisply offline.
 */
function copyPdfJsAssetsPlugin(): Plugin {
  const copyDir = (src: string, dest: string) => {
    if (!fs.existsSync(src)) return;
    fs.mkdirSync(dest, { recursive: true });
    for (const entry of fs.readdirSync(src, { withFileTypes: true })) {
      const s = path.join(src, entry.name);
      const d = path.join(dest, entry.name);
      if (entry.isDirectory()) copyDir(s, d);
      else fs.copyFileSync(s, d);
    }
  };

  const syncInto = (targetBase: string) => {
    const pdfjsRoot = path.resolve(__dirname, 'node_modules/pdfjs-dist');
    copyDir(path.join(pdfjsRoot, 'cmaps'), path.join(targetBase, 'pdfjs/cmaps'));
    copyDir(path.join(pdfjsRoot, 'standard_fonts'), path.join(targetBase, 'pdfjs/standard_fonts'));
  };

  return {
    name: 'copy-pdfjs-cmaps-and-fonts',
    buildStart() {
      syncInto(path.resolve(__dirname, 'public'));
    },
    closeBundle() {
      syncInto(path.resolve(__dirname, 'dist'));
    },
  };
}

export default defineConfig({
  base: './',
  plugins: [react(), copyPdfJsAssetsPlugin()],
  resolve: {
    alias: {
      'usefulnote-shared': path.resolve(
        __dirname,
        '../shared/build/dist/js/productionLibrary/usefulnote-shared.mjs'
      ),
    },
  },
  build: {
    target: 'es2022',
    outDir: 'dist',
    sourcemap: false,
  },
  optimizeDeps: {
    exclude: ['usefulnote-shared'],
  },
});
