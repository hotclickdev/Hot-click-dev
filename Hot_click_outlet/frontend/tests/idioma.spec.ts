import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

async function mockApiYConsent(page: Page) {
  await page.route('**/api/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    localStorage.setItem('hc-first-visit-ts', String(Date.now() - 3 * 24 * 60 * 60 * 1000))
  })
}

async function abrirPanelA11y(page: Page) {
  // B1: el panel se abre desde el pie de página (ya no hay botón flotante con el isotipo).
  const trigger = page.locator('footer').getByRole('button', { name: /idioma y accesibilidad|language and accessibility|idioma e acessibilidade/i })
  await expect(trigger).toBeVisible()
  await trigger.click()
  await expect(page.getByRole('dialog')).toBeVisible()
}

async function elegirIdioma(page: Page, nombre: RegExp) {
  const radio = page.getByRole('radio', { name: nombre })
  await expect(radio).toBeVisible()
  await radio.click()
}

/** Mixto 4: el encabezado ya no tiene barra de categorías; la navegación de la portada son las tres pestañas. */
async function pestanasEn(page: Page, aria: string, nombres: string[]) {
  const enlaces = page.getByRole('navigation', { name: aria, exact: true }).getByRole('link')
  await expect(enlaces).toHaveText(nombres)
  await expect(enlaces.first()).toBeVisible()
}

const EN = { aria: 'Home sections', nombres: ['Brands', 'Products', 'Explore'], vende: 'Sell on HotClick' }

test.describe('Cambio de idioma accesible', () => {
  test('panel a11y cambia a English, actualiza html lang y navbar, y persiste', async ({ page }) => {
    await mockApiYConsent(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/', { waitUntil: 'domcontentloaded' })

    await expect(page.locator('html')).toHaveAttribute('lang', 'es')

    await abrirPanelA11y(page)
    await elegirIdioma(page, /^English$/i)

    await expect(page.locator('html')).toHaveAttribute('lang', 'en')
    await pestanasEn(page, EN.aria, EN.nombres)
    await expect(page.getByRole('banner').getByRole('link', { name: EN.vende })).toBeVisible()

    await page.reload({ waitUntil: 'domcontentloaded' })
    await expect(page.locator('html')).toHaveAttribute('lang', 'en')
    await pestanasEn(page, EN.aria, EN.nombres)
    await expect(page.getByRole('banner').getByRole('link', { name: EN.vende })).toBeVisible()
  })

  test('panel a11y cambia a Português', async ({ page }) => {
    await mockApiYConsent(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/', { waitUntil: 'domcontentloaded' })

    await abrirPanelA11y(page)
    await elegirIdioma(page, /^Português$/i)

    await expect(page.locator('html')).toHaveAttribute('lang', 'pt')
    await pestanasEn(page, 'Seções do início', ['Marcas', 'Produtos', 'Explorar'])
  })

  test('radiogroup de idioma es operable con teclado', async ({ page }) => {
    await mockApiYConsent(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/', { waitUntil: 'domcontentloaded' })

    await abrirPanelA11y(page)

    const es = page.getByRole('radio', { name: /^Español$/i })
    await es.focus()
    await expect(es).toBeFocused()
    await expect(es).toHaveAttribute('aria-checked', 'true')

    await page.keyboard.press('ArrowRight')
    const en = page.getByRole('radio', { name: /^English$/i })
    await expect(en).toBeFocused()
    await expect(en).toHaveAttribute('aria-checked', 'true')
    await expect(page.locator('html')).toHaveAttribute('lang', 'en')

    await page.keyboard.press('ArrowRight')
    const pt = page.getByRole('radio', { name: /^Português$/i })
    await expect(pt).toBeFocused()
    await expect(pt).toHaveAttribute('aria-checked', 'true')
    await expect(page.locator('html')).toHaveAttribute('lang', 'pt')
  })

  test('catálogo refleja idioma tras cambio', async ({ page }) => {
    await mockApiYConsent(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/productos', { waitUntil: 'domcontentloaded' })

    await abrirPanelA11y(page)
    await elegirIdioma(page, /^English$/i)

    await expect(page.locator('html')).toHaveAttribute('lang', 'en')
    await expect(page.getByPlaceholder('Search for a store or a product').filter({ visible: true })).toBeVisible()
    await expect(page.getByRole('heading', { level: 1, name: 'All products' })).toBeVisible()
  })
})
