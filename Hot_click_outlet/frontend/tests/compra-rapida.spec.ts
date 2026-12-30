import { test, expect, type Page, type Route } from '@playwright/test'
import { mockApisAcc, sembrarSesion } from './helpers/accFixtures'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Compra rápida (VITE_FF_COMPRA_RAPIDA): cuenta los toques «ficha → pantalla de pago» y «checkout invitado → Pagar»
 * con la API simulada (nunca se paga de verdad: el POST de pago se intercepta y se rechaza).
 * Se corre dos veces para comparar: `E2E_FF_COMPRA_RAPIDA=false` (antes) y `=true` (después).
 * Convención de la auditoría: cada toque en botón, enlace, casilla o campo cuenta 1; escribir no suma.
 */
const RAPIDO = process.env.E2E_FF_COMPRA_RAPIDA === 'true'

const PRODUCTO = {
  id: 1, nombreProducto: 'Mouse inalámbrico', precioVenta: 5000, stockActual: 8,
  empresaNombre: 'Tienda de prueba', empresaSlug: 'tienda-prueba', categoriaNombre: 'Accesorios',
  descripcion: 'Mouse de prueba.', garantiaDias: 0,
}

function json(route: Route, data: unknown, status = 200) {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
}

async function preparar(page: Page, enPedido: unknown[] = []) {
  const pagos: string[] = []
  await page.setViewportSize({ width: 390, height: 844 })
  await page.addInitScript((items) => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    if ((items as unknown[]).length > 0) {
      localStorage.setItem('hotclick-cart', JSON.stringify({ state: { items, cartUpdatedAt: Date.now() }, version: 0 }))
    }
  }, enPedido)
  await page.route('**/api/**', async (route) => {
    const { pathname } = new URL(route.request().url())
    if (pathname.includes('/payments/') || pathname.includes('/sinpe/')) {
      pagos.push(pathname)
      return route.fulfill({ status: 500, contentType: 'application/json', body: JSON.stringify({ message: 'simulado' }) })
    }
    if (pathname.includes('/public/checkout-config')) return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ tarjetaOnvo: true }) })
    if (/\/api\/productos\/1$/.test(pathname)) return json(route, PRODUCTO)
    return json(route, [])
  })
  return pagos
}

