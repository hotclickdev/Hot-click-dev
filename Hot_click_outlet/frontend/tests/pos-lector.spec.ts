/**
 * Pistola de códigos en la caja: escribe el código de golpe y manda Enter sin esperar la búsqueda.
 * API simulada con demora. Run: pnpm exec playwright test tests/pos-lector.spec.ts
 */
import { test, expect, type Page } from '@playwright/test'
import { payloadAuth } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const CINTA = { id: 1, nombreProducto: 'Cinta', barcode: '7501001', sku: 'CIN-1', precioVenta: 1500, stockActual: 9 }
const MARTILLO = { id: 2, nombreProducto: 'Martillo', barcode: '7501002', sku: 'MAR-1', precioVenta: 6000, stockActual: 9 }
const MAZO = { id: 3, nombreProducto: 'Martillo de goma', barcode: '7501003', sku: 'MAR-2', precioVenta: 4000, stockActual: 9 }
const AGOTADO = { id: 4, nombreProducto: 'Serrucho', barcode: '7501004', sku: 'SER-1', precioVenta: 8000, stockActual: 0 }
const PRODUCTOS = [CINTA, MARTILLO, MAZO, AGOTADO]

/** Igual que el servidor: nombre parcial, o SKU / código de barras exacto. */
const buscar = (q: string) => PRODUCTOS.filter((p) =>
  p.nombreProducto.toLowerCase().includes(q.toLowerCase()) || p.sku === q || p.barcode === q)

async function abrirCaja(page: Page, demoraMs: (q: string) => number = () => 150) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    let data: unknown = []
    if (url.pathname.includes('/pos/caja/activo')) data = { id: 1, estado: 'ABIERTA' }
    else if (url.pathname.includes('/productos/pos/categorias')) data = [{ id: 1, nombreCategoria: 'Ferretería' }]
    else if (url.pathname.includes('/productos/pos/categoria/')) data = PRODUCTOS
    else if (url.pathname.endsWith('/productos/buscar')) {
      const q = url.searchParams.get('q') ?? ''
      await new Promise((listo) => setTimeout(listo, demoraMs(q)))
      if (q === 'falla') return route.fulfill({ status: 500, json: { success: false } })
      data = buscar(q)
    }
    return route.fulfill({ json: { success: true, data } })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, payloadAuth())
  await page.setViewportSize({ width: 1280, height: 800 })
  await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
  const caja = page.locator('[data-pos-search]')
  await expect(caja).toBeVisible()
  await expect(page.getByRole('button', { name: /Cinta/ })).toBeVisible()
  await caja.focus()
  return caja
}

/** Ráfaga de teclas sin pausas y Enter inmediato, como la pistola. */
async function leer(page: Page, codigo: string) {
  await page.keyboard.type(codigo)
  await page.keyboard.press('Enter')
}

const cantidades = (page: Page) => page.locator('aside [data-pos-qty]')

test('una lectura con Enter inmediato agrega el producto y vacía la caja de texto', async ({ page }) => {
  const caja = await abrirCaja(page)
  await leer(page, CINTA.barcode)
  await expect(caja).toHaveValue('')
  await expect(cantidades(page)).toHaveCount(1)
  await expect(page.locator('aside').getByText('Cinta', { exact: true })).toBeVisible()
  await expect(caja).toBeFocused()
})

test('dos lecturas seguidas agregan cada una lo suyo, aunque la primera tarde más', async ({ page }) => {
  const caja = await abrirCaja(page, (q) => (q === CINTA.barcode ? 700 : 50))
  await leer(page, CINTA.barcode)
  await leer(page, MARTILLO.barcode)
  await expect(cantidades(page)).toHaveCount(2)
  await expect(cantidades(page).nth(0)).toHaveValue('1')
  await expect(cantidades(page).nth(1)).toHaveValue('1')
  await expect(page.locator('aside').getByText('Cinta', { exact: true })).toBeVisible()
  await expect(page.locator('aside').getByText('Martillo', { exact: true })).toBeVisible()
  await expect(caja).toHaveValue('')
})

test('con «Cinta» en pantalla, leer el Martillo no suma otra Cinta', async ({ page }) => {
  const caja = await abrirCaja(page)
  await caja.fill('Cinta')
  await expect(page.getByRole('button', { name: /Martillo/ })).toHaveCount(0)
  await caja.selectText()
  await leer(page, MARTILLO.barcode)
  await expect(cantidades(page)).toHaveCount(1)
  await expect(page.locator('aside').getByText('Martillo', { exact: true })).toBeVisible()
  await expect(page.locator('aside').getByText('Cinta', { exact: true })).toHaveCount(0)
})

test('leer el mismo código dos veces suma dos unidades', async ({ page }) => {
  await abrirCaja(page)
  await leer(page, CINTA.barcode)
  await leer(page, CINTA.barcode)
  await expect(cantidades(page)).toHaveCount(1)
  await expect(cantidades(page).first()).toHaveValue('2')
})

test('un código desconocido, agotado o con error avisa y no agrega nada', async ({ page }) => {
  const caja = await abrirCaja(page)
  const aviso = page.getByTestId('pos-aviso-lectura')
  await leer(page, '9999999')
  await expect(aviso).toContainText('No encontramos «9999999»')
  await leer(page, AGOTADO.barcode)
  await expect(aviso).toContainText('no tiene existencias')
  await leer(page, 'falla')
  await expect(aviso).toContainText('No pudimos buscar «falla»')
  await expect(cantidades(page)).toHaveCount(0)
  await expect(caja).toHaveValue('')
})

test('si hay varios parecidos no elige: los muestra y la próxima lectura reemplaza el texto', async ({ page }) => {
  const caja = await abrirCaja(page)
  await leer(page, 'martillo')
  await expect(caja).toHaveValue('martillo')
  await expect(page.getByRole('button', { name: /Martillo/ })).toHaveCount(2)
  await expect(cantidades(page)).toHaveCount(0)
  await leer(page, CINTA.barcode)
  await expect(page.locator('aside').getByText('Cinta', { exact: true })).toBeVisible()
  await expect(cantidades(page)).toHaveCount(1)
})
