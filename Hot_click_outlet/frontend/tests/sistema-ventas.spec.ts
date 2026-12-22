import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

async function sesionDueñoSinPosEnPlan(page: Page) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/tenant/info')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: {
            planNombre: 'FREE',
            features: { pos: false, crm: false, compras: false, reportes: false, ai: false, api: false },
          },
        }),
      })
      return
    }
    if (path.includes('/pos/caja/activo')) {
      await route.fulfill({
        status: 404,
        contentType: 'application/json',
        body: JSON.stringify({ success: false, message: 'Sin turno' }),
      })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
  await page.addInitScript((auth: unknown) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
  }, {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null,
      userId: 1,
      userEmail: 'dueno@hotclick.test',
      userRole: 'EMPRENDEDOR',
      userName: 'Dueño',
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: ['EMPRENDEDOR'],
    },
    version: 0,
  })
}

test.describe('Sistema — ventas de mostrador', () => {
  test('los pedidos del dueño salen de /admin; la caja real sigue en POS', async ({ page }) => {
    await sesionDueñoSinPosEnPlan(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pedidos', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/pedidos/)

    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    // La caja del dueño vive en el prefijo de su plan (956246915); /admin/pos solo redirige.
    await expect(page).toHaveURL(/\/emprendedor\/pos$/)
    await expect(page.getByRole('heading', { name: /abrí el turno/i })).toBeVisible()
  })
})

test('Ventas y pedidos de Sistema no consulta el feature pos del plan', () => {
  const raiz = dirname(fileURLToPath(import.meta.url))
  const pagina = readFileSync(join(raiz, '../src/pages/admin/SistemaVentasPedidos.tsx'), 'utf8')
  expect(pagina).not.toContain('hasFeature')
  expect(pagina).not.toContain('usePlan')
  expect(pagina).toContain("to=\"/admin/pos\"")
  expect(pagina).toContain('Creá un pedido')
})
