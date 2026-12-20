import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Pestaña Marcas del Mixto 4 (navegación nueva): «Tiendas», buscador de tienda y bloque 1 Colecciones.
 * API simulada. Con `CAPTURAS_DIR` guarda capturas a 390 y 1440 px para compararlas con el prototipo.
 */

const COLORES = ['#c8b8a6', '#8aa39b', '#d9c27a', '#6b7a8f', '#b56a4f', '#9fb3c8', '#e3d5c5', '#4f5d4a']
const CATEGORIAS = ['Regalos', 'Café y panadería', 'Hogar', 'Belleza', 'Tecnología', 'Ropa']
const prod = (id: number) => ({
  id, nombreProducto: `Producto ${id}`, precioVenta: 2500 + id * 350, stockActual: 5,
  imagenPrincipalUrl: id % 9 === 0 ? null : `/e2e-foto/${id}.svg`,
  categoria: { id: id % CATEGORIAS.length, nombreCategoria: CATEGORIAS[id % CATEGORIAS.length] },
  empresaNombre: `Tienda ${['Luna', 'Café Sol', 'Monte Verde', 'Casa Azul'][id % 4]}`, empresaSlug: `tienda-${id % 4}`,
  destacado: id % 5 === 0, fechaCreacion: `2026-12-${String((id % 28) + 1).padStart(2, '0')}T10:00:00`,
})
const CATALOGO = Array.from({ length: 48 }, (_, i) => prod(i + 1))
const TIENDAS = [
  { slug: 'tienda-0', nombre: 'Tienda Luna', categoria: 'Regalos', plan: 'EMPRENDEDOR', productos: 12, logoUrl: '' },
  { slug: 'tienda-1', nombre: 'Tienda Café Sol', categoria: 'Comida', plan: 'PYME', productos: 8, logoUrl: '' },
  { slug: 'tienda-2', nombre: 'Tienda Monte Verde', categoria: 'Hogar', plan: 'EMPRENDEDOR', productos: 5, logoUrl: '' },
]

const tiendaSeo = (slug: string, nombre: string) => ({ slug, nombre, tagline: 'Hecho en Costa Rica', logoUrl: '' })
const PROVINCIAS = [
  { slug: 'san-jose', nombre: 'San José', tiendas: [tiendaSeo('tienda-0', 'Tienda Luna'), tiendaSeo('tienda-1', 'Tienda Café Sol')] },
  { slug: 'heredia', nombre: 'Heredia', tiendas: [tiendaSeo('tienda-2', 'Tienda Monte Verde')] },
  { slug: 'guanacaste', nombre: 'Guanacaste', tiendas: [tiendaSeo('tienda-3', 'Tienda Casa Azul')] },
]

async function mock(page: Page) {
  await page.route('**/e2e-foto/*.svg', (route) => {
    const id = Number(route.request().url().match(/(\d+)\.svg$/)?.[1] ?? 0)
    const color = COLORES[id % COLORES.length]
    return route.fulfill({ contentType: 'image/svg+xml', body: `<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200"><rect width="200" height="200" fill="${color}"/><circle cx="100" cy="100" r="${40 + (id % 30)}" fill="#ffffff" opacity="0.35"/></svg>` })
  })
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    const json = (status: number, body: unknown) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
    if (path.endsWith('/public/negocios')) {
      const q = (url.searchParams.get('q') ?? '').toLowerCase()
      return json(200, q ? TIENDAS.filter((t) => t.nombre.toLowerCase().includes(q)) : TIENDAS)
    }
    if (path.endsWith('/public/negocios/destacados')) return json(200, [])
    if (path.endsWith('/public/seo/provincias')) return json(200, { success: true, data: PROVINCIAS })
    if (path.endsWith('/productos/destacados')) return json(200, { success: true, data: CATALOGO.filter((p) => p.destacado) })
    if (/\/productos$/.test(path)) {
      return json(200, { success: true, data: { content: CATALOGO, totalElements: CATALOGO.length, totalPages: 1, number: 0, size: 50 } })
    }
    return json(200, { success: true, data: [] })
  })
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-mm-v1-off', '1')
  })
}

