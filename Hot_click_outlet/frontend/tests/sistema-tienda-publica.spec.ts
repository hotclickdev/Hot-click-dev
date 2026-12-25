import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { test, expect, type Page, type Route } from '@playwright/test'
import { puedePublicarTienda, tiendaEsPublica, RUTA_SISTEMA_VISIBILIDAD } from '../src/utils/rutaTienda'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function perfil(estadoEmpresa: string, visibilidadPublica: boolean) {
  return {
    id: 1,
    estadoEmpresa,
    visibilidadPublica,
    slug: 'demo',
    nombreEmpresa: 'Demo',
  }
}

async function sesionDueño(page: Page, { estadoEmpresa, visibilidadPublica }: {
  estadoEmpresa: string
  visibilidadPublica: boolean
}) {
  await page.route('**/api/**', async (route: Route) => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const json = (data: unknown) => route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data }),
    })

    if (req.method() === 'PUT' && path.includes('/empresa/perfil/visibilidad')) {
      return json({ visibilidadPublica: true, estadoEmpresa: 'ACTIVO' })
    }
    if (path.includes('/empresa/perfil')) return json(perfil(estadoEmpresa, visibilidadPublica))
    if (path.includes('/admin/dashboard') && !path.includes('/kpis')) {
      return json({ stockBajo: 0, totalProductos: 1, totalUsuarios: 1, pedidosPendientes: 0, categorias: [] })
    }
    return json([])
  })
  await page.addInitScript((auth: unknown) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-setup-dismissed', '1')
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

test.describe('Sistema — publicar la tienda', () => {
  test('/admin del dueño va al prefijo, avisa que la tienda está pausada y Configuración abre los datos del negocio', async ({ page }) => {
    await sesionDueño(page, { estadoEmpresa: 'ACTIVO', visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/?$/)
    await expect(page.getByText('Tu tienda está pausada en el catálogo')).toBeVisible()

    // El vendedor ya no se queda en `/admin`: el enlace del aviso termina en su propio panel.
    await expect(page.getByRole('link', { name: 'Configuración' })).toHaveAttribute('href', RUTA_SISTEMA_VISIBILIDAD)
    await page.goto(RUTA_SISTEMA_VISIBILIDAD, { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/opciones\/negocio$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Datos de tu Negocio' })).toBeVisible()
  })

  // Bug real E2E-VIS-01: desde #688 ninguna pantalla del vendedor llama a PUT /empresa/perfil/visibilidad.
  // Cuando se arregle, Playwright avisa «passed unexpectedly»: quitar este `test.fail`.
  test.fail('E2E-VIS-01: el dueño con la tienda pausada puede volver a publicarla', async ({ page }) => {
    await sesionDueño(page, { estadoEmpresa: 'ACTIVO', visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto(RUTA_SISTEMA_VISIBILIDAD, { waitUntil: 'domcontentloaded' })
    const interruptor = page.getByRole('switch', { name: 'Publicar mi tienda' })
    await expect(interruptor).toHaveAttribute('aria-checked', 'false')
    await interruptor.click()
    await expect(interruptor).toHaveAttribute('aria-checked', 'true')
    await expect(page.getByText('Tu tienda ya aparece en el catálogo')).toBeVisible()
  })

  test('cuenta SUSPENDIDO: avisa, no ofrece publicar y no llama PUT visibilidad', async ({ page }) => {
    await sesionDueño(page, { estadoEmpresa: 'SUSPENDIDO', visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })

    let putVisibilidad = 0
    await page.route('**/api/empresa/perfil/visibilidad', async (route) => {
      putVisibilidad += 1
      await route.fulfill({
        status: 400,
        contentType: 'application/json',
        body: JSON.stringify({ success: false, message: 'HotClick apagó la cuenta' }),
      })
    })

    await page.goto('/admin/configuracion?seccion=marca', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1, name: 'Datos de tu Negocio' })).toBeVisible()
    await expect(page.getByText('Tu cuenta está suspendida')).toBeVisible()
    await expect(page.getByText(/HotClick apagó la cuenta de este negocio\. No podés publicar la tienda/)).toBeVisible()
    await expect(page.getByText('Tu tienda está pausada en el catálogo')).toHaveCount(0)
    // Hoy no hay interruptor (E2E-VIS-01); si vuelve, con la cuenta suspendida tiene que estar bloqueado.
    for (const interruptor of await page.getByRole('switch', { name: 'Publicar mi tienda' }).all()) {
      await expect(interruptor).toBeDisabled()
      await interruptor.click({ force: true }).catch(() => undefined)
    }
    expect(putVisibilidad).toBe(0)
  })

  test('si HotClick aún no aprobó, /admin no deja al dueño en Sistema', async ({ page }) => {
    await sesionDueño(page, { estadoEmpresa: 'PENDIENTE_APROBACION', visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/?$/)
  })
})

test('la regla de tienda pública no mezcla pendiente con oculto', () => {
  expect(tiendaEsPublica({ estadoEmpresa: 'ACTIVO', visibilidadPublica: true })).toBe(true)
  expect(puedePublicarTienda({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false })).toBe(true)
  expect(puedePublicarTienda({ estadoEmpresa: 'PENDIENTE_APROBACION', visibilidadPublica: false })).toBe(false)
  expect(RUTA_SISTEMA_VISIBILIDAD).toBe('/admin/configuracion?seccion=marca')

  const raiz = dirname(fileURLToPath(import.meta.url))
  const inicio = readFileSync(join(raiz, '../src/pages/admin/SistemaInicio.tsx'), 'utf8')
  const layout = readFileSync(join(raiz, '../src/layouts/AdminLayout.tsx'), 'utf8')
  expect(inicio).toContain('AccesoTiendaPublica')
  expect(layout).toContain('RUTA_SISTEMA_VISIBILIDAD')
})
