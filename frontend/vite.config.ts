import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import { tanstackRouter } from '@tanstack/router-plugin/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// The backend serves the internal API on its main port in dev (helpdesk.internal-api.port=0).
const backend = process.env.HELPDESK_BACKEND ?? 'http://localhost:8080'

// Release version: APP_VERSION (Docker build arg) or the repository's VERSION file.
const versionFile = fileURLToPath(new URL('../VERSION', import.meta.url))
const appVersion =
  process.env.APP_VERSION?.trim() || (existsSync(versionFile) ? readFileSync(versionFile, 'utf8').trim() : 'dev')

export default defineConfig({
  plugins: [
    tanstackRouter({ target: 'react', autoCodeSplitting: true }),
    react(),
    tailwindcss(),
  ],
  define: {
    __APP_VERSION__: JSON.stringify(appVersion),
  },
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    port: 5173,
    proxy: {
      // Same origin for the browser: session + XSRF cookies work without CORS (ADR-0001).
      '/internal/api': { target: backend, changeOrigin: false, ws: true },
      // MCP and its OAuth server (ADR-0011): agents use this origin, like the browser
      '/mcp': { target: backend, changeOrigin: false },
      '/oauth/': { target: backend, changeOrigin: false },
      '/.well-known/oauth-': { target: backend, changeOrigin: false },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
})
