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
    empresaNombre: 'PRUEBA QA',
    permissions: [],
    roles: ['EMPRENDEDOR'],
  },
  version: 0,
}

const json = (data: unknown) => ({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
const rechazo = (message: string, data: Record<string, unknown>) => ({
  status: 400,
  contentType: 'application/json',
  body: JSON.stringify({ success: false, message, data }),
})

async function preparar(page: Page, rutas: Parameters<Page['route']>[1]) {
  await page.route('**/api/**', rutas)
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, AUTH)
}

test.describe('Caja: validaciones del servidor con mensaje claro', () => {
  test('abrir caja rechazada por el servidor muestra el mensaje en español, no el 500 genérico', async ({ page }) => {
    await preparar(page, async (route) => {
      const path = new URL(route.request().url()).pathname
      if (path.endsWith('/pos/caja/abrir')) {
        await route.fulfill(rechazo('x', { codigo: 'POS_MONTO_INICIAL_INVALIDO' }))
        return
      }
      if (path.endsWith('/pos/caja/activo')) { await route.fulfill(json(null)); return }
      await route.fulfill(json([]))
    })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: '₡10.000' }).click()
    await page.getByRole('button', { name: /Abrir turno — ₡10\.000/ }).click()
    await expect(page.getByRole('alert').getByText(/El fondo inicial tiene que ser un monto entre ₡0 y ₡10\.000\.000/)).toBeVisible()
  })

  test('cerrar caja: con ₡0 hay que marcar «No hay efectivo en caja» y el cierre manda montoDeclarado 0', async ({ page }) => {
    let cierre: { montoDeclarado: number } | null = null
    await preparar(page, async (route) => {
      const path = new URL(route.request().url()).pathname
      const method = route.request().method()
      if (path.endsWith('/pos/caja/activo')) {
        await route.fulfill(json({ id: 9, estado: 'ABIERTO', montoInicial: 0, totalEfectivo: 0, numTransacciones: 0 }))
        return
      }
      if (path.endsWith('/cerrar') && method === 'PUT') {
        cierre = route.request().postDataJSON() as { montoDeclarado: number }
        await route.fulfill(json({ id: 9, estado: 'CERRADO', montoDeclarado: 0, montoCalculado: 0, diferencia: 0 }))
        return
      }
      await route.fulfill(json([]))
    })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Cerrar turno' }).click()

    const boton = page.getByRole('button', { name: /Contá el efectivo primero/ })
    await expect(boton).toBeDisabled()
    await page.getByLabel('No hay efectivo en caja (cerrar con ₡0)').check()
    const cerrar = page.getByRole('button', { name: 'Confirmar cierre' })
    await expect(cerrar).toBeEnabled()
    await cerrar.click()
    await expect.poll(() => cierre?.montoDeclarado).toBe(0)
  })

  test('cerrar caja: error de validación del servidor se muestra traducido', async ({ page }) => {
    await preparar(page, async (route) => {
      const path = new URL(route.request().url()).pathname
      if (path.endsWith('/pos/caja/activo')) {
        await route.fulfill(json({ id: 9, estado: 'ABIERTO', montoInicial: 0, totalEfectivo: 0, numTransacciones: 0 }))
        return
      }
      if (path.endsWith('/cerrar')) { await route.fulfill(rechazo('x', { codigo: 'POS_MONTO_DECLARADO_INVALIDO' })); return }
      await route.fulfill(json([]))
    })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/pos', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Cerrar turno' }).click()
    await page.getByLabel('No hay efectivo en caja (cerrar con ₡0)').check()
    await page.getByRole('button', { name: 'Confirmar cierre' }).click()
    await expect(page.getByRole('alert').getByText(/El efectivo contado tiene que ser un monto entre ₡0/)).toBeVisible()
  })
})