async function capturar(page: Page, nombre: string) {
  const dir = process.env.CAPTURAS_DIR
  if (dir) await page.screenshot({ path: `${dir}/${nombre}.png`, fullPage: true })
}

for (const ancho of [390, 1440]) {
  test(`Marcas a ${ancho} px: Tiendas, buscador y Colecciones`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await mock(page)
    await page.goto('/')
    // El hero va primero: la cifra de tiendas se anima al entrar en pantalla, así que se baja hasta ella.
    await page.locator('#home-titulo').scrollIntoViewIfNeeded()
    await expect(page.locator('#home-titulo')).toHaveText('Tiendas')
    await expect(page.getByText('3 tiendas de toda Costa Rica')).toBeVisible()

    const colecciones = page.getByRole('region', { name: /Colecciones/ })
    await expect(colecciones.getByRole('heading', { name: 'Para regalar' })).toBeVisible()
    const tarjetas = colecciones.locator('article')
    await expect(tarjetas).toHaveCount(8)
    // 4 columnas en PC, 2 en celular.
    const columnas = await colecciones.locator('ul').first().evaluate((el) => getComputedStyle(el).gridTemplateColumns.split(' ').length)
    expect(columnas).toBe(ancho >= 1024 ? 4 : 2)
    await expect(tarjetas.first().locator('a[href^="/productos/"]')).toHaveCount(3)
    await capturar(page, `marcas-colecciones-${ancho}`)

    const ver = tarjetas.first().getByRole('button', { name: /Ver \d+ tiendas/ })
    await ver.click()
    await expect(ver).toHaveAttribute('aria-expanded', 'true')
    await expect(tarjetas.first().getByRole('link', { name: 'Tienda Luna' })).toBeVisible()

    await page.getByRole('searchbox', { name: 'Buscá una tienda por nombre' }).fill('café')
    await expect(page.getByRole('region', { name: 'Tiendas encontradas' }).getByRole('link', { name: /Tienda Café Sol/ })).toBeVisible()
    await capturar(page, `marcas-buscador-${ancho}`)
  })

  test(`Marcas a ${ancho} px: asistente, mapa con Top 5 y provincias sincronizadas`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await mock(page)
    await page.goto('/')
    // Orden fijo: 1 Colecciones, 2 asistente, 3 mapa, 4 provincias.
    const titulos = page.locator('h2[id^="marcas-"]')
    await expect(titulos).toHaveCount(4)
    expect(await titulos.evaluateAll((hs) => hs.map((h) => h.id))).toEqual(['marcas-colecciones', 'marcas-asistente', 'marcas-mapa', 'marcas-provincias'])

    const provincias = page.getByRole('region', { name: /Por provincia/ })
    const heredia = provincias.getByRole('button', { name: /Heredia/ })
    await expect(heredia).toHaveAttribute('aria-expanded', 'false')

    // Mapa → acordeón.
    await page.getByRole('group', { name: 'Mapa de Costa Rica por provincia' }).getByRole('button', { name: 'Heredia: 1 tienda' }).click()
    await expect(heredia).toHaveAttribute('aria-expanded', 'true')
    const panel = page.locator('#marcas-provincia-heredia')
    await expect(panel.getByText('Tienda Monte Verde')).toBeVisible()
    await expect(panel.getByRole('link', { name: 'Ver tienda' })).toHaveAttribute('href', '/tienda/tienda-2')
    await expect(panel.locator('a[href^="/productos/"]')).toHaveCount(4)
    await expect(panel.getByRole('link', { name: /Ver la tienda de Heredia/ })).toHaveAttribute('href', '/tiendas/heredia')

    // Acordeón → mapa.
    await provincias.getByRole('button', { name: /San José/ }).click()
    await expect(page.getByRole('button', { name: 'San José: 2 tiendas' })).toHaveAttribute('aria-pressed', 'true')
    await expect(heredia).toHaveAttribute('aria-expanded', 'false')
    await page.getByRole('region', { name: /Tiendas en el mapa/ }).scrollIntoViewIfNeeded()
    await capturar(page, `marcas-mapa-${ancho}`)
  })
}
