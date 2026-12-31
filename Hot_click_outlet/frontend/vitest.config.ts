import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { textosEsResto } from './vite.config'

const directorioFrontend = path.dirname(fileURLToPath(import.meta.url))

export default defineConfig({
  // textosEsResto: los tests corren sobre Vite 8, que no convierte `es.json?resto` sin ese plugin.
  plugins: [textosEsResto(), react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(directorioFrontend, './src'),
    },
    extensions: ['.mjs', '.mts', '.ts', '.tsx', '.jsx', '.js', '.json'],
  },
  test: {
    environment: 'node',
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['src/test/i18nTodosLosIdiomas.ts'],
    // Solo se calcula con `pnpm test:cobertura`; `pnpm test` queda igual.
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'lcov'],
      include: ['src/**/*.{ts,tsx,js,jsx}'],
      exclude: ['src/**/*.test.{ts,tsx}', 'src/test/**', 'src/**/*.d.ts'],
    },
  },
})
