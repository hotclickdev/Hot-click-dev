import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Navegación nueva del comprador («Mixto 4»): pestañas del inicio, composiciones A/B/C de Productos y
 * Explorar → contenido → producto. API simulada. El servidor de Vite de estos e2e arranca con
 * VITE_FF_NAVEGACION_V2=true (ver playwright.config.ts).
 */

const CATEGORIAS = [{ id: 8, nombreCategoria: 'Hogar' }, { id: 9, nombreCategoria: 'Cocina' }]
const prod = (id: number) => ({
  id, nombreProducto: `Producto ${id}`, precioVenta: 10000 + id * 100, stockActual: 5, categoriaId: id % 2 ? 8 : 9,
  imagenPrincipalUrl: null, categoria: { id: id % 2 ? 8 : 9, nombreCategoria: id % 2 ? 'Hogar' : 'Cocina' },
  empresaNombre: `Tienda ${id % 5}`, empresaSlug: `tienda-${id % 5}`, destacado: id % 7 === 0,
  enOferta: id % 11 === 0, precioOferta: id % 11 === 0 ? 8000 : null,
})
// 60 productos: 3 páginas de 24 (la última con 12). Con precios distintos para que ningún filtro por defecto los saque.
const CATALOGO = Array.from({ length: 60 }, (_, i) => prod(i + 1))

const CONTENIDO = {
  id: 7, tipo: 'CONSEJO', titulo: 'Cómo tostamos el café de la finca', intro: 'Un recorrido corto por el tostado.',
  pasos: ['Elegimos el grano', 'Tostamos a fuego bajo', 'Dejamos reposar un día'], imagenes: [],
  videoUrl: 'https://youtu.be/dQw4w9WgXcQ', videoArchivoUrl: null, posterUrl: null, vistas: 41, publicadoEn: '2026-12-01T10:00:00',
  tienda: { slug: 'tienda-1', nombre: 'Café de la Finca', logoUrl: null, categoriaNegocio: 'Comida', estiloTienda: null },
  productos: [
    { id: 101, nombre: 'Café molido 250 g', precio: 4500, imagenUrl: null },
    { id: 102, nombre: 'Café en grano 500 g', precio: 8200, imagenUrl: null },
    { id: 103, nombre: 'Taza de barro', precio: 3000, imagenUrl: null },
  ],
}
const OTRO = { ...CONTENIDO, id: 8, tipo: 'HISTORIA', titulo: 'La historia de la finca' }
const NEGOCIO = { slug: 'tienda-1', nombre: 'Café de la Finca', categoria: 'Comida', provincia: 'Heredia', logoUrl: '', fotoPortada: '' }

async function mock(page: Page, opts: { contenido?: 'activo' | 'apagado' } = {}) {
  const contenidoActivo = (opts.contenido ?? 'activo') === 'activo'
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    const json = (status: number, body: unknown) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
    if (path.startsWith('/api/public/contenido') || /\/api\/tienda\/[^/]+\/contenido$/.test(path)) {
      if (!contenidoActivo) return json(404, { success: false, message: 'No encontrado' })
      if (path === '/api/public/contenido') {
        return json(200, { success: true, message: 'ok', data: { items: [CONTENIDO, OTRO], total: 2, page: 0, totalPages: 1 } })
      }
      if (path === '/api/public/contenido/7') return json(200, { success: true, message: 'ok', data: CONTENIDO })
      return json(404, { success: false, message: 'No encontrado' })
    }
    if (path.endsWith('/public/negocios/destacados')) return json(200, [NEGOCIO])
    if (path.endsWith('/public/negocios')) return json(200, [{ ...NEGOCIO, plan: 'EMPRENDEDOR', productos: 12 }])
    if (path.endsWith('/categorias/publicas')) return json(200, { success: true, data: CATEGORIAS })
    if (/\/productos\/10[123]$/.test(path)) {
      return json(200, { success: true, data: { ...prod(Number(path.split('/').pop())), nombreProducto: 'Café molido 250 g' } })
    }
    if (path.endsWith('/productos/destacados')) return json(200, { success: true, data: CATALOGO.filter((p) => p.destacado) })
    if (/\/productos$/.test(path)) {
      const pagina = Number(new URL(route.request().url()).searchParams.get('page') ?? 0)
      const size = Number(new URL(route.request().url()).searchParams.get('size') ?? 24)
      return json(200, { success: true, data: { content: CATALOGO.slice(pagina * size, (pagina + 1) * size), totalElements: CATALOGO.length, totalPages: Math.ceil(CATALOGO.length / size), number: pagina, size } })
    }
    return json(200, { success: true, data: [] })
  })
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-mm-v1-off', '1')
  })
}

