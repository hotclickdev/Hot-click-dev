import { test, expect, type Page, type Route } from '@playwright/test'
import { getAvailableModes, puedeUsarCaja } from '../src/utils/modes.ts'
import { construirPasosChecklist, debeMostrarChecklist } from '../src/pages/admin/sistema-inicio/sistemaChecklistPasos.ts'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function payloadAuth({ rol, permissions = [] }: { rol: string; permissions?: string[] }) {
  return {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol }),
      refreshToken: null,
      userId: 1,
      userEmail: `${rol.toLowerCase()}@hotclick.test`,
      userRole: rol,
      userName: rol,
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions,
      roles: [rol],
    },
    version: 0,
  }
}

const EMPRESA_TIENDA = {
  nombreComercial: 'Demo Store',
  colorPrimario: '#E73B33',
  colorSecundario: '#152B5E',
  colorAcento: '#1747A8',
  tagline: 'Todo empieza con un click.',
  whatsapp: '50600000004',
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

async function mockApi(page: Page, {
  totalProductos = 0,
  estadoEmpresa = 'ACTIVO',
  visibilidadPublica = true,
}: {
  totalProductos?: number
  estadoEmpresa?: string
  visibilidadPublica?: boolean
} = {}) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/empresa/perfil')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: perfil(estadoEmpresa, visibilidadPublica) }),
      })
      return
    }
    if (path.includes('/tienda/demo/productos')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: { content: [{ id: 1, nombre: 'Mouse', precio: 5000, stock: 4 }], totalPages: 1 },
        }),
      })
      return
    }
    if (path.includes('/tienda/demo/categorias')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: [] }),
      })
      return
    }
    if (path.includes('/tienda/demo')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: EMPRESA_TIENDA }),
      })
      return
    }
    if (path.includes('/pos/caja/activo')) {
      // Forma real de TurnoCajaController: 200 con data null cuando no hay turno.
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, message: 'Sin turno activo', data: null }),
      })
      return
    }
    if (path.includes('/pos/caja/abrir')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: { id: 1, estado: 'ABIERTA', montoInicial: 0 } }),
      })
      return
    }
    if (path.includes('/admin/dashboard') && !path.includes('/kpis')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: { stockBajo: 0, totalProductos, totalUsuarios: 1, pedidosPendientes: 0, categorias: [] },
        }),
      })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
}

async function sesionEmprendedor(page: Page, opts: {
  totalProductos?: number
  estadoEmpresa?: string
  visibilidadPublica?: boolean
} = {}) {
  await mockApi(page, opts)
  await page.addInitScript((auth: ReturnType<typeof payloadAuth>) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.removeItem('hotclick-setup-dismissed')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
  }, payloadAuth({ rol: 'EMPRENDEDOR' }))
}

