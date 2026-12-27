import { test, expect, type Page, type Route } from '@playwright/test'

/**
 * «Entregas» del negocio (fase 2): pedidos por etapa y un solo botón por pedido.
 * Solo corre con el interruptor encendido: `E2E_FF_ENTREGAS_PASOS=true npx playwright test tests/entregas-pasos.spec.ts`.
 */
test.skip(process.env.E2E_FF_ENTREGAS_PASOS !== 'true', 'VITE_FF_ENTREGAS_PASOS apagado')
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
    userEmail: 'emprendedor@hotclick.test',
    userRole: 'EMPRENDEDOR',
    userName: 'Emprendedor',
    empresaId: 1,
    empresaSlug: 'demo',
    empresaNombre: 'Demo',
    permissions: [],
    roles: ['EMPRENDEDOR'],
    correoVerificado: true,
  },
  version: 0,
}

type Cambio = { url: string; metodo: string; cuerpo: string | null }

async function abrir(page: Page, ancho: number, pedidos: Record<string, unknown>[]): Promise<Cambio[]> {
  const cambios: Cambio[] = []
  await page.route('**/api/**', async (route: Route) => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    if (path.includes('/tenant/info')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }) })
      return
    }
    if (path.includes('/pedidos') && req.method() === 'GET') {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(pedidos) })
      return
    }
    if (path.includes('/pedidos') && req.method() !== 'GET') {
      cambios.push({ url: path, metodo: req.method(), cuerpo: req.postData() })
      await route.fulfill({ status: 200, contentType: 'application/json', body: '{}' })
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
  }, AUTH)
  await page.setViewportSize({ width: ancho, height: 844 })
  await page.goto('/emprendedor/pedidos', { waitUntil: 'domcontentloaded' })
  return cambios
}

const hoy = new Date().toISOString()
const PEDIDOS = [
  { id: 1, nombreCliente: 'Ana Mora', total: 18500, estado: 'PAGADO', metodoEnvio: 'RETIRO_EN_TIENDA', fechaCreacion: hoy, items: [] },
  { id: 2, nombreCliente: 'Luis Rojas', total: 32000, estado: 'PREPARANDO', metodoEnvio: 'ENVIO_PROPIO_NEGOCIO', fechaCreacion: hoy, items: [] },
  { id: 3, nombreCliente: 'Sofía Vega', total: 9900, estado: 'ENVIADO', metodoEnvio: 'ENVIO_A_DOMICILIO', fechaCreacion: hoy, items: [] },
]

for (const ancho of [390, 1440]) {
  test.describe(`Entregas a ${ancho} px`, () => {
    test('chips por etapa con número y un solo botón por pedido', async ({ page }) => {
      await abrir(page, ancho, PEDIDOS)
      await expect(page.getByRole('button', { name: 'Por preparar (1)' })).toBeVisible({ timeout: 20_000 })
      await expect(page.getByRole('button', { name: 'Listo (1)' })).toBeVisible()
      await expect(page.getByRole('button', { name: 'En camino (1)' })).toBeVisible()
      await expect(page.getByRole('button', { name: 'Ya lo preparé' })).toBeVisible()
      await expect(page.getByRole('button', { name: 'Salí a entregarlo' })).toBeVisible()
      await page.getByRole('button', { name: 'En camino (1)' }).click()
      await expect(page.getByText('avanza solo con el rastreo')).toBeVisible()
    })

    test('«Ya lo preparé» muestra Deshacer y no guarda si se deshace', async ({ page }) => {
      const cambios = await abrir(page, ancho, PEDIDOS)
      await page.getByRole('button', { name: 'Ya lo preparé' }).click({ timeout: 20_000 })
      await expect(page.getByText('Se guarda en unos segundos…')).toBeVisible()
      await page.getByRole('button', { name: 'Deshacer' }).click()
      await page.waitForTimeout(5500)
      expect(cambios).toHaveLength(0)
      await expect(page.getByRole('button', { name: 'Ya lo preparé' })).toBeVisible()
    })

    test('en un retiro «Ya lo preparé» manda LISTO_RETIRO a los 5 segundos', async ({ page }) => {
      const cambios = await abrir(page, ancho, PEDIDOS)
      await page.getByRole('button', { name: 'Ya lo preparé' }).click({ timeout: 20_000 })
      await expect.poll(() => cambios.length, { timeout: 12_000 }).toBe(1)
      expect(cambios[0].url).toBe('/api/pedidos/1/estado')
      expect(cambios[0].cuerpo).toContain('LISTO_RETIRO')
    })
  })
}
