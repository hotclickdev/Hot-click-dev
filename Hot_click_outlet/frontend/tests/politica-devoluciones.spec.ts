import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const SESION = {
  state: {
    token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'USUARIO_FINAL' }),
    refreshToken: null, userId: 1, userEmail: 'comprador@hotclick.test', userRole: 'USUARIO_FINAL', userName: 'Ana',
    empresaId: null, empresaSlug: null, empresaNombre: null, permissions: [], roles: ['USUARIO_FINAL'],
  },
  version: 0,
}

async function conPedido(page: Page, estadoPedido: string, devolucion: { permitida: boolean; motivo: string | null }) {
  const pedido = {
    id: 9, numeroPedido: 'ORD-1001', estadoPedido, fechaPedido: '2026-08-20T12:00:00', totalPedido: 8500,
    metodoEnvio: 'RETIRO_EN_TIENDA', devolucion,
    items: [{ cantidad: 1, nombreProducto: 'Taza', precioUnitarioMomento: 8500 }],
  }
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    const data = path.includes('/pedidos/usuario/') ? { content: [pedido], totalPages: 1 } : path.endsWith('/pedidos/9') ? pedido : []
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
  })
  await page.addInitScript((auth) => localStorage.setItem('hotclick-auth', JSON.stringify(auth)), SESION)
  await page.goto('/mis-pedidos?pedido=ORD-1001', { waitUntil: 'domcontentloaded' })
}

async function sinDesborde(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(1)
}

test('pedido en entrega: el botón está bloqueado y dice por qué', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await conPedido(page, 'LISTO_RETIRO', { permitida: false, motivo: 'EN_ENTREGA' })
  const boton = page.getByRole('button', { name: 'Cancelar o devolver' })
  await expect(boton).toBeDisabled()
  await expect(boton).toHaveAccessibleDescription(/en proceso de entrega/)
  await sinDesborde(page)
})

test('pedido pagado sin preparar: se puede pedir la cancelación', async ({ page }) => {
  await conPedido(page, 'PAGADO', { permitida: true, motivo: null })
  await expect(page.getByRole('link', { name: 'Cancelar o devolver' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Cancelar o devolver' })).toHaveCount(0)
})

for (const ancho of [390, 1440]) {
  test(`la política se lee completa y se llega desde Devoluciones (${ancho})`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.route('**/api/**', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: '{"success":true,"data":[]}' }))
    await page.goto('/devoluciones', { waitUntil: 'domcontentloaded' })
    await page.getByRole('link', { name: 'Política de cancelación y devolución' }).click()
    await expect(page).toHaveURL(/\/politica-devoluciones$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Política de cancelación y devolución' })).toBeVisible()
    await expect(page.getByText('Se puede', { exact: true })).toHaveCount(4)
    await expect(page.getByText('No se puede', { exact: true })).toHaveCount(8)
    await expect(page.getByRole('heading', { name: 'Para negocios' })).toBeVisible()
    await sinDesborde(page)
  })
}
