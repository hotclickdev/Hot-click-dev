import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

async function mockApis(page: Page) {
  await page.route('**/api/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
}

/**
 * Mixto 4: la promesa de envío ya no va en una franja aparte, la da el subtítulo del hero. Se espera también la
 * pestaña Marcas (carga diferida) para que los `toHaveCount(0)` no pasen con la portada a medio pintar.
 */
async function portadaCargada(page: Page) {
  const hero = page.locator('section[aria-labelledby="hero-titulo"]')
  await expect(hero.getByText(/(con envío|te llega) a todo el país/).filter({ visible: true })).toBeVisible()
  await expect(page.locator('#inicio-negocios')).toBeVisible()
}

async function sinEnvioPorWhatsApp(page: Page) {
  await expect(page.locator('a[href*="wa.me"]', { hasText: /env[ií]o/i })).toHaveCount(0)
}

test.describe('Envío rápido — se compra en checkout, no por WhatsApp', () => {
  test('en home ya no está la sección de envío rápido', async ({ page }) => {
    await mockApis(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    await portadaCargada(page)
    await expect(page.getByRole('heading', { name: 'Enviamos a todo el país.' })).toHaveCount(0)
    await expect(page.getByRole('link', { name: 'Pedir envío rápido' })).toHaveCount(0)
    await sinEnvioPorWhatsApp(page)
  })

  test('en home móvil ya no está la sección de envío rápido', async ({ page }) => {
    await mockApis(page)
    await page.setViewportSize({ width: 375, height: 700 })
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    await portadaCargada(page)
    await expect(page.getByRole('heading', { name: 'Enviamos a todo el país.' })).toHaveCount(0)
    await expect(page.getByRole('link', { name: 'Ver catálogo' })).toHaveCount(0)
    await expect(page.getByRole('link', { name: /Comprar ahora/ })).toHaveCount(0)
    await sinEnvioPorWhatsApp(page)
  })

  test('en /envios es un servicio activo, no coordinación por WhatsApp', async ({ page }) => {
    await mockApis(page)
    await page.goto('/envios', { waitUntil: 'domcontentloaded' })

    await expect(page.getByText('Coordinamos tu envío directamente por WhatsApp')).toHaveCount(0)

    const banner = page.getByRole('link', { name: 'Pedir envío rápido' })
    await expect(banner).toHaveAttribute('href', /\/productos/)

    const fila = page.getByRole('listitem').filter({ hasText: 'Envío rápido GAM' })
    // 06e5b1af1: /envios no publica montos fijos; el costo se calcula en el carrito.
    await expect(fila.getByText('Se calcula en el carrito')).toBeVisible()
    await expect(fila.getByText(/pago previo/)).toBeVisible()
    await expect(page.getByText('Próximamente')).toHaveCount(0)

    const encomienda = page.getByRole('listitem').filter({ hasText: 'Encomienda' })
    await expect(encomienda.getByText('Varía')).toBeVisible()

    await expect(page.getByRole('link', { name: 'Rastrear mi pedido' })).toHaveAttribute('href', '/mis-pedidos')
    const whatsapp = page.getByRole('link', { name: 'Consultar por WhatsApp' })
    await expect(whatsapp).toHaveAttribute('href', /wa\.me\/00000000000/)
    await expect(page.getByRole('link', { name: /Escribinos por WhatsApp/ })).toHaveCount(0)
  })
})
