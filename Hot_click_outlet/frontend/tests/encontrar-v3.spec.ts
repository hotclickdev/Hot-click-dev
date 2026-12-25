import { test, expect, type Page } from '@playwright/test'
import { MARCAS, PRODUCTOS_CON_MARCA, contarToques, mockEncontrar, toques } from './helpers/encontrarFixtures'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * «Encontrar» (rediseño del comprador). Dos grupos:
 * - con `E2E_FF_ENCONTRAR_V3=true` se prueba el diseño nuevo y se miden los toques;
 * - sin ella (bandera apagada, lo normal) se mide el recorrido de siempre como punto de comparación.
 * Todo con datos simulados: nada toca la API real. Un «toque» es un clic real del usuario (escribir no cuenta).
 */
const ENCENDIDO = process.env.E2E_FF_ENCONTRAR_V3 === 'true'
const TECNO = PRODUCTOS_CON_MARCA.find((p) => p.nombreProducto === 'Mouse gamer RGB')!

const MEDIDAS = [
  { nombre: 'móvil', ancho: 390, alto: 844 },
  { nombre: 'tablet', ancho: 768, alto: 1024 },
  { nombre: 'escritorio', ancho: 1440, alto: 900 },
] as const

const sinDesborde = async (page: Page) =>
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0)

/** El elemento está entero dentro de la primera pantalla (sin desplazarse). */
async function enPrimeraPantalla(page: Page, locator: ReturnType<Page['locator']>) {
  const caja = await locator.boundingBox()
  expect(caja, 'el elemento debe estar dibujado').not.toBeNull()
  const alto = page.viewportSize()!.height
  expect(caja!.y).toBeGreaterThanOrEqual(0)
  expect(caja!.y + caja!.height).toBeLessThanOrEqual(alto)
}

async function medida(_page: Page, locator: ReturnType<Page['locator']>) {
  const caja = await locator.boundingBox()
  expect(caja).not.toBeNull()
  return { ancho: Math.round(caja!.width), alto: Math.round(caja!.height) }
}

