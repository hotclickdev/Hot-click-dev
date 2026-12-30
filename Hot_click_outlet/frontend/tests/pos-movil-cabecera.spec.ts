import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

// QA noche F5-004/F5-005: la cabecera de la caja y el historial no deben cortarse en móvil.
function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const json = (data: unknown) => ({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })

async function preparar(page: Page, tema: 'light' | 'dark') {
  const auth = {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null, userId: 1, userEmail: 'caja@hotclick.test', userRole: 'EMPRENDEDOR', userName: 'Caja',
      empresaId: 1, empresaSlug: 'demo', empresaNombre: 'Demo', permissions: [], roles: ['EMPRENDEDOR'],
    },
    version: 0,
  }
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    await route.fulfill(json(path.endsWith('/pos/caja/activo') ? null : []))
  })
  await page.addInitScript(([a, t]) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(a))
    localStorage.setItem('hotclick-ui', JSON.stringify({ state: { theme: t }, version: 0 }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, [auth, tema] as const)
}

const VIEWPORTS = [
  { w: 360, h: 740 }, { w: 390, h: 844 }, { w: 768, h: 1024 }, { w: 1440, h: 900 },
]

for (const tema of ['light', 'dark'] as const) {
  for (const vp of VIEWPORTS) {
    test(`cabecera POS e historial sin desborde ni botones cortados (${vp.w}px, ${tema})`, async ({ page }) => {
      await preparar(page, tema)
      await page.setViewportSize({ width: vp.w, height: vp.h })

      for (const [ruta, nombre] of [['/admin/pos', 'Reportar'], ['/admin/pos/historial', 'Reportar']] as const) {
        await page.goto(ruta, { waitUntil: 'domcontentloaded' })
        const reportar = page.getByRole('button', { name: /reportar/i }).first()
        await expect(reportar, `${ruta}: ${nombre}`).toBeVisible()
        const caja = await reportar.boundingBox()
        expect(caja).not.toBeNull()
        expect(caja!.x).toBeGreaterThanOrEqual(0)
        expect(caja!.x + caja!.width).toBeLessThanOrEqual(vp.w + 0.5)
        const ancho = await page.evaluate(() => document.documentElement.scrollWidth)
        expect(ancho, `${ruta} desborda`).toBeLessThanOrEqual(vp.w)
      }

      // Historial: CSV y Reportar dentro del viewport.
      const csv = page.getByRole('button', { name: /csv/i })
      await expect(csv).toBeVisible()
      const c = await csv.boundingBox()
      expect(c!.x + c!.width).toBeLessThanOrEqual(vp.w + 0.5)
    })
  }
}
