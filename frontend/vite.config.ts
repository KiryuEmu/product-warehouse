import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    watch: {
      // On Windows, editors/tools that write files via atomic rename can make
      // fs.watch hit EBUSY on their temporary files and crash the dev server.
      // Polling is slower but stable for this project size.
      usePolling: true,
      interval: 300,
      ignored: ['**/.*.tmpdir/**', '**/*.tmp'],
    },
    proxy: {
      // Only proxy real API paths. A plain '/api' prefix would also swallow the
      // SPA route '/api-list' and return a backend 401 on a hard refresh.
      '^/api/': {
        target: process.env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
    },
  },
  preview: {
    host: '127.0.0.1',
    port: 4173,
  },
})
