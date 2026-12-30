import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig, devices } from '@playwright/test'

/**
 * Verificador de fidelidad del diseño (Mixto 4). Levanta dos servidores de Vite:
 * - 3101 con VITE_FF_NAVEGACION_V2=true  → proyecto «v2»    (archivos *.v2.spec.ts)
 * - 3102 con VITE_FF_NAVEGACION_V2=false → proyecto «viejo» (archivos *.viejo.spec.ts)
 * Las referencias del prototipo se leen de ./referencias/<nombre>.png y NUNCA se escriben solas
 * (updateSnapshots: 'none'); la cuenta 1 las agrega a mano.
 *
 * Uso (desde Hot_click_outlet/frontend):
 *   pnpm exec playwright test -c tests/fidelidad/playwright.fidelidad.config.ts
 */
const DIR = path.dirname(fileURLToPath(import.meta.url))
const FRONTEND = path.resolve(DIR, '..', '..')
const PUERTO_V2 = 3101
const PUERTO_VIEJO = 3102

const servidor = (puerto: number, navegacionV2: 'true' | 'false') => ({
  command: `node node_modules/vite/bin/vite.js --port ${puerto} --strictPort --host 127.0.0.1`,
  cwd: FRONTEND,
  url: `http://127.0.0.1:${puerto}`,
  reuseExistingServer: !process.env.CI,
  env: {
    VITE_FF_CONTENIDO: 'true',
    VITE_FF_NAVEGACION_V2: navegacionV2,
    VITE_FF_FICHA_V2: navegacionV2,
  },
  timeout: 120_000,
})

const canal = process.env.CI ? {} : { channel: 'chrome' }
process.env.FIDELIDAD_URLS = [PUERTO_V2, PUERTO_VIEJO].map((p) => `http://127.0.0.1:${p}/`).join(',')

export default defineConfig({
  testDir: DIR,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: 0,
  workers: 1,
  reporter: [['list'], ['html', { open: 'never', outputFolder: path.join(FRONTEND, 'playwright-report', 'fidelidad') }]],
  globalSetup: path.join(DIR, 'calentar.ts'),
  outputDir:path.join(FRONTEND, 'test-results', 'fidelidad'),
  // La primera visita a cada Vite compila las dependencias y tarda más de un minuto.
  timeout: 150_000,
  expect: { timeout: 15_000 },
  snapshotPathTemplate: '{testDir}/referencias/{arg}{ext}',
  updateSnapshots: 'none',
  use: {
    trace: 'retain-on-failure',
    navigationTimeout: 120_000,
    screenshot: 'only-on-failure',
    locale: 'es-CR',
    timezoneId: 'America/Costa_Rica',
  },
  projects: [
    {
      name: 'v2',
      testMatch: /.*\.v2\.spec\.ts$/,
      use: { ...devices['Desktop Chrome'], ...canal, baseURL: `http://127.0.0.1:${PUERTO_V2}` },
    },
    {
      name: 'viejo',
      testMatch: /.*\.viejo\.spec\.ts$/,
      use: { ...devices['Desktop Chrome'], ...canal, baseURL: `http://127.0.0.1:${PUERTO_VIEJO}` },
    },
  ],
  webServer: [servidor(PUERTO_V2, 'true'), servidor(PUERTO_VIEJO, 'false')],
})
