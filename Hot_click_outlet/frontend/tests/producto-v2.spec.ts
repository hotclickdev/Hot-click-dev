import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * PR 4 (interruptor VITE_FF_FICHA_V2, encendido solo en el servidor Vite de playwright.config.ts):
 * ficha de producto con asesor en línea, pestañas y «Visto en redes»; perfil de tienda con estilo panadería.
 * Todo con la API simulada: no hay llamadas reales al asistente.
 */
const PRODUCTO = {
  id: 1,
  nombreProducto: 'Pan de queso',
  precioVenta: 2500,
  stockActual: 12,
  empresaNombre: 'Panadería La Espiga',
  empresaSlug: 'espiga',
  categoriaNombre: 'Panadería',
  descripcion: 'Pan recién horneado.',
  descripcionLarga: 'Pan de queso horneado cada madrugada, con harina de la zona.',
  especificaciones: 'Peso: 400 g\nSin conservantes',
  garantiaDias: 0,
}

const OPINIONES = [
  { id: 1, nombreUsuario: 'Ana', comentario: 'Muy rico', calificacion: 5 },
  { id: 2, nombreUsuario: 'Luis', comentario: 'Bueno', calificacion: 4 },
  { id: 3, nombreUsuario: 'Eva', comentario: 'Delicioso', calificacion: 5 },
]

function json(route: Route, data: unknown, status = 200) {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
}

async function prepararFicha(page: Page, contenido: 'items' | '404') {
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
  })
  await page.route('**/api/**', async (route) => {
    const { pathname } = new URL(route.request().url())
    if (pathname === '/api/public/chat') {
      await new Promise((r) => setTimeout(r, 600))
      await route.fulfill({
        status: 200,
        contentType: 'text/event-stream',
        body: 'event: delta\ndata: {"text":"Mide 20 cm de largo, según la ficha."}\n\nevent: done\ndata: {"opts":[]}\n\n',
      })
      return
    }
    if (pathname.endsWith('/contenido')) {
      if (contenido === '404') return json(route, null, 404)
      return json(route, { items: [{ id: 5, titulo: 'Horneando', tipo: 'VIDEO', videoUrl: 'https://www.youtube.com/watch?v=abc123xyz00', posterUrl: null }] })
    }
    if (pathname.includes('/resenas')) return json(route, OPINIONES)
    if (/\/api\/productos\/1$/.test(pathname)) return json(route, PRODUCTO)
    return json(route, [])
  })
}

test.describe('Ficha de producto v2', () => {
  test('el asesor responde en la misma página, sin ventana ni modal', async ({ page }) => {
    await prepararFicha(page, 'items')
    let ventanasNuevas = 0
    page.on('popup', () => { ventanasNuevas += 1 })
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1, name: 'Pan de queso' })).toBeVisible()
    await expect(page.getByText('IVA incluido').first()).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Lo importante' })).toBeVisible()

    await page.getByRole('button', { name: '¿Qué medidas tiene?' }).click()
    await expect(page.getByText('Buscando en la ficha…')).toBeVisible()
    await expect(page.getByText('Mide 20 cm de largo, según la ficha.')).toBeVisible()
    await expect(page.getByRole('dialog')).toHaveCount(0)
    expect(ventanasNuevas).toBe(0)
    await expect(page).toHaveURL(/\/productos\/1$/)
  })

  test('las pestañas cambian el contenido y las opiniones traen barras de estrellas', async ({ page }) => {
    await prepararFicha(page, 'items')
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    const descripcion = page.getByRole('tab', { name: 'Descripción' })
    await expect(descripcion).toHaveAttribute('aria-selected', 'true')
    await expect(page.getByText('Pan de queso horneado cada madrugada')).toBeVisible()

    await page.getByRole('tab', { name: 'Detalles' }).click()
    await expect(page.getByText('Sin conservantes')).toBeVisible()

    await page.getByRole('tab', { name: 'Opiniones' }).click()
    await expect(page.getByText('Muy rico')).toBeVisible()
    await expect(page.getByRole('img', { name: '5 estrellas: 2' })).toBeVisible()
    await expect(page.getByRole('img', { name: '4 estrellas: 1' })).toBeVisible()
  })

  test('«Visto en redes» aparece con los videos del contenido de la tienda', async ({ page }) => {
    await prepararFicha(page, 'items')
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Visto en redes' })).toBeVisible()
  })

  test('sin video en la ficha y con 404 en el contenido, la sección no existe', async ({ page }) => {
    await prepararFicha(page, '404')
    await page.goto('/productos/1', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1, name: 'Pan de queso' })).toBeVisible()
    await expect(page.getByRole('tab', { name: 'Descripción' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Visto en redes' })).toHaveCount(0)
  })
})

test.describe('Perfil de tienda con estilo', () => {
  test('estilo panadería con historias arriba', async ({ page }) => {
    await page.route('**/api/tienda/espiga**', async (route) => {
      const { pathname } = new URL(route.request().url())
      if (pathname.endsWith('/contenido')) {
        return json(route, { items: [{ id: 9, titulo: 'Horneando', tipo: 'VIDEO', videoUrl: 'https://www.youtube.com/watch?v=abc123xyz00', posterUrl: null }] })
      }
      if (pathname.includes('/productos')) return json(route, { content: [{ id: 1, nombre: 'Pan de queso', precio: 2500, stock: 4 }], totalPages: 1 })
      if (pathname.includes('/categorias')) return json(route, [])
      return json(route, {
        nombreComercial: 'La Espiga', colorPrimario: '#E73B33', colorSecundario: '#152B5E', colorAcento: '#1747A8',
        categoriaNegocio: 'Tecnología', estiloTienda: 'panaderia',
      })
    })
    await page.goto('/tienda/espiga', { waitUntil: 'domcontentloaded' })
    const perfil = page.locator('[data-estilo-tienda="panaderia"]')
    await expect(perfil).toBeVisible()
    await expect(perfil.getByRole('button', { name: 'Ver historia: Horneando' })).toBeVisible()
    await perfil.getByRole('button', { name: 'Ver historia: Horneando' }).click()
    await expect(perfil.getByRole('button', { name: 'Cerrar historia' })).toBeVisible()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })
})