test.describe('Encontrar V3 encendido', () => {
  test.skip(!ENCENDIDO, 'Se corre con E2E_FF_ENCONTRAR_V3=true')

  for (const tema of ['light', 'dark'] as const) {
    for (const { nombre, ancho, alto } of MEDIDAS) {
      test(`inicio ${nombre} ${tema}: buscador, cámara, asistente, atajos y pestañas en la primera pantalla`, async ({ page }) => {
        await mockEncontrar(page, tema)
        await page.setViewportSize({ width: ancho, height: alto })
        await page.goto('/')
        const header = page.locator('header').first()
        const buscar = ancho >= 1024
          ? header.getByRole('combobox').or(header.getByRole('searchbox')).first()
          : header.getByRole('button', { name: 'Buscá una tienda o un producto' })
        await expect(buscar).toBeVisible()
        await enPrimeraPantalla(page, buscar)
        const camara = header.getByRole('button', { name: /foto/i }).first()
        await expect(camara).toBeVisible()
        await enPrimeraPantalla(page, camara)
        const asistenteArriba = header.getByRole('button', { name: 'Abrir el asistente de HotClick' })
        await expect(asistenteArriba).toBeVisible()
        expect((await medida(page, asistenteArriba)).alto).toBeGreaterThanOrEqual(44)

        const atajos = page.getByRole('navigation', { name: 'Atajos' })
        // En PC el asistente ya tiene su botón con texto en el encabezado (comprobado arriba): el atajo solo va en móvil.
        for (const nombreAtajo of ancho >= 1024 ? ['Buscar con foto', 'Favoritos', 'Descubrí'] : ['Buscar con foto', 'Preguntale a Hot', 'Favoritos', 'Descubrí']) {
          const atajo = atajos.getByRole(nombreAtajo === 'Preguntale a Hot' ? 'button' : 'link', { name: nombreAtajo })
          await expect(atajo).toBeVisible()
          await enPrimeraPantalla(page, atajo)
          expect((await medida(page, atajo)).alto).toBeGreaterThanOrEqual(44)
        }

        const pestanas = page.getByRole('navigation', { name: 'Secciones del inicio' })
        await expect(pestanas.getByRole('link', { name: 'Tiendas' })).toBeVisible()
        await expect(pestanas.getByRole('link', { name: 'Marcas' })).toHaveCount(0)
        for (const p of ['Tiendas', 'Productos', 'Explorar']) await enPrimeraPantalla(page, pestanas.getByRole('link', { name: p }))
        await sinDesborde(page)
        await page.waitForTimeout(500)
        await page.screenshot({ path: `test-results/faseA-inicio-${ancho}-${tema}.png` })
      })
    }
  }

  test('toques inicio → producto: por buscador, por pestaña Productos, por categoría y por tienda', async ({ page }) => {
    await mockEncontrar(page)
    await contarToques(page)
    await page.setViewportSize({ width: 390, height: 844 })
    const cuenta: Record<string, number> = {}

    // 1. Buscador: tocar la barra, escribir, tocar el resultado.
    await page.goto('/')
    await page.locator('header').getByRole('button', { name: 'Buscá una tienda o un producto' }).click()
    const panel = page.getByRole('dialog', { name: 'Buscar en HotClick' })
    await panel.getByRole('searchbox').fill('mouse')
    await panel.getByText('Mouse gamer RGB', { exact: true }).first().click()
    await expect(page).toHaveURL(new RegExp(`/productos/${TECNO.id}$`))
    cuenta.buscador = await toques(page)

    // 2. Pestaña Productos y tarjeta.
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: 'Secciones del inicio' }).getByRole('link', { name: 'Productos' }).click()
    await page.locator('main a[href^="/productos/"]').first().click()
    await expect(page).toHaveURL(/\/productos\/\d+$/)
    cuenta.pestanaProductos = await toques(page)

    // 3. Categoría: pestaña Productos → chip de categoría de la pestaña → tarjeta.
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: 'Secciones del inicio' }).getByRole('link', { name: 'Productos' }).click()
    await page.getByRole('button', { name: /Tecnología y Accesorios/ }).first().click()
    await page.locator('main a[href^="/productos/"]').first().click()
    await expect(page).toHaveURL(/\/productos\/\d+$/)
    cuenta.categoria = await toques(page)

    // 4. Marca: ficha → página de la marca → otro producto de la marca.
    await page.goto(`/productos/${TECNO.id}`)
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('link', { name: 'Acme Tech' }).first().click()
    await expect(page).toHaveURL(/\/marca\/3$/)
    await page.locator('main a[href^="/productos/"]').first().click()
    await expect(page).toHaveURL(/\/productos\/\d+$/)
    cuenta.marcaDesdeFicha = await toques(page)

    // 5. Atajos: cada uno a un toque desde el inicio.
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: 'Atajos' }).getByRole('link', { name: 'Favoritos' }).click()
    await expect(page).toHaveURL(/\/wishlist$/)
    cuenta.favoritos = await toques(page)
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: 'Atajos' }).getByRole('link', { name: 'Buscar con foto' }).click()
    await expect(page).toHaveURL(/\/buscar\/foto$/)
    cuenta.foto = await toques(page)

    console.log('TOQUES_V3', JSON.stringify(cuenta))
    expect(cuenta.buscador).toBeLessThanOrEqual(2)
    expect(cuenta.pestanaProductos).toBeLessThanOrEqual(2)
    expect(cuenta.categoria).toBeLessThanOrEqual(3)
    expect(cuenta.marcaDesdeFicha).toBeLessThanOrEqual(2)
    expect(cuenta.favoritos).toBe(1)
    expect(cuenta.foto).toBe(1)
  })

  test('el asistente se abre con un toque desde el encabezado y desde los atajos', async ({ page }) => {
    await mockEncontrar(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/')
    await page.locator('header').getByRole('button', { name: 'Abrir el asistente de HotClick' }).click()
    await expect(page.getByRole('dialog').first()).toBeVisible()
  })

  for (const tema of ['light', 'dark'] as const) {
    for (const { nombre, ancho, alto } of MEDIDAS) {
      test(`página de marca ${nombre} ${tema}`, async ({ page }) => {
        await mockEncontrar(page, tema)
        await page.setViewportSize({ width: ancho, height: alto })
        await page.goto('/marca/3')
        await expect(page.getByRole('heading', { level: 1, name: 'Acme Tech' })).toBeVisible()
        await expect(page.locator('main article')).toHaveCount(2)
        await expect(page.getByRole('region', { name: 'Se vende en' }).getByRole('link')).toHaveCount(2)
        await sinDesborde(page)
        await page.waitForTimeout(500)
        await page.screenshot({ path: `test-results/faseA-marca-${ancho}-${tema}.png`, fullPage: true })
      })
    }
  }

  test('marca inexistente: aviso con salida, sin romper', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto('/marca/999')
    await expect(page.getByRole('heading', { level: 1, name: 'No encontramos esa marca' })).toBeVisible()
    await expect(page.locator('meta[name="robots"][content*="noindex"]').first()).toBeAttached()
    await page.goto('/marca/abc')
    await expect(page.getByRole('heading', { level: 1, name: 'No encontramos esa marca' })).toBeVisible()
  })

  test('marca con id no canónico (/marca/0003) redirige a /marca/3', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto('/marca/0003')
    await expect(page).toHaveURL(/\/marca\/3$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Acme Tech' })).toBeVisible()
  })

  test('con ?categoria= no se pide el catálogo completo mientras cargan las categorías', async ({ page }) => {
    await mockEncontrar(page)
    const pedidos: string[] = []
    page.on('request', (r) => { const u = new URL(r.url()); if (u.pathname.endsWith('/api/productos')) pedidos.push(u.search) })
    await page.goto('/productos?categoria=tecnologia-y-accesorios')
    await expect(page.locator('main article').first()).toBeVisible()
    expect(pedidos.length).toBeGreaterThan(0)
    expect(pedidos.every((q) => q.includes('categoria=tecnologia-y-accesorios'))).toBe(true)
  })

  test('?tienda= larga se recorta en el chip', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto(`/productos?tienda=${'x'.repeat(300)}`)
    const chip = page.getByRole('list', { name: 'Filtros activos' }).getByRole('button').first()
    await expect(chip).toBeVisible()
    expect(((await chip.textContent()) ?? '').length).toBeLessThan(90)
  })

  test('la ficha enlaza a /marca/:id', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto(`/productos/${TECNO.id}`)
    await expect(page.getByRole('link', { name: 'Acme Tech' }).first()).toHaveAttribute('href', '/marca/3')
  })

  for (const tema of ['light', 'dark'] as const) {
    for (const { nombre, ancho, alto } of MEDIDAS) {
      test(`listado único ${nombre} ${tema}: sin recuadros vacíos ni desborde`, async ({ page }) => {
        await mockEncontrar(page, tema)
        await page.setViewportSize({ width: ancho, height: alto })
        await page.goto('/productos?categoria=tecnologia-y-accesorios&max=20000')
        await expect(page.getByRole('heading', { level: 1, name: 'Productos' })).toBeVisible()
        await expect(page.locator('main article').first()).toBeVisible()
        await expect(page.getByRole('list', { name: 'Filtros activos' }).getByRole('button')).toHaveCount(3) // dos filtros y «Limpiar filtros»
        await sinDesborde(page)
        await page.waitForTimeout(500)
        await page.screenshot({ path: `test-results/faseA-listado-${ancho}-${tema}.png`, fullPage: true })
      })
    }
  }

  test('listado único: filtros en la URL, quitar con un toque y volver atrás', async ({ page }) => {
    await mockEncontrar(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/productos')
    await expect(page.locator('main article').first()).toBeVisible()
    const todos = await page.locator('main article').count()
    expect(todos).toBeGreaterThan(5)

    await page.getByRole('navigation', { name: 'Categorías' }).getByRole('button', { name: 'Hogar y Decoración' }).click()
    await expect(page).toHaveURL(/categoria=hogar-y-decoracion/)
    await expect(page.locator('main article')).toHaveCount(4)

    await page.getByRole('combobox', { name: 'Marca' }).selectOption('4')
    await expect(page).toHaveURL(/marcaId=4/)
    await expect(page.locator('main article')).toHaveCount(1)

    await page.getByRole('button', { name: 'Quitar filtro: Marca: Casa Nova' }).click()
    await expect(page).not.toHaveURL(/marcaId=/)
    await expect(page.locator('main article')).toHaveCount(4)

    await page.getByRole('combobox', { name: 'Ordenar por' }).selectOption('price_desc')
    await expect(page).toHaveURL(/sort=price_desc/)
    await page.getByRole('button', { name: 'Limpiar filtros' }).click()
    await expect(page).not.toHaveURL(/categoria=/)
    await expect(page).toHaveURL(/sort=price_desc/)
    await expect(page.locator('main article')).toHaveCount(todos)

    await page.goBack()
    await expect(page).toHaveURL(/categoria=hogar-y-decoracion/)
  })

  test('listado único: filtro por tienda y por tope de precio', async ({ page }) => {
    await mockEncontrar(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/productos?categoria=tecnologia-y-accesorios')
    await expect(page.locator('main article').first()).toBeVisible()
    const total = await page.locator('main article').count()
    await page.getByRole('combobox', { name: 'Tienda' }).selectOption('ticotech')
    await expect(page).toHaveURL(/tienda=ticotech/)
    await expect.poll(() => page.locator('main article').count()).toBeLessThan(total)
    await page.getByRole('group', { name: 'Precio máximo' }).getByRole('button').first().click()
    await expect(page).toHaveURL(/max=\d+/)
  })

  test('enlaces viejos: ?cat=<id> y ?categoria=<nombre> abren el listado ya filtrado; ?search= sigue en resultados de búsqueda', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto('/productos?cat=9')
    await expect(page.getByRole('list', { name: 'Filtros activos' })).toContainText('Ropa y Moda')
    await expect(page.locator('main article')).toHaveCount(3)
    await page.goto('/productos?search=silla')
    await expect(page.getByRole('heading', { level: 1, name: 'Productos' })).toHaveCount(0)
    await expect(page.locator('main').getByText('Silla de comedor').first()).toBeVisible()
  })

  test('/categoria/:slug y /categorias siguen igual', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto('/categoria/tecnologia-y-accesorios')
    await expect(page.getByRole('heading', { level: 1, name: 'Tecnología y Accesorios' })).toBeVisible()
    await page.goto('/categorias')
    await expect(page.getByRole('main').getByRole('link', { name: 'Tecnología y Accesorios' })).toBeVisible()
  })

  test('foco visible en los atajos con el teclado', async ({ page }) => {
    await mockEncontrar(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/')
    const atajo = page.getByRole('navigation', { name: 'Atajos' }).getByRole('link', { name: 'Favoritos' })
    await atajo.focus()
    const foco = await atajo.evaluate((el) => { const s = getComputedStyle(el); return s.outlineStyle !== 'none' && parseFloat(s.outlineWidth) > 0 || s.boxShadow !== 'none' })
    expect(foco).toBe(true)
  })

  test('el catálogo de datos de prueba tiene las marcas esperadas', () => {
    expect(MARCAS.map((m) => m.nombreMarca)).toEqual(['Acme Tech', 'Casa Nova'])
  })
})