const pestanas = (page: Page) => page.getByRole('navigation', { name: 'Secciones del inicio' })

test.describe('pestañas del inicio', () => {
  test('Marcas es la vista de siempre y la pestaña activa vive en ?vista=', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page)
    await page.goto('/')
    await expect(page.locator('#inicio-negocios')).toBeVisible()
    await expect(pestanas(page).getByRole('link', { name: 'Marcas' })).toHaveAttribute('aria-current', 'page')

    await pestanas(page).getByRole('link', { name: 'Productos' }).click()
    await expect(page).toHaveURL(/\/\?vista=productos/)
    await expect(pestanas(page).getByRole('link', { name: 'Productos' })).toHaveAttribute('aria-current', 'page')
    await expect(page.getByRole('heading', { name: 'Ofertas de la semana' })).toBeVisible()

    await pestanas(page).getByRole('link', { name: 'Explorar' }).click()
    await expect(page).toHaveURL(/\/\?vista=explorar/)
    await expect(page.getByRole('heading', { name: 'Tienda destacada' })).toBeVisible()

    await pestanas(page).getByRole('link', { name: 'Marcas' }).click()
    await expect(page).toHaveURL(/\/$/)
    await expect(page.locator('#inicio-negocios')).toBeVisible()
  })

  test('el hero va primero en / y las pestañas debajo; en otras rutas no hay hero', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page)
    for (const ruta of ['/', '/?vista=productos', '/?vista=explorar']) {
      await page.goto(ruta)
      const hero = page.locator('section[aria-labelledby="hero-titulo"]')
      await expect(hero).toBeVisible()
      const cajaHero = await hero.boundingBox()
      const cajaPestanas = await pestanas(page).boundingBox()
      expect(cajaHero!.y).toBeLessThan(cajaPestanas!.y)
    }
    await page.goto('/productos?q=producto')
    await expect(page.locator('section[aria-labelledby="hero-titulo"]')).toHaveCount(0)
  })

  test('entrar directo a ?vista=productos abre Productos y un valor raro cae en Marcas', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page)
    await page.goto('/?vista=productos')
    await expect(page.getByRole('button', { name: /^Filtros/ })).toBeVisible()
    await page.goto('/?vista=%3Cscript%3E')
    await expect(page.locator('#inicio-negocios')).toBeVisible()
  })
})

