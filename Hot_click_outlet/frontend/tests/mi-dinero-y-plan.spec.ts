import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function payloadAuth() {
  return {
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
}

async function preparar(page: Page, ancho: number) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    const data = path.includes('/tenant/info') ? { planNombre: 'EMPRENDEDOR', features: {} } : []
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
  }, payloadAuth())
  await page.setViewportSize({ width: ancho, height: 900 })
}

test.describe('Mi dinero y plan (pantalla única)', () => {
  test('rutas viejas llevan a la pestaña correcta y conservan los parámetros', async ({ page }) => {
    await preparar(page, 1280)
    await page.goto('/emprendedor/opciones/cobro', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/dinero-y-plan\?tab=cobro$/)
    await page.goto('/emprendedor/opciones/plan?plan=PYME', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/dinero-y-plan\?plan=PYME&tab=plan$/)
    await page.goto('/emprendedor/opciones/cobro?tab=factura', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/dinero-y-plan\?tab=factura$/)
  })

  test('cuatro pestañas accesibles, con flechas del teclado y un solo título', async ({ page }) => {
    await preparar(page, 1280)
    await page.goto('/emprendedor/dinero-y-plan', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1, name: 'Mi dinero y plan' })).toHaveCount(1)
    const tabs = page.getByRole('tablist', { name: 'Secciones de Mi dinero y plan' }).getByRole('tab')
    await expect(tabs).toHaveText(['Métodos de cobro', 'Factura a HotClick', 'Facturas de pedidos', 'Plan'])
    await expect(tabs.first()).toHaveAttribute('aria-selected', 'true')
    await tabs.first().focus()
    await page.keyboard.press('End')
    await expect(page.getByRole('tab', { name: 'Plan' })).toHaveAttribute('aria-selected', 'true')
    await expect(page).toHaveURL(/tab=plan$/)
  })

  test('en el celular hay flecha para volver a Opciones', async ({ page }) => {
    await preparar(page, 390)
    await page.goto('/emprendedor/dinero-y-plan', { waitUntil: 'domcontentloaded' })
    await page.getByRole('link', { name: 'Volver' }).click()
    await expect(page).toHaveURL(/\/emprendedor\/opciones$/)
  })
})
