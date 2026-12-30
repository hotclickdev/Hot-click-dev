/**
 * Provocación de errores / edge en wizards PYME (local Playwright).
 * Run: pnpm exec playwright test tests/seller-wizard-errors.spec.ts
 */
import { test, expect, type Page, type Route } from '@playwright/test'
import { entrarSeller } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

test.describe('Wizard errores / edge PYME', () => {
  test('bodega: Guardar vacío marca todos los campos y enfoca el primero', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    let envios = 0
    await page.route('**/api/bodegas', async (route: Route) => {
      if (route.request().method() === 'POST') envios += 1
      return route.fallback()
    })
    await page.goto('/pyme/bodegas/nueva', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Guardar bodega' }).click()
    for (const texto of ['El nombre es obligatorio.', 'Elegí la provincia.', 'Elegí el cantón.', 'Escribí la dirección exacta.']) {
      await expect(page.getByText(texto)).toBeVisible()
    }
    await expect(page.getByLabel('Nombre de la bodega')).toBeFocused()
    expect(envios).toBe(0)
  })

  test('producto catálogo: Continuar en identidad vacía muestra alert', async ({ page }) => {
    await entrarSeller(page, 'PYME', { categorias: true })
    await page.goto('/pyme/productos/nuevo/catalogo', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Paso 2 de 5')).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('heading', { name: 'Foto del producto' })).toBeVisible()
    // Foto es opcional → avanza a identidad
    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByText('Paso 3 de 5')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Nombre y categoría' })).toBeVisible()
    await page.getByRole('button', { name: 'Continuar' }).click()
    const alerta = page.getByRole('alert')
    await expect(alerta).toBeVisible()
    await expect(alerta).toHaveText('Escribí el nombre del producto.')
    await expect(page.getByText('Paso 3 de 5')).toBeVisible()
  })

  test('bodega: una tarifa de envío inválida abre «Más opciones»', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await page.goto('/pyme/bodegas/nueva', { waitUntil: 'domcontentloaded' })
    const opciones = page.getByRole('button', { name: /Más opciones/ })
    await opciones.click()
    await page.getByRole('switch', { name: 'Activar envío propio en esta bodega' }).click()
    await page.getByLabel('Tarifa por viaje (₡)').fill('10,5')
    await opciones.click()
    await expect(page.getByLabel('Tarifa por viaje (₡)')).toBeHidden()
    await page.getByRole('button', { name: 'Guardar bodega' }).click()
    await expect(opciones).toHaveAttribute('aria-expanded', 'true')
    await expect(page.getByText(/La tarifa tiene que ser un monto entero/)).toBeVisible()
  })

  test('bodega: pide teléfono, lo manda y muestra el límite del plan (403)', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    let cuerpo: Record<string, unknown> | null = null
    await page.route('**/api/bodegas', async (route: Route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      cuerpo = route.request().postDataJSON() as Record<string, unknown>
      await route.fulfill({
        status: 403,
        contentType: 'application/json',
        body: JSON.stringify({
          error: 'LIMIT_REACHED',
          message: 'Has alcanzado el límite de bodegas de tu plan (2/2).',
          upgrade: 'Plan actual: «PYME».',
        }),
      })
    })
    // División IGN mínima: el hook la pide a GET /api/division-territorial.
    await page.route('**/api/division-territorial', async (route: Route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: [{
            nombre: 'San José',
            cantones: [{ nombre: 'San José', distritos: ['Carmen', 'Merced'] }],
          }],
        }),
      })
    })
    await page.goto('/pyme/bodegas/nueva', { waitUntil: 'domcontentloaded' })
    await page.getByLabel('Nombre de la bodega').fill('Bodega Central')
    await page.getByRole('combobox', { name: /^Provincia/ }).selectOption('San José')
    await page.getByRole('combobox', { name: /^Cantón/ }).selectOption('San José')
    await expect(page.getByText('No se pudo cargar la división del IGN')).toHaveCount(0)
    await page.getByRole('combobox', { name: /^Distrito/ }).selectOption('Carmen')
    await page.getByLabel('Dirección exacta', { exact: true }).fill('San José, Costa Rica')
    const telefono = page.getByLabel('Teléfono de la bodega')
    // El teléfono del negocio ya viene puesto; se borra para probar que es obligatorio.
    await expect(telefono).toHaveValue('+506 0000-0006')
    await telefono.click()
    await page.keyboard.press('ControlOrMeta+A')
    await page.keyboard.press('Delete')
    await page.getByRole('button', { name: 'Guardar bodega' }).click()
    await expect(page.getByText('El teléfono es obligatorio.')).toBeVisible()
    await page.keyboard.type('00000009')
    await expect(telefono).toHaveValue('+506 0000-0009')
    // Seleccionar todo y escribir reemplaza el número completo, sin perder dígitos.
    await page.keyboard.press('ControlOrMeta+A')
    await page.keyboard.type('00000002')
    await expect(telefono).toHaveValue('+506 0000-0002')
    await page.getByRole('button', { name: 'Guardar bodega' }).click()
    await expect(page.getByText('Has alcanzado el límite de bodegas de tu plan (2/2).')).toBeVisible()
    expect(cuerpo).toMatchObject({
      nombreBodega: 'Bodega Central',
      provincia: 'San José',
      canton: 'San José',
      distrito: 'Carmen',
      direccionExacta: 'San José, Costa Rica',
      permiteRetiroCliente: 'false',
      telefono: '+50600000002',
    })
  })
})

async function pedidoPyme(page: Page, estado: string) {
  await entrarSeller(page, 'PYME')
  await page.route('**/api/pedidos', async (route: Route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        success: true,
        data: [{ id: 41, nombreCliente: 'Ana', total: 17900, estado, items: [{ nombreProducto: 'Taza', cantidad: 1, precioUnitario: 17900 }] }],
      }),
    })
  })
  await page.goto('/pyme/pedidos/41', { waitUntil: 'domcontentloaded' })
}

test.describe('Pedido sin pago confirmado PYME (BUG-02)', () => {
  test('SINPE sin comprobante: esperando pago y sin «Ya lo envié»', async ({ page }) => {
    await pedidoPyme(page, 'PENDIENTE_COMPROBANTE')
    await expect(page.getByText('Esperando pago', { exact: true })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('Podés despacharlo cuando se confirme el pago.')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Ya lo envié' })).toHaveCount(0)
  })

  test('pago confirmado: Por preparar con «Ya lo envié»', async ({ page }) => {
    await pedidoPyme(page, 'PAGADO')
    await expect(page.getByText('Por preparar', { exact: true })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('button', { name: 'Ya lo envié' })).toBeVisible()
  })
})