test.describe('Productos: composición por página (MODO = página % 3)', () => {
  test('A, B y C al cambiar de página', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page)
    await page.goto('/?vista=productos')
    const grilla = page.locator('[data-modo]')
    const fila = grilla.locator('[data-composicion]')

    // Página 1: A, fila con «Elegido de la semana» y banner de tienda, lado a lado en PC; las dos filas de arriba.
    await expect(grilla).toHaveAttribute('data-modo', 'A')
    await expect(fila.getByText('Elegido de la semana')).toBeVisible()
    await expect(fila.getByRole('region', { name: /^Conocé a Tienda/ })).toBeVisible()
    const [izq, der] = await fila.locator(':scope > div').all()
    expect(Math.abs(((await izq.boundingBox())?.y ?? 0) - ((await der.boundingBox())?.y ?? 1))).toBeLessThan(2)
    await expect(grilla.locator('ul[data-muro] > li').first()).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Las favoritas' })).toBeVisible()
    await expect(page.getByText('IVA incluido').first()).toBeVisible()
    await expect(page.getByText(/envío gratis/i)).toHaveCount(0)

    // Página 2: B, «Detrás del negocio» y la lista «Seleccionados para vos».
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await expect(page).toHaveURL(/page=2/)
    await expect(grilla).toHaveAttribute('data-modo', 'B')
    await expect(fila.getByRole('heading', { name: 'Detrás del negocio' })).toBeVisible()
    await expect(fila.getByRole('link', { name: /La historia de la finca/ })).toBeVisible()
    await expect(fila.getByRole('region', { name: 'Seleccionados para vos' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Ofertas de la semana' })).toHaveCount(0)

    // Página 3: C, «Descubrí otra categoría» y un producto grande «Recomendado».
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await expect(page).toHaveURL(/page=3/)
    await expect(grilla).toHaveAttribute('data-modo', 'C')
    await expect(fila.getByRole('region', { name: 'Descubrí otra categoría' })).toBeVisible()
    await expect(fila.getByText('Recomendado', { exact: true })).toBeVisible()
    // La pestaña sigue en la URL al paginar.
    await expect(page).toHaveURL(/vista=productos/)
  })

  test('categorías en chips, filtros activos con × y botón Filtros', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await mock(page)
    await page.goto('/?vista=productos')
    const categorias = page.getByRole('navigation', { name: 'Categorías' })
    await expect(categorias.getByRole('button', { name: 'Todo' })).toHaveAttribute('aria-pressed', 'true')
    await categorias.getByRole('button', { name: 'Hogar' }).click()
    await expect(categorias.getByRole('button', { name: 'Hogar' })).toHaveAttribute('aria-pressed', 'true')

    const activos = page.getByRole('list', { name: 'Filtros activos' })
    await expect(activos.getByRole('button', { name: 'Quitar filtro Hogar' })).toBeVisible()
    await activos.getByRole('button', { name: 'Quitar filtro Hogar' }).click()
    await expect(activos).toHaveCount(0)
    await expect(categorias.getByRole('button', { name: 'Todo' })).toHaveAttribute('aria-pressed', 'true')

    await page.getByRole('button', { name: /^Filtros/ }).click()
    await expect(page.getByRole('dialog')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  test('celular: muro en cascada y filtro simple de ofertas y precio, un toque cada uno', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await mock(page)
    await page.goto('/?vista=productos')
    const rapido = page.getByRole('group', { name: 'Filtro rápido de productos' })

    // Muro: dos columnas con tarjetas de alto distinto, así las columnas quedan desparejas.
    const tarjetas = page.locator('ul[data-muro] > li')
    await expect(tarjetas.first()).toBeVisible()
    const alturas = await tarjetas.evaluateAll((li) => li.slice(0, 4).map((x) => Math.round(x.getBoundingClientRect().height)))
    expect(new Set(alturas).size).toBeGreaterThan(1)

    // Ofertas: un toque filtra, otro lo quita.
    await rapido.getByRole('button', { name: 'Ofertas' }).click()
    await expect(rapido.getByRole('button', { name: 'Ofertas' })).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByText(/^5 productos/)).toBeVisible()
    await rapido.getByRole('button', { name: 'Ofertas' }).click()
    await expect(page.getByText(/^60 productos/)).toBeVisible()

    // Precio: «Hasta ₡…» se activa con un toque y aparece como filtro activo.
    const tope = rapido.getByRole('button', { name: /^Hasta/ }).first()
    await tope.click()
    await expect(tope).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByRole('list', { name: 'Filtros activos' })).toBeVisible()
  })
})

