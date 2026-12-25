import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const PLANES = [
  { plan: 'EMPRENDEDOR', base: '/emprendedor', ayuda: '/emprendedor/opciones/ayuda' },
  { plan: 'PYME', base: '/pyme', ayuda: '/pyme/ayuda' },
  { plan: 'NEGOCIO_PLUS', base: '/negocio-plus', ayuda: '/negocio-plus/ayuda' },
] as const

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function json(route: Route, body: unknown, status = 200) {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

async function entrar(page: Page, planNombre: string, opciones: { fallaCierre?: boolean } = {}) {
  const cierres: Array<Record<string, unknown>> = []
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/tenant/info')) {
      return json(route, { success: true, data: { planNombre, features: {}, estadoPlan: 'ACTIVO' } })
    }
    if (path.includes('/pos/caja/activo')) {
      return json(route, { success: true, data: { id: 7, estado: 'ABIERTA', montoInicial: 10000, totalEfectivo: 5000 } })
    }
    if (path.endsWith('/pos/caja/7/cerrar')) {
      cierres.push(route.request().postDataJSON() as Record<string, unknown>)
      if (opciones.fallaCierre) return json(route, { success: false, message: 'Falla simulada' }, 500)
      return json(route, { success: true, data: { id: 7, montoDeclarado: 0, diferencia: -15000 } })
    }
    return json(route, { success: true, data: [] })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hc-mm-v1-welcome-seller-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null,
      userId: 1,
      userEmail: 'vendedor@hotclick.test',
      userRole: 'EMPRENDEDOR',
      userName: 'Vendedor',
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: ['EMPRENDEDOR'],
    },
    version: 0,
  })
  return cierres
}

test.describe('Rutas desconocidas del panel (F2-25)', () => {
  for (const { plan, base, ayuda } of PLANES) {
    for (const ruta of ['no-existe', 'opciones/no/existe', 'pos/no-existe']) {
      test(`${plan}: /${ruta} muestra 404 con salida al panel`, async ({ page }) => {
        await entrar(page, plan)
        await page.goto(`${base}/${ruta}`, { waitUntil: 'domcontentloaded' })

        await expect(page.getByRole('heading', { name: 'No encontramos esta pantalla' })).toBeVisible()
        await expect(page.getByRole('link', { name: 'Ver ayuda' })).toHaveAttribute('href', ayuda)
        await page.getByRole('link', { name: 'Ir al inicio del panel' }).click()
        await expect(page).toHaveURL(new RegExp(`${base}/?$`))
        await expect(page.getByRole('heading', { name: 'No encontramos esta pantalla' })).toHaveCount(0)
      })
    }
  }

  test('en móvil el 404 conserva la barra inferior y no desborda', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 780 })
    await entrar(page, 'PYME')
    await page.goto('/pyme/no-existe', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'No encontramos esta pantalla' })).toBeVisible()
    await expect(page.getByRole('navigation').filter({ visible: true }).first()).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
  })

  test('una ruta válida no cae en el comodín', async ({ page }) => {
    await entrar(page, 'PYME')
    await page.goto('/pyme/reportes', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Reportes' }).first()).toBeVisible()
    await expect(page.getByRole('heading', { name: 'No encontramos esta pantalla' })).toHaveCount(0)
  })
})

test('la ruta retirada /admin/categorias lleva al vendedor a una pantalla con salida', async ({ page }) => {
  await entrar(page, 'PYME')
  await page.goto('/admin/categorias', { waitUntil: 'domcontentloaded' })
  await expect(page).toHaveURL(/\/pyme/)
  await expect(page.locator('main, h1').first()).toBeVisible()
})

test.describe('Cierre de caja con ₡0 contados (F2-12)', () => {
  const abrirCuadre = async (page: Page) => {
    await page.goto('/pyme/pos/caja', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Cerrar turno con ₡0 en caja' }).click()
    return page.getByRole('dialog', { name: '¿Cerrar el turno con ₡0?' })
  }

  test('pide confirmación, se puede volver a contar y solo al confirmar cierra con 0', async ({ page }) => {
    const cierres = await entrar(page, 'PYME')
    const dialogo = await abrirCuadre(page)
    await expect(dialogo.getByText(/faltante de ₡15/)).toBeVisible()

    await dialogo.getByRole('button', { name: 'Volver a contar' }).click()
    await expect(dialogo).toHaveCount(0)
    expect(cierres).toHaveLength(0)

    await page.getByRole('button', { name: 'Cerrar turno con ₡0 en caja' }).click()
    await dialogo.getByRole('button', { name: 'Sí, cerrar con ₡0' }).click()
    await expect(page.getByText('Efectivo contado')).toBeVisible()
    expect(cierres).toEqual([{ montoDeclarado: 0, notas: '' }])
  })

  test('con efectivo contado cierra directo, sin confirmación', async ({ page }) => {
    const cierres = await entrar(page, 'PYME')
    await page.goto('/pyme/pos/caja', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: '+' }).first().click()
    await page.getByRole('button', { name: 'Cerrar turno', exact: true }).click()
    await expect.poll(() => cierres.length).toBe(1)
    expect(Number(cierres[0]?.montoDeclarado)).toBeGreaterThan(0)
  })

  test('si el servidor falla, el turno sigue abierto y se puede reintentar', async ({ page }) => {
    const cierres = await entrar(page, 'PYME', { fallaCierre: true })
    const dialogo = await abrirCuadre(page)
    await dialogo.getByRole('button', { name: 'Sí, cerrar con ₡0' }).click()
    await expect.poll(() => cierres.length).toBe(1)
    await expect(dialogo).toHaveCount(0)
    await expect(page.getByRole('button', { name: 'Cerrar turno con ₡0 en caja' })).toBeEnabled()
  })
})