test.describe(`Compra rápida (${RAPIDO ? 'encendida' : 'apagada'})`, () => {
  test('ficha → pantalla de pago: toques', async ({ page }) => {
    await preparar(page)
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    let toques = 0
    const tocar = async (accion: () => Promise<unknown>) => { await accion(); toques += 1 }

    if (RAPIDO) {
      await expect(page.getByRole('button', { name: /^Agregar al pedido$/ }).last()).toBeVisible()
      await tocar(() => page.getByRole('button', { name: /^Comprar ahora/ }).last().click())
    } else {
      await expect(page.getByRole('button', { name: /^Agregar/ }).last()).toBeVisible()
      await expect(page.getByRole('button', { name: /^Comprar ahora/ })).toHaveCount(0)
      await tocar(() => page.getByRole('button', { name: /^Agregar/ }).last().click())
      await tocar(() => page.getByRole('link', { name: /Ver pedido/ }).or(page.getByRole('button', { name: /Ver pedido/ })).first().click())
      await tocar(() => page.getByRole('button', { name: /^Continuar/ }).first().click())
    }
    await expect(page).toHaveURL(/\/checkout/)
    console.log(`TOQUES ficha→pago (${RAPIDO ? 'después' : 'antes'}): ${toques}`)
    expect(toques).toBe(RAPIDO ? 1 : 3)
  })

  test('«Comprar ahora» conserva el carrito y avisa', async ({ page }) => {
    test.skip(!RAPIDO, 'solo con la bandera encendida')
    await preparar(page, [{ id: 9, nombre: 'Cable', precio: 2000, cantidad: 1, stock: 5 }])
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: /^Comprar ahora/ }).last().click()
    await expect(page).toHaveURL(/\/checkout/)
    await expect(page.getByText(/Ya tenías 1 en tu pedido/)).toBeVisible()
    const carrito = await page.evaluate(() => JSON.parse(localStorage.getItem('hotclick-cart') ?? '{}').state.items.map((i: { id: number }) => i.id).sort())
    expect(carrito).toEqual([1, 9])
  })

  test('checkout invitado → Pagar: toques y pago solo simulado', async ({ page }) => {
    const pagos = await preparar(page, [{ id: 1, nombre: 'Mouse inalámbrico', precio: 5000, cantidad: 1, stock: 8 }])
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    let toques = 0
    const tocar = async (accion: () => Promise<unknown>) => { await accion(); toques += 1 }

    await tocar(() => page.getByLabel('Correo', { exact: true }).fill('ana@example.com'))
    await tocar(() => page.getByLabel('Teléfono (WhatsApp)').fill('00000002'))
    await tocar(() => page.getByLabel('Nombre completo').fill('Ana Pérez'))
    if (!RAPIDO) await tocar(() => page.getByRole('button', { name: 'Continuar a entrega' }).click())
    await tocar(() => page.getByLabel('Provincia').selectOption('San José'))
    await tocar(() => page.getByLabel('Cantón').selectOption('Escazú'))
    await tocar(() => page.getByLabel('Señas exactas').fill('Barrio Escalante, casa 12'))
    if (!RAPIDO) {
      await tocar(() => page.getByRole('button', { name: 'Continuar al pago' }).click())
      await expect(page.getByRole('heading', { name: '¿Cómo querés pagar?' })).toBeVisible()
    }
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeEnabled()
    // El método por defecto es SINPE (pide cédula); se elige Tarjeta, que cuenta 1 toque en ambos modos.
    await tocar(() => page.getByRole('radio', { name: /^Tarjeta/ }).check({ force: true }))
    await tocar(() => page.getByRole('checkbox', { name: /Autorizo/ }).check())
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeVisible()
    await tocar(() => page.getByRole('button', { name: /^Pagar ₡/ }).click())
    await expect.poll(() => pagos.length).toBeGreaterThan(0)
    console.log(`TOQUES checkout invitado→Pagar (${RAPIDO ? 'después' : 'antes'}): ${toques}`)
    expect(toques).toBe(RAPIDO ? 9 : 11)
  })

  test('checkout rápido: validación en línea, ?paso= no rompe y el total queda a la vista', async ({ page }) => {
    test.skip(!RAPIDO, 'solo con la bandera encendida')
    await preparar(page, [{ id: 1, nombre: 'Mouse inalámbrico', precio: 5000, cantidad: 1, stock: 8 }])
    await page.goto('/checkout?paso=3', { waitUntil: 'domcontentloaded' })
    await expect(page.getByLabel('Correo', { exact: true })).toBeVisible()
    await expect(page.getByLabel('Provincia')).toBeVisible()
    await expect(page.getByLabel('Correo', { exact: true })).toHaveAttribute('autocomplete', 'email')
    await expect(page.getByLabel('Correo', { exact: true })).toHaveAttribute('enterkeyhint', 'next')
    await expect(page.getByLabel('Provincia')).toHaveAttribute('autocomplete', 'address-level1')
    await page.getByLabel('Correo', { exact: true }).fill('no-es-correo')
    await page.getByLabel('Nombre completo').focus()
    await expect(page.getByRole('alert').first()).toBeVisible()
    const pagar = page.getByRole('button', { name: /^Pagar ₡/ })
    await expect(pagar).toBeInViewport()
    // Pagar con datos incompletos no avanza: marca el primer campo con error.
    await page.getByRole('checkbox', { name: /Autorizo/ }).check()
    await pagar.click()
    await expect(page.locator('[aria-invalid="true"]').first()).toBeVisible()
  })

  test('«Volver a comprar»: llena el carrito con lo vigente y nombra lo que no se pudo', async ({ page }) => {
    test.skip(!RAPIDO, 'solo con la bandera encendida')
    await page.setViewportSize({ width: 390, height: 844 })
    await sembrarSesion(page)
    await mockApisAcc(page)
    const prod = (id: number, extra: Record<string, unknown> = {}) => (route: Route) =>
      json(route, { id, nombreProducto: `Producto ${id}`, precioVenta: 10000, stockActual: 5, ...extra })
    await page.route('**/api/productos/713', prod(713)) // Sofá: vigente
    await page.route('**/api/productos/868', prod(868, { talla: 'S-M' })) // Bloques: pide elegir talla
    await page.route('**/api/productos/620', prod(620, { stockActual: 0 })) // Auriculares y sillón (mismo id en el fixture): agotado
    await page.goto('/mis-pedidos?pedido=ORD-10482', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('link', { name: /^Ver Sofá de sala dos plazas/ })).toHaveAttribute('href', '/productos/713')
    await page.getByRole('button', { name: 'Volver a comprar' }).click()
    await expect(page).toHaveURL(/\/carrito/)
    const ids = await page.evaluate(() => JSON.parse(localStorage.getItem('hotclick-cart') ?? '{}').state.items.map((i: { id: number }) => i.id))
    expect(ids).toEqual([713])
    await expect(page.getByText(/No agregamos: Auriculares over-ear, Bloques de madera para niños/)).toBeVisible()
  })
})