test.describe('Explorar → contenido → producto', () => {
  test('el recorrido completo en el celular', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await mock(page)
    await page.goto('/?vista=explorar')

    await expect(page.getByRole('heading', { name: 'Tienda destacada' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Detrás de cada negocio' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Tiendas nuevas' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Para vos' })).toBeVisible()

    const tipos = page.getByRole('group', { name: 'Tipo de contenido' })
    for (const nombre of ['Todo', 'Detrás de cámaras', 'Consejos', 'Ideas y usos', 'Historias']) {
      await expect(tipos.getByRole('button', { name: nombre })).toBeVisible()
    }
    await tipos.getByRole('button', { name: 'Consejos' }).click()
    await expect(tipos.getByRole('button', { name: 'Consejos' })).toHaveAttribute('aria-pressed', 'true')

    await page.getByRole('region', { name: /Detrás de cada negocio/ }).getByRole('link', { name: /Cómo tostamos el café/ }).first().click()
    await expect(page).toHaveURL(/\/contenido\/7$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Cómo tostamos el café de la finca' })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Reproducir Cómo tostamos el café de la finca' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Paso a paso' })).toBeVisible()
    await expect(page.getByText('Tostamos a fuego bajo')).toBeVisible()
    await expect(page.getByText('Café de la Finca').first()).toBeVisible()

    // Seguir, guardar (localStorage) y compartir (sin Web Share copia el enlace).
    await page.getByRole('button', { name: 'Seguir a Café de la Finca' }).click()
    await expect(page.getByRole('button', { name: 'Dejar de seguir a Café de la Finca' })).toHaveAttribute('aria-pressed', 'true')
    await page.getByRole('button', { name: 'Guardar' }).click()
    await expect(page.getByRole('button', { name: 'Guardado' })).toBeVisible()
    expect(await page.evaluate(() => localStorage.getItem('hc-contenido-guardado'))).toBe('["7"]')
    await expect(page.getByRole('button', { name: 'Compartir' })).toBeVisible()

    // Tres productos con «+»: agrega al carrito con la acción de siempre.
    await expect(page.getByRole('heading', { name: 'Productos de este contenido' })).toBeVisible()
    await page.getByRole('button', { name: 'Agregar Café molido 250 g al carrito' }).click()
    await expect.poll(() => page.evaluate(() => Object.keys(localStorage).some((k) => /cart/i.test(k) && /Caf/.test(localStorage.getItem(k) ?? '')))).toBe(true)
    // Se abre la hoja «Agregado a tu pedido»: se cierra para seguir.
    await expect(page.getByRole('dialog')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
    await expect(page.getByRole('heading', { name: 'Más contenidos' })).toBeVisible()

    // Al producto.
    await page.getByRole('link', { name: 'Café molido 250 g' }).first().click()
    await expect(page).toHaveURL(/\/productos\/101$/)
  })

  test('el texto del vendedor se muestra como texto y no se interpreta', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page)
    await page.route('**/api/public/contenido/7', (route) => route.fulfill({
      status: 200, contentType: 'application/json',
      body: JSON.stringify({ success: true, data: { ...CONTENIDO, titulo: '<img src=x onerror=window.__xss=1>Oferta', pasos: ['<b>negrita</b>'], videoUrl: 'javascript:alert(1)' } }),
    }))
    await page.goto('/contenido/7')
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('<img src=x onerror=window.__xss=1>Oferta')
    await expect(page.getByText('<b>negrita</b>')).toBeVisible()
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined()
    await expect(page.locator('iframe')).toHaveCount(0)
  })

  test('con el contenido apagado en el servidor (404) la fila se oculta sin error', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await mock(page, { contenido: 'apagado' })
    await page.goto('/?vista=explorar')
    await expect(page.getByRole('heading', { name: 'Tienda destacada' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Detrás de cada negocio' })).toHaveCount(0)
    await expect(page.getByText(/error|no pudimos/i)).toHaveCount(0)
    await page.goto('/contenido/7')
    await expect(page.getByRole('heading', { name: 'No encontramos este contenido' })).toBeVisible()
  })
})
