import { defineConfig, devices } from '@playwright/test'
import { SOPORTE_TELEFONO_FAKE } from './tests/helpers/soporteFake'

const BASE_URL = process.env.PLAYWRIGHT_BASE_URL || 'http://127.0.0.1:3000'
const isLocal = /127\.0\.0\.1|localhost/.test(BASE_URL)
const puertoLocal = (() => {
  try {
    return new URL(BASE_URL).port || '80'
  } catch {
    return '3000'
  }
})()

/**
 * Smoke local contra Vite (:3000). Si PLAYWRIGHT_BASE_URL es remoto, no arranca Vite.
 * @see https://playwright.dev/docs/test-configuration
 */
export default defineConfig({
  testDir: './tests',
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  workers: 1,
  reporter: [['list'], ['html', { open: 'never' }]],
  globalSetup: './tests/global-setup.ts',
  timeout: 60_000,
  expect: { timeout: 15_000 },
  use: {
    baseURL: BASE_URL,
    ignoreHTTPSErrors: !isLocal,
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
    ...devices['Desktop Chrome'],
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
  webServer: isLocal
    ? {
        command: `node node_modules/vite/bin/vite.js --port ${puertoLocal} --host 127.0.0.1`,
        url: BASE_URL,
        reuseExistingServer: !process.env.CI,
        // Teléfono de soporte FICTICIO solo para e2e (dev server); el build de static/ no lo ve.
        env: {
          VITE_SOPORTE_TELEFONO: SOPORTE_TELEFONO_FAKE,
          VITE_FF_CONTENIDO: 'true',
          VITE_FF_ETIQUETAS: process.env.E2E_FF_ETIQUETAS ?? 'true',
          VITE_FF_NAVEGACION_V2: process.env.E2E_FF_NAVEGACION_V2 ?? 'true',
          VITE_FF_FICHA_V2: process.env.E2E_FF_FICHA_V2 ?? 'true',
          // Compra rápida: apagada por defecto; `E2E_FF_COMPRA_RAPIDA=true` para tests/compra-rapida.spec.ts.
          VITE_FF_COMPRA_RAPIDA: process.env.E2E_FF_COMPRA_RAPIDA ?? 'false',
          // Asesor: apagado por defecto; `E2E_FF_ASESOR=true` para tests/asesor.spec.ts.
          VITE_FF_ASESOR: process.env.E2E_FF_ASESOR ?? 'false',
          VITE_FF_ENCONTRAR_V3: process.env.E2E_FF_ENCONTRAR_V3 ?? 'false',
          // «Entregas» (pedidos por etapa, un botón por pedido): apagado por defecto; `E2E_FF_ENTREGAS_PASOS=true` para tests/entregas-pasos.spec.ts.
          VITE_FF_ENTREGAS_PASOS: process.env.E2E_FF_ENTREGAS_PASOS ?? 'false',
          VITE_FF_PAQUETES_INVENTARIO: process.env.E2E_FF_PAQUETES_INVENTARIO ?? 'true',
          VITE_FF_IMPORTAR_PRODUCTOS: process.env.E2E_FF_IMPORTAR_PRODUCTOS ?? 'true',
        },
        timeout: 120_000,
      }
    : undefined,
})
