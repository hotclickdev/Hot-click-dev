import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Paridad móvil del ticket en Caja: al abrir el drawer se ven y funcionan
 * el selector de cliente, el descuento en colones, el QR con tarjeta y el botón de cobrar.
 */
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

const PRODUCTO = {
  id: 1,
  nombreProducto: 'Mouse',
  precioVenta: 5000,
  stockActual: 4,
}

const CLIENTE = {
  id: 7,
  nombre: 'Ana',
  apellidoPaterno: 'Mora',
  telefono: '88888888',
}

async function mockCaja(page: Page) {
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    const method = route.request().method()
    if (path.includes('/pos/venta') && method !== 'GET') {
      await route.fulfill({ status: 500, contentType: 'application/json', body: '{}' })
      return
    }
    if (path.includes('/pos/qr') && method !== 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: { token: 'tok-qr', metodoPago: 'SINPE', metodosHabilitados: ['SINPE'], total: 5000 } }),
      })
      return
    }
    if (path.includes('/crm/clientes/buscar')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [CLIENTE] }) })
      return
    }
    if (path.includes('/pos/caja/activo')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: { id: 1, estado: 'ABIERTA' } }) })
      return
    }
    if (path.includes('/productos/pos/categoria/')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [PRODUCTO] }) })
      return
    }
    if (path.includes('/productos/pos/categorias')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [{ id: 1, nombreCategoria: 'Accesorios' }] }) })
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, AUTH)
}

test.describe('POS móvil: drawer del ticket completo', () => {
  test('abre con producto y muestra cliente, descuento, QR y cobrar', async ({ page }) => {
    await mockCaja(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Caja (POS)' })).toBeVisible()

    await page.getByRole('button', { name: 'Accesorios' }).click()
    await page.getByRole('button', { name: /Mouse/ }).click()

    await page.locator('[data-pos-ticket-open]').click()
    const drawer = page.getByRole('dialog', { name: 'Factura' })
    await expect(drawer).toBeVisible()

    await expect(drawer.getByRole('button', { name: /Cliente: Mostrador/ })).toBeVisible()
    await expect(drawer.locator('input[placeholder="0"]')).toBeVisible()
    await expect(drawer.getByRole('button', { name: 'QR pago con tarjeta (cliente)' })).toBeVisible()
    await expect(drawer.getByRole('button', { name: 'Cobrar' })).toBeEnabled()

    // Elegir cliente real desde el selector dentro del drawer.
    await drawer.getByRole('button', { name: /Cliente: Mostrador/ }).click()
    await drawer.getByPlaceholder('Nombre, correo o teléfono…').fill('Ana')
    await drawer.getByRole('button', { name: /Ana Mora/ }).click()
    await expect(drawer.getByRole('button', { name: /Ana/ }).first()).toBeVisible()

    // Descuento en colones: actualiza el total y deshabilita el QR.
    const inputDescuento = drawer.locator('input[placeholder="0"]')
    await inputDescuento.fill('1000')
    await expect(drawer.getByText('-₡1.000')).toBeVisible()
    await expect(drawer.getByText('₡4.000')).toBeVisible()
    await expect(drawer.getByRole('button', { name: 'QR pago con tarjeta (cliente)' })).toBeDisabled()
    await inputDescuento.fill('0')

    // QR sin descuento: genera la sesión y pasa a la pantalla de QR.
    await drawer.getByRole('button', { name: 'QR pago con tarjeta (cliente)' }).click()
    await expect(drawer).toHaveCount(0)
    await expect(page.getByText('Esperando confirmación del pago del cliente…')).toBeVisible()
    await expect(page.getByText('Monto exacto:')).toBeVisible()
  })

  test('Cobrar en el drawer lo cierra y pasa al cobro', async ({ page }) => {
    await mockCaja(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Accesorios' }).click()
    await page.getByRole('button', { name: /Mouse/ }).click()

    await page.locator('[data-pos-ticket-open]').click()
    const drawer = page.getByRole('dialog', { name: 'Factura' })
    await expect(drawer).toBeVisible()

    await drawer.getByRole('button', { name: 'Cobrar' }).click()
    await expect(drawer).toHaveCount(0)
    await expect(page.getByText('Método de pago')).toBeVisible()
  })
})
