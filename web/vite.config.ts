import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import path from 'node:path';

export default defineConfig({
  base: './',
  plugins: [react()],
  resolve: {
    alias: {
      'usefulnote-shared': path.resolve(
        __dirname,
        '../shared/build/dist/js/productionLibrary/usefulnote-shared.mjs'
      )
    }
  },
  build: {
    target: 'es2022',
    outDir: 'dist',
    sourcemap: false
  },
  optimizeDeps: {
    exclude: ['usefulnote-shared']
  }
});