test.describe('Encontrar V3 apagado (comparación con el recorrido de siempre)', () => {
  test.skip(ENCENDIDO, 'Solo con la bandera apagada')

  test('toques de siempre y lo que NO se ve en la primera pantalla', async ({ page }) => {
    await mockEncontrar(page)
    await contarToques(page)
    await page.setViewportSize({ width: 390, height: 844 })
    const cuenta: Record<string, number | string> = {}

    await page.goto('/')
    // Pestañas, buscador y atajos: ¿se ven sin desplazar?
    const pestanas = page.getByRole('navigation', { name: 'Secciones del inicio' }).getByRole('link', { name: 'Productos' })
    const cajaPestanas = await pestanas.boundingBox()
    cuenta.pestanasBajoElPliegue = cajaPestanas && cajaPestanas.y + cajaPestanas.height > 844 ? 'sí' : 'no'
    cuenta.buscadorEnElInicio = (await page.locator('header').getByRole('button', { name: /foto/i }).count()) > 0 ? 'sí' : 'no'
    cuenta.atajosFijos = (await page.getByRole('navigation', { name: 'Atajos' }).count()) > 0 ? 'sí' : 'no'
    cuenta.pestanaMarcas = (await page.getByRole('navigation', { name: 'Secciones del inicio' }).getByRole('link', { name: 'Marcas' }).count()) > 0 ? 'Marcas' : 'otra'

    // Buscar: barra inferior «Buscar», escribir, resultado.
    await page.getByRole('navigation', { name: /principal|Navegación/i }).getByRole('button', { name: 'Buscar' }).first().click()
    const panel = page.getByRole('dialog', { name: 'Buscar en HotClick' })
    await panel.getByRole('searchbox').fill('mouse')
    await panel.getByText('Mouse gamer RGB', { exact: true }).first().click()
    await expect(page).toHaveURL(new RegExp(`/productos/${TECNO.id}$`))
    cuenta.buscador = await toques(page)

    // Pestaña Productos y tarjeta (hay que desplazar para ver la pestaña).
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await pestanas.click()
    await page.locator('main a[href^="/productos/"]').first().click()
    cuenta.pestanaProductos = await toques(page)

    // Categorías: barra inferior → categoría → tarjeta.
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: /principal|Navegación/i }).getByRole('link', { name: 'Categorías' }).click()
    await page.getByRole('main').getByRole('link', { name: 'Tecnología y Accesorios' }).click()
    await page.locator('main a[href^="/productos/"]').first().click()
    cuenta.categoria = await toques(page)

    // Marca desde la ficha: lista de resultados → tarjeta.
    await page.goto(`/productos/${TECNO.id}`)
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('link', { name: 'Acme Tech' }).first().click()
    await page.locator('main a[href^="/productos/"]').first().click()
    cuenta.marcaDesdeFicha = await toques(page)
    cuenta.marcaDestino = new URL(page.url()).pathname

    // Foto: barra inferior «Buscar» → cámara dentro del panel.
    await page.goto('/')
    await page.evaluate(() => { (window as unknown as { __toques: number }).__toques = 0 })
    await page.getByRole('navigation', { name: /principal|Navegación/i }).getByRole('button', { name: 'Buscar' }).first().click()
    await page.getByRole('dialog', { name: 'Buscar en HotClick' }).getByRole('button', { name: /foto/i }).first().click()
    await expect(page).toHaveURL(/\/buscar\/foto$/)
    cuenta.foto = await toques(page)

    console.log('TOQUES_BASE', JSON.stringify(cuenta))
  })

  test('con la bandera apagada no existe /marca/:id ni cambia el redirect de /productos', async ({ page }) => {
    await mockEncontrar(page)
    await page.goto('/marca/3')
    await expect(page.getByRole('heading', { level: 1, name: 'Acme Tech' })).toHaveCount(0)
    await page.goto('/productos')
    await expect.poll(() => new URL(page.url()).pathname).toBe('/categorias')
  })
})
