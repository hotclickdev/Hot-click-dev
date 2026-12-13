import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Pestaña Explorar del Mixto 4: «Detrás de cada negocio» primero, filtro por tipo y por interés (manda `grupo`),
 * tienda destacada después. API simulada. Con `CAPTURAS_DIR` guarda capturas a 390 y 1440 px.
 */

const contenido = (id: number, tipo: string, categoriaNegocio: string) => ({
  id, tipo, titulo: `Contenido ${id}`, intro: 'Un recorrido corto.', pasos: [], imagenes: [], videoUrl: null, videoArchivoUrl: null,
  posterUrl: null, vistas: id * 3, publicadoEn: '2026-12-01T10:00:00',
  tienda: { slug: `tienda-${id}`, nombre: `Tienda ${id}`, logoUrl: null, categoriaNegocio, estiloTienda: null },
  productos: [],
})
const CONTENIDOS = [
  contenido(1, 'DETRAS', 'Comida'), contenido(2, 'CONSEJO', 'Ropa'), contenido(3, 'HISTORIA', 'Comida'),
  contenido(4, 'DETRAS', 'Hogar'), contenido(5, 'CONSEJO', 'Comida'),
]
const NEGOCIO = { slug: 'tienda-1', nombre: 'Café de la Finca', categoria: 'Comida', provincia: 'Heredia', logoUrl: '', fotoPortada: '' }

async function mock(page: Page, pedidos: string[]) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    const json = (status: number, body: unknown) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
    if (path === '/api/public/contenido') {
      pedidos.push(url.search)
      const tipo = url.searchParams.get('tipo')
      const grupo = (url.searchParams.get('grupo') ?? '').toLowerCase()
      const items = CONTENIDOS.filter((c) => (!tipo || c.tipo === tipo) && (!grupo || c.tienda.categoriaNegocio.toLowerCase() === grupo))
      return json(200, { success: true, data: { items, total: items.length, page: 0, totalPages: 1 } })
    }
    if (path.endsWith('/public/negocios/destacados')) return json(200, [NEGOCIO])
    if (path.endsWith('/public/negocios')) return json(200, [{ ...NEGOCIO, plan: 'EMPRENDEDOR', productos: 12 }])
    if (/\/productos$/.test(path)) return json(200, { success: true, data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 24 } })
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
  test(`Explorar a ${ancho} px: Detrás de cada negocio primero, por tipo y por interés`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    const pedidos: string[] = []
    await mock(page, pedidos)
    await page.goto('/?vista=explorar')

    const detras = page.getByRole('heading', { name: 'Detrás de cada negocio' })
    const destacada = page.getByRole('heading', { name: 'Tienda destacada' })
    await expect(detras).toBeVisible()
    await expect(destacada).toBeVisible()
    const [yDetras, yDestacada] = await Promise.all([detras.boundingBox(), destacada.boundingBox()])
    expect(yDetras!.y).toBeLessThan(yDestacada!.y)

    const seccion = page.getByRole('region', { name: 'Detrás de cada negocio' })
    await expect(seccion.getByText('Por tipo', { exact: true })).toBeVisible()
    await expect(seccion.getByText('Por interés', { exact: true })).toBeVisible()
    const lista = seccion.locator('ul').first()
    await expect(lista.locator('li')).toHaveCount(5)
    if (ancho >= 1024) {
      const columnas = await lista.evaluate((el) => getComputedStyle(el).gridTemplateColumns.split(' ').length)
      expect(columnas).toBe(4)
    }
    await capturar(page, `explorar-${ancho}`)

    // Por interés: manda `grupo` al servidor.
    await page.getByRole('group', { name: 'Interés' }).getByRole('button', { name: 'Comida' }).click()
    await expect(lista.locator('li')).toHaveCount(3)
    expect(pedidos.some((q) => q.includes('grupo=Comida'))).toBe(true)

    // Tipo + interés sin resultados: aviso y «Quitar filtros».
    await page.getByRole('group', { name: 'Tipo de contenido' }).getByRole('button', { name: 'Ideas y usos' }).click()
    await expect(seccion.getByText('No hay contenido con estos filtros.')).toBeVisible()
    await seccion.getByRole('button', { name: 'Quitar filtros' }).click()
    await expect(seccion.locator('ul').first().locator('li')).toHaveCount(5)
  })
}
