import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

// F1-005: con /public/checkout-config lenta, 429 o 500 no se muestra «Próximamente» ni se puede pagar.

async function seedPedido(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    localStorage.setItem('hotclick-cart', JSON.stringify({
      state: { items: [{ id: 1, nombre: 'Mouse', precio: 5000, cantidad: 1, stock: 4 }], cartUpdatedAt: Date.now() },
      version: 0,
    }))
  })
}

async function mockApis(page: Page, config: (route: Route, n: number) => Promise<void>) {
  let n = 0
  await page.route('**/api/**', async (route) => {
    if (route.request().url().includes('/public/checkout-config')) {
      n += 1
      await config(route, n)
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
}

async function llegarAlPago(page: Page) {
  await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
  await page.getByLabel('Correo', { exact: true }).fill('ana@example.com')
  await page.getByLabel('Teléfono (WhatsApp)').fill('00000002')
  await page.getByLabel('Nombre completo').fill('Ana Pérez')
  await page.getByRole('button', { name: 'Continuar a entrega' }).click()
  await page.getByLabel('Provincia').selectOption('San José')
  await page.getByLabel('Cantón').selectOption('Escazú')
  await page.getByLabel('Señas exactas').fill('Barrio Escalante, casa 12')
  await page.getByRole('button', { name: 'Continuar al pago' }).click()
  await expect(page.getByRole('heading', { name: '¿Cómo querés pagar?' })).toBeVisible()
}

const ok = (route: Route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ tarjetaOnvo: true }) })
const falla = (status: number) => (route: Route) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ message: 'x' }) })

test.describe('Checkout: configuración de pago (F1-005)', () => {
  test.beforeEach(async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await seedPedido(page)
  })

  test('config lenta: esqueleto, sin «Próximamente» y Pagar deshabilitado hasta que llega', async ({ page }) => {
    let liberar: () => void = () => {}
    const espera = new Promise<void>((r) => { liberar = r })
    await mockApis(page, async (route) => { await espera; await ok(route) })
    await llegarAlPago(page)

    await expect(page.getByRole('status').filter({ hasText: 'Cargando métodos de pago' })).toBeVisible()
    await expect(page.getByText('Próximamente')).toHaveCount(0)
    await expect(page.getByRole('radio')).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeDisabled()

    liberar()
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeEnabled()
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeEnabled()
  })

  test('429 una vez: reintenta solo y luego habilita el pago', async ({ page }) => {
    await mockApis(page, (route, n) => (n === 1 ? falla(429)(route) : ok(route)))
    await llegarAlPago(page)
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeEnabled({ timeout: 10_000 })
    await expect(page.getByText('Próximamente')).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeEnabled()
  })

  test('500 persistente: mensaje con Reintentar, Pagar deshabilitado y sin «Próximamente»', async ({ page }) => {
    let fallar = true
    await mockApis(page, (route) => (fallar ? falla(500)(route) : ok(route)))
    await llegarAlPago(page)

    const reintentar = page.getByRole('button', { name: 'Reintentar' })
    await expect(reintentar).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('alert').filter({ hasText: 'No pudimos cargar los métodos de pago' })).toBeVisible()
    await expect(page.getByText('Próximamente')).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeDisabled()

    fallar = false
    await reintentar.click()
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeEnabled()
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeEnabled()
  })

  test('éxito sin métodos publicados: sigue mostrando «Próximamente» (config confirmada)', async ({ page }) => {
    await mockApis(page, (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({}) }))
    await llegarAlPago(page)
    await expect(page.getByText('Próximamente').first()).toBeVisible()
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeDisabled()
  })
})
