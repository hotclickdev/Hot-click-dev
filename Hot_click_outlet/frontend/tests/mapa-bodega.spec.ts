/**
 * Punto de recolección de la bodega (Leaflet + OpenStreetMap) en 390 px.
 * Run: pnpm exec playwright test tests/mapa-bodega.spec.ts
 */
import { test, expect, type Page } from '@playwright/test'
import { entrarSeller } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })
test.use({ viewport: { width: 390, height: 844 } })

async function irAUbicacion(page: Page) {
  // Las teselas reales no se piden en las pruebas.
  await page.route('https://tile.openstreetmap.org/**', (route) => route.abort())
  await entrarSeller(page, 'PYME')
  await page.goto('/pyme/bodegas/nueva')
  await page.getByLabel('Nombre de la bodega').fill('Bodega Central')
  await page.getByRole('button', { name: 'Continuar' }).click()
  await expect(page.getByTestId('mapa-bodega')).toBeVisible({ timeout: 20_000 })
}

test.describe('Mapa del punto de recolección', () => {
  test('muestra atribución de OSM y el clic en el mapa fija latitud y longitud', async ({ page }) => {
    await irAUbicacion(page)
    await expect(page.getByRole('link', { name: 'OpenStreetMap' })).toBeVisible()
    const caja = await page.getByTestId('mapa-bodega').boundingBox()
    expect(caja!.width).toBeLessThanOrEqual(390)
    await page.getByTestId('mapa-bodega').click({ position: { x: caja!.width / 2, y: caja!.height / 2 } })
    await expect(page.getByLabel('Latitud')).toHaveValue(/^9\.\d+/)
    await expect(page.getByLabel('Longitud')).toHaveValue(/^-8\d\.\d+/)
    await expect(page.getByText('Punto marcado.')).toBeVisible()
  })

  test('«Usar mi ubicación» con permiso fija el punto', async ({ page, context }) => {
    await context.grantPermissions(['geolocation'])
    await context.setGeolocation({ latitude: 9.9341, longitude: -84.0795 })
    await irAUbicacion(page)
    await page.getByRole('button', { name: 'Usar mi ubicación' }).click()
    await expect(page.getByLabel('Latitud')).toHaveValue('9.9341')
    await expect(page.getByLabel('Longitud')).toHaveValue('-84.0795')
  })

  test('«Usar mi ubicación» sin permiso muestra un mensaje claro', async ({ page, context }) => {
    await context.clearPermissions()
    await irAUbicacion(page)
    await page.getByRole('button', { name: 'Usar mi ubicación' }).click()
    await expect(page.getByRole('alert').filter({ hasText: /permiso|ubicación/i })).toBeVisible({ timeout: 20_000 })
  })

  test('alternativa con teclado: escribir las coordenadas', async ({ page }) => {
    await irAUbicacion(page)
    await page.getByLabel('Latitud').fill('9.9')
    await page.getByLabel('Longitud').fill('-84.1')
    await page.getByLabel('Longitud').blur()
    await expect(page.getByText('Punto marcado.')).toBeVisible()
    await page.getByLabel('Latitud').fill('48.8')
    await page.getByLabel('Latitud').blur()
    await expect(page.getByText(/coordenadas válidas de Costa Rica/)).toBeVisible()
  })
})
