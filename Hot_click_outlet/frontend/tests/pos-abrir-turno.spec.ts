import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const AUTH = {
  state: {
    token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
    refreshToken: null,
    userId: 1,
    userEmail: 'caja@hotclick.test',
    userRole: 'EMPRENDEDOR',
    userName: 'Caja',
    empresaId: 1,
    empresaSlug: 'demo',
    empresaNombre: 'Demo',
    permissions: [],
    roles: ['EMPRENDEDOR'],
  },
  version: 0,
}

const PRODUCTO = { id: 1, nombreProducto: 'Mouse', precioVenta: 5000, stockActual: 4 }
const json = (data: unknown) => ({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })

/** API simulada con turno de verdad: GET /activo devuelve `data: null` hasta que se llama a /abrir. */
async function mockApiConTurno(page: Page) {
  const estado = { turnoAbierto: false, montoAbrir: null as number | null, ventas: 0 }
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    const method = route.request().method()
    if (path.endsWith('/pos/caja/abrir') && method === 'POST') {
      estado.montoAbrir = (route.request().postDataJSON() as { montoInicial: number }).montoInicial
      estado.turnoAbierto = true
      await route.fulfill(json({ id: 9, estado: 'ABIERTO', montoInicial: estado.montoAbrir }))
      return
    }
    if (path.endsWith('/pos/caja/activo')) {
      await route.fulfill(json(estado.turnoAbierto ? { id: 9, estado: 'ABIERTO', montoInicial: estado.montoAbrir } : null))
      return
    }
    if (path.endsWith('/pos/venta') && method === 'POST') {
      if (!estado.turnoAbierto) {
        await route.fulfill({
          status: 400,
          contentType: 'application/json',
          body: JSON.stringify({ success: false, message: 'Abrí caja antes de vender: no tenés un turno abierto.', data: { codigo: 'POS_TURNO_REQUERIDO' } }),
        })
        return
      }
      estado.ventas += 1
      await route.fulfill(json({ numeroPedido: 'POS-TEST', totalPedido: 5000, metodoPago: 'EFECTIVO', items: [] }))
      return
    }
    if (path.includes('/productos/pos/categoria/')) { await route.fulfill(json([PRODUCTO])); return }
    if (path.includes('/productos/pos/categorias')) { await route.fulfill(json([{ id: 1, nombreCategoria: 'Accesorios' }])); return }
    await route.fulfill(json([]))
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, AUTH)
  return estado
}

test.describe('POS: abrir turno antes de vender', () => {
  test('sin turno no hay insignia: pide el monto inicial, abre y recién ahí se vende', async ({ page }) => {
    const estado = await mockApiConTurno(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })

    await expect(page.getByRole('heading', { name: 'Abrí el turno' })).toBeVisible()
    await expect(page.getByText('Turno activo')).toHaveCount(0)

    await page.getByRole('button', { name: '₡20.000' }).click()
    await page.getByRole('button', { name: /Abrir turno — ₡20\.000/ }).click()

    await expect(page.getByRole('heading', { name: 'Caja (POS)' })).toBeVisible()
    await expect(page.getByText('Turno activo')).toBeVisible()
    expect(estado.montoAbrir).toBe(20000)

    await page.getByRole('button', { name: 'Accesorios' }).click()
    await page.getByRole('button', { name: /Mouse/ }).click()
    await page.getByRole('button', { name: /Cobrar/i }).first().click()
    await page.getByRole('button', { name: /Exacto/ }).click()
    await page.getByRole('button', { name: 'Confirmar cobro' }).click()
    await expect.poll(() => estado.ventas).toBe(1)
  })

  test('si el backend dice que no hay turno al cobrar, vuelve al paso de apertura', async ({ page }) => {
    const estado = await mockApiConTurno(page)
    estado.turnoAbierto = true
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Turno activo')).toBeVisible()

    estado.turnoAbierto = false // el turno se cerró por otro lado
    await page.getByRole('button', { name: 'Accesorios' }).click()
    await page.getByRole('button', { name: /Mouse/ }).click()
    await page.getByRole('button', { name: /Cobrar/i }).first().click()
    await page.getByRole('button', { name: /Exacto/ }).click()
    await page.getByRole('button', { name: 'Confirmar cobro' }).click()

    await expect(page.getByRole('heading', { name: 'Abrí el turno' })).toBeVisible()
    await expect(page.getByText('Turno activo')).toHaveCount(0)
  })
})
