import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

async function sesionDueñoPlanGratis(page: Page) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/tenant/info')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: {
            planNombre: 'EMPRENDEDOR',
            features: { pos: false, crm: false, compras: false, reportes: false, ai: false, api: false },
          },
        }),
      })
      return
    }
    if (path.includes('/billing/planes')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([
          {
            id: 1,
            nombre: 'EMPRENDEDOR',
            descripcion: 'Gratis',
            precioUsd: 0,
            maxProductos: 20,
            maxUsuarios: 1,
            tienePos: false,
            tieneCompras: false,
            tieneReportes: false,
            tieneAi: false,
            tieneApi: false,
          },
        ]),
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

test.describe('Sistema — planes y caja', () => {
  test('aunque el API marque tienePos false, el plan gratis incluye la caja', async ({ page }) => {
    await sesionDueñoPlanGratis(page)
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/billing/planes', { waitUntil: 'domcontentloaded' })

    // df3127371 / b9459e37e: /admin/* del vendedor lleva al prefijo de su plan y AdminPlanes ya no existe.
    await expect(page).toHaveURL(/\/emprendedor\/opciones\/plan/)
    await expect(page.getByRole('heading', { name: 'Tu Plan', level: 1 })).toBeVisible()

    // Con features.pos=false en /tenant/info, el menú del plan gratis igual ofrece la caja.
    const menu = page.getByRole('navigation', { name: 'Navegación emprendedor' })
    await expect(menu.getByRole('link', { name: 'Caja (POS)' })).toBeVisible()
  })
})