test.describe('Vender — Sistema, no un admin genérico', () => {
  test('el dueño entra a Sistema y ve su tienda', async ({ page }) => {
    await sesionEmprendedor(page)
    await page.goto('/mode-select', { waitUntil: 'domcontentloaded' })

    await expect(page.getByRole('heading', { name: /qué vas a hacer hoy/i })).toBeVisible()
    await expect(page.getByRole('button', { name: /sistema/i })).toBeVisible()
    await expect(page.getByText('Productos, pedidos y tu plan')).toBeVisible()
    await expect(page.getByRole('button', { name: /panel de administración/i })).toHaveCount(0)
    await expect(page.getByRole('button', { name: /caja registradora/i })).toBeVisible()
    await expect(page.getByRole('button', { name: /ver mi tienda/i })).toBeVisible()

    await page.getByRole('button', { name: /ver mi tienda/i }).click()
    await expect(page).toHaveURL(/\/tienda\/demo/)
    // Bloque 5: la banda "Tienda de … en HotClick" se reemplazó por el encabezado blanco con el nombre y "en HotClick".
    await expect(page.getByText('en HotClick', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('Tienda de Demo Store en HotClick')).toHaveCount(0)
  })

  test('sin productos, el dueño entra al menú Figma en /emprendedor', async ({ page }) => {
    await sesionEmprendedor(page, { totalProductos: 0, visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin', { waitUntil: 'domcontentloaded' })

    await expect(page).toHaveURL(/\/emprendedor\/?$/)
    await expect(page.getByRole('link', { name: 'PRODUCTOS SUBIDOS' })).toBeVisible()
    await expect(page.getByRole('link', { name: 'PRODUCTOS SUBIDOS' })).toHaveAttribute('href', '/emprendedor/productos')
  })

  test('con producto, /admin sigue mandando al prefijo del plan', async ({ page }) => {
    await sesionEmprendedor(page, { totalProductos: 1, estadoEmpresa: 'ACTIVO', visibilidadPublica: false })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/?$/)
    await expect(page.getByRole('link', { name: 'PRODUCTOS SUBIDOS' })).toBeVisible()
  })

  test('tienda pública no cambia el prefijo de vendedor', async ({ page }) => {
    await sesionEmprendedor(page, { totalProductos: 2, estadoEmpresa: 'ACTIVO', visibilidadPublica: true })
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/?$/)
  })

  test('el dueño abre la caja desde los modos, sin permiso pos.usar', async ({ page }) => {
    await sesionEmprendedor(page)
    await page.goto('/mode-select', { waitUntil: 'domcontentloaded' })
    const apertura = page.waitForResponse('**/pos/caja/abrir')
    await page.getByRole('button', { name: /caja registradora/i }).click()
    // df3127371: la caja del dueño vive en el prefijo de su plan.
    await expect(page).toHaveURL(/\/emprendedor\/pos/)
    // La caja se abre sola al entrar (#1007).
    await apertura
    await expect(page.getByRole('link', { name: 'Historial' })).toBeVisible()
    await expect(page.getByRole('heading', { name: /no pudimos abrir la caja/i })).toHaveCount(0)
  })

  test('selector de modo sin scroll horizontal en 360 px y confirma al olvidar preferencia', async ({ page }) => {
    await sesionEmprendedor(page)
    await page.setViewportSize({ width: 360, height: 667 })
    await page.addInitScript(() => localStorage.setItem('hotclick-mode-pref', 'admin'))
    await page.goto('/mode-select', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: /qué vas a hacer hoy/i })).toBeVisible()

    const anchos = await page.evaluate(() => ({
      scroll: document.documentElement.scrollWidth,
      client: document.documentElement.clientWidth,
    }))
    expect(anchos.scroll).toBeLessThanOrEqual(anchos.client)
    expect(anchos.scroll).toBeLessThanOrEqual(360)

    await page.getByRole('button', { name: /no recordar mi elección/i }).click()
    await expect.poll(() => page.evaluate(() => localStorage.getItem('hotclick-mode-pref'))).toBeNull()
    await expect(page.getByText('Se borró tu preferencia de modo.')).toBeVisible()
  })
})

test('el dueño usa caja sin el permiso granular pos.usar', () => {
  expect(puedeUsarCaja('EMPRENDEDOR', [])).toBe(true)
  expect(puedeUsarCaja('ADMIN', [])).toBe(true)
  expect(puedeUsarCaja('USUARIO_FINAL', [])).toBe(false)
  expect(getAvailableModes('EMPRENDEDOR', [], { empresaSlug: 'demo' }).map((m) => m.id)).toEqual([
    'admin',
    'pos',
    'store',
  ])
  expect(getAvailableModes('EMPRENDEDOR', [], { empresaSlug: 'demo' }).find((m) => m.id === 'admin')?.path).toBe('/emprendedor')
  expect(getAvailableModes('EMPRENDEDOR', [], { empresaSlug: 'demo', planNombre: 'PYME' }).find((m) => m.id === 'admin')?.path).toBe('/pyme')
})

test('checklist: no se oculta solo por tener un producto si la tienda está oculta', () => {
  expect(debeMostrarChecklist({
    dismissed: false,
    totalProductos: 3,
    estadoEmpresa: 'ACTIVO',
    visibilidadPublica: false,
  })).toBe(true)
  expect(debeMostrarChecklist({
    dismissed: false,
    totalProductos: 3,
    estadoEmpresa: 'ACTIVO',
    visibilidadPublica: true,
  })).toBe(false)

  const pasosOculta = construirPasosChecklist({
    totalProductos: 1,
    estadoEmpresa: 'ACTIVO',
    visibilidadPublica: false,
  })
  expect(pasosOculta.find((p) => p.primario)?.id).toBe('publicar')

  const pasosSinPerfil = construirPasosChecklist({
    totalProductos: 1,
    estadoEmpresa: null,
    visibilidadPublica: null,
  })
  expect(pasosSinPerfil.some((p) => p.id === 'publicar')).toBe(true)
  expect(pasosSinPerfil.find((p) => p.primario)?.id).toBe('publicar')
})
