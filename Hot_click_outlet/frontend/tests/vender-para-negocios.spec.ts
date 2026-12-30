import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/** La landing la sirve Spring, no Vite: aquí se responde con una página mínima para ver que el navegador llegó. */
const LANDING_STUB = '<!DOCTYPE html><html lang="es"><head><title>Para negocios</title></head><body><h1>Landing de negocios</h1></body></html>'

async function prepararVisitante(page: Page) {
  await page.route('**/api/**', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) }),
  )
  await page.route('**/para-negocios**', (route) => route.fulfill({ status: 200, contentType: 'text/html', body: LANDING_STUB }))
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
  })
}

test.describe('«Vendé en HotClick» lleva a la landing de negocios', () => {
  test.use({ viewport: { width: 1280, height: 900 } })

  test('el encabezado y el banner del pie enlazan /para-negocios con carga completa', async ({ page }) => {
    await prepararVisitante(page)
    await page.goto('/', { waitUntil: 'domcontentloaded' })

    const vende = page.getByRole('link', { name: /vendé en hotclick/i }).first()
    await expect(vende).toHaveAttribute('href', '/para-negocios')
    const banner = page.locator('footer a[href="/para-negocios"]')
    await expect(banner).toHaveCount(1)

    await vende.click()
    await expect(page).toHaveURL(/\/para-negocios$/)
    await expect(page.getByRole('heading', { name: 'Landing de negocios' })).toBeVisible()
  })

  for (const ruta of ['/vender', '/planes', '/emprende', '/para-emprendedores', '/para-pymes', '/negocio-plus-plan']) {
    test(`${ruta} ya no existe: termina en /para-negocios y conserva el query`, async ({ page }) => {
      await prepararVisitante(page)
      await page.goto(`${ruta}?utm_source=ig`, { waitUntil: 'domcontentloaded' })
      await expect(page).toHaveURL(/\/para-negocios\?utm_source=ig$/)
      await expect(page.getByRole('heading', { name: 'Landing de negocios' })).toBeVisible()
    })
  }
})
