import { test, expect, type Page, type Route } from '@playwright/test'

/**
 * Contenido del vendedor con API simulada. Requiere VITE_FF_CONTENIDO=true en el servidor de Vite
 * (playwright.config.ts ya lo enciende para el servidor local).
 */
test.use(process.env.CI ? {} : { channel: 'chrome' })

const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64')
const MENSAJE_RECHAZO = 'Subí la foto sin textos, precios ni marcas de agua encima'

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
    },
    version: 0,
  }
}

const json = (route: Route, status: number, cuerpo: unknown) =>
  route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(cuerpo) })

type Estado = { publicarComo: 'PUBLICADO' | 'EN_REVISION'; creados: unknown[] }

async function prepararApi(page: Page, estado: Estado) {
  await page.route('**/api/**', (route) => json(route, 200, { success: true, data: [] }))
  await page.route('**/api/productos/admin/todos**', (route) =>
    json(route, 200, { success: true, data: { content: [{ id: 5, nombre: 'Pan de ejemplo', precio: 1500, visibleCatalogo: true }] } }))
  await page.route('**/api/productos/fondo-blanco/cupo', (route) => json(route, 200, { success: true, data: { activo: false } }))
  await page.route('**/api/vendedor/contenido?**', (route) =>
    json(route, 200, { success: true, data: { items: [], total: 0, page: 0, totalPages: 0 } }))
  await page.route('**/api/vendedor/contenido/imagen', async (route) => {
    const cuerpo = route.request().postDataBuffer()?.toString('latin1') ?? ''
    if (cuerpo.includes('con-texto')) {
      return json(route, 400, { success: false, message: MENSAJE_RECHAZO, data: { codigo: 'TEXTO_SUPERPUESTO', rechazado: true } })
    }
    return json(route, 200, { success: true, data: { url: '/uploads/pan.png', enRevision: false, estado: 'APROBADA' } })
  })
  await page.route('**/api/vendedor/contenido', async (route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    estado.creados.push(route.request().postDataJSON())
    return json(route, 201, { success: true, data: { id: 11, estado: 'BORRADOR' } })
  })
  await page.route('**/api/vendedor/contenido/11/publicar', (route) =>
    json(route, 200, {
      success: true,
      message: estado.publicarComo === 'PUBLICADO' ? 'Contenido publicado' : 'En revisión, te avisamos',
      data: { id: 11, estado: estado.publicarComo },
    }))
}

async function entrar(page: Page, estado: Estado) {
  await prepararApi(page, estado)
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-lang', 'es')
  }, payloadAuth())
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.goto('/emprendedor/contenido', { waitUntil: 'domcontentloaded' })
}

async function elegirTipoYAvanzar(page: Page) {
  await page.getByRole('link', { name: 'Nuevo contenido' }).click()
  await page.getByRole('button', { name: 'Detrás de cámaras' }).click()
  await page.getByRole('button', { name: 'Siguiente' }).click()
}

test.describe('Contenido del vendedor', () => {
  test('el menú lateral tiene Contenido y la lista vacía invita a crear', async ({ page }) => {
    await entrar(page, { publicarComo: 'PUBLICADO', creados: [] })
    await expect(page.getByRole('navigation', { name: 'Navegación emprendedor' }).getByRole('link', { name: 'Contenido' })).toBeVisible()
    await expect(page.getByText('Todavía no tenés contenido')).toBeVisible()
  })

  test('la subida espera al «Entendí» y una foto con texto se rechaza con el mensaje del backend', async ({ page }) => {
    await entrar(page, { publicarComo: 'PUBLICADO', creados: [] })
    await elegirTipoYAvanzar(page)

    await expect(page.getByRole('heading', { name: 'Así deben ser tus fotos' })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Elegir fotos' })).toBeDisabled()
    await page.getByRole('button', { name: 'Entendí' }).click()
    await expect(page.getByRole('button', { name: 'Elegir fotos' })).toBeEnabled()

    await page.getByTestId('contenido-input-fotos').setInputFiles({ name: 'con-texto.png', mimeType: 'image/png', buffer: PNG })
    const alerta = page.getByRole('alert').filter({ hasText: MENSAJE_RECHAZO })
    await expect(alerta).toBeVisible()
    await expect(page.getByText('0 de 5 fotos')).toBeVisible()
  })

  test('foto válida, texto y publicar: avisa «En revisión, te avisamos»', async ({ page }) => {
    const estado: Estado = { publicarComo: 'EN_REVISION', creados: [] }
    await entrar(page, estado)
    await elegirTipoYAvanzar(page)
    await page.getByRole('button', { name: 'Entendí' }).click()
    await page.getByTestId('contenido-input-fotos').setInputFiles({ name: 'pan.png', mimeType: 'image/png', buffer: PNG })
    await expect(page.getByText('1 de 5 fotos')).toBeVisible()
    await page.getByRole('button', { name: 'Siguiente' }).click()

    await page.getByLabel('Título').fill('Así hacemos el pan')
    await page.getByLabel('Introducción').fill('Todos los días de madrugada.')
    await page.getByRole('button', { name: 'Siguiente' }).click()

    await page.getByRole('button', { name: 'Pan de ejemplo' }).click()
    await page.getByRole('button', { name: 'Publicar' }).click()

    await expect(page.getByRole('status').filter({ hasText: 'En revisión, te avisamos' })).toBeVisible()
    expect(estado.creados).toHaveLength(1)
    expect(estado.creados[0]).toMatchObject({
      tipo: 'DETRAS', titulo: 'Así hacemos el pan', imagenes: ['/uploads/pan.png'], productoIds: [5], videoUrl: null, videoClave: null,
    })
  })

  test('si publica sin dudas muestra «Contenido publicado»', async ({ page }) => {
    await entrar(page, { publicarComo: 'PUBLICADO', creados: [] })
    await elegirTipoYAvanzar(page)
    await page.getByRole('button', { name: 'Entendí' }).click()
    await page.getByRole('tab', { name: 'Pegar enlace' }).click()
    await page.getByLabel('Enlace del video').fill('https://youtu.be/abc123')
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await page.getByLabel('Título').fill('Un consejo')
    await page.getByLabel('Introducción').fill('Probalo así.')
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await page.getByRole('button', { name: 'Publicar' }).click()
    await expect(page.getByRole('status').filter({ hasText: 'Contenido publicado' })).toBeVisible()
  })
})
