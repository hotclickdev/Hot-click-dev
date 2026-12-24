import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Reorden del inicio (aprobado por el dueño el 23 dic 2026): hero corto con las pestañas pegadas, negocios, categorías,
 * ocasiones, presupuesto con ofertas, asistente y confianza. API simulada. Con `CAPTURAS_DIR` guarda capturas.
 */

const COLORES = ['#c8b8a6', '#8aa39b', '#d9c27a', '#6b7a8f', '#b56a4f', '#9fb3c8']
const prod = (id: number) => ({
  id, nombreProducto: `Producto artesanal ${id}`, precioVenta: 2000 + id * 700, stockActual: 8,
  imagenPrincipalUrl: id % 7 === 0 ? null : `/e2e-foto/${id}.svg`,
  categoria: { id: (id % 6) + 1, nombreCategoria: `Categoría ${(id % 6) + 1}` },
  empresaNombre: `Tienda ${id % 8}`, empresaSlug: `tienda-${id % 8}`, destacado: id % 5 === 0,
  enOferta: id % 9 === 0, precioOferta: id % 9 === 0 ? 1500 : null,
})
const CATALOGO = Array.from({ length: 40 }, (_, i) => prod(i + 1))
const NEGOCIOS = Array.from({ length: 10 }, (_, i) => ({ slug: `tienda-${i}`, nombre: `Tienda ${i}`, categoria: 'Hogar', plan: 'EMPRENDEDOR', productos: 4, logoUrl: '' }))
const CATEGORIAS = Array.from({ length: 6 }, (_, i) => ({ id: i + 1, nombreCategoria: `Categoría ${i + 1}` }))
const SLUGS = ['regalar', 'celebrar', 'antojo', 'para-mama', 'para-papa', 'con-amor', 'aventura', 'cuidarme', 'fiesta-en-casa', 'hogar-nuevo', 'mascotas', 'para-hoy']

type Opciones = { ocasiones?: 'ok' | 404 | 500 | 'html'; negocios?: 'ok' | 500 }

/** Devuelve las llamadas que mandan un mensaje al asistente (cualquier POST a una ruta de chat o IA). */
async function mock(page: Page, opc: Opciones = {}) {
  const enviosAlChat: string[] = []
  await page.route('**/e2e-foto/*.svg', (route) => {
    const id = Number(route.request().url().match(/(\d+)\.svg$/)?.[1] ?? 0)
    return route.fulfill({ contentType: 'image/svg+xml', body: `<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200"><rect width="200" height="200" fill="${COLORES[id % COLORES.length]}"/><circle cx="100" cy="100" r="${40 + (id % 30)}" fill="#fff" opacity=".35"/></svg>` })
  })
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const json = (status: number, body: unknown) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
    if (req.method() === 'POST' && /chat|ai|asistente/i.test(path)) enviosAlChat.push(path)
    if (path.endsWith('/public/ocasiones')) {
      const modo = opc.ocasiones ?? 404
      if (modo === 'html') return route.fulfill({ contentType: 'text/html', body: '<!doctype html><title>SPA</title>' })
      return modo === 'ok' ? json(200, SLUGS.map((slug) => ({ slug, nombre: slug }))) : json(modo, { success: false, message: 'x' })
    }
    if (path.endsWith('/public/negocios/destacados')) return json(200, NEGOCIOS.slice(0, 2).map((n) => ({ ...n, provincia: 'Heredia', fotoPortada: '' })))
    if (path.endsWith('/public/negocios')) return opc.negocios === 500 ? json(500, { message: 'x' }) : json(200, NEGOCIOS)
    if (path.endsWith('/categorias/publicas/con-productos')) {
      return json(200, { success: true, data: CATEGORIAS.map((c) => ({ id: c.id, slug: `categoria-${c.id}`, nombre: c.nombreCategoria, cantidad: 6, fotoUrl: c.id === 3 ? null : `/e2e-foto/${c.id}.svg` })) })
    }
    if (path.endsWith('/categorias/publicas')) return json(200, { success: true, data: CATEGORIAS })
    if (path.endsWith('/productos/destacados')) return json(200, { success: true, data: CATALOGO.filter((p) => p.destacado) })
    if (/\/productos$/.test(path)) return json(200, { success: true, data: { content: CATALOGO, totalElements: CATALOGO.length, totalPages: 1, number: 0, size: 50 } })
    return json(200, { success: true, data: [] })
  })
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-promo-seen', String(Date.now()))
  })
  return enviosAlChat
}

const pestanas = (page: Page) => page.getByRole('navigation', { name: 'Secciones del inicio' })
const ocasiones = (page: Page) => page.getByRole('region', { name: 'Comprá por ocasión' })

for (const [ancho, alto] of [[390, 844], [768, 1024], [1440, 900]] as const) {
  for (const oscuro of [false, true]) {
    test(`${ancho} ${oscuro ? 'oscuro' : 'claro'}: hero y pestañas en la primera pantalla, orden y sin desborde`, async ({ page }) => {
      await page.setViewportSize({ width: ancho, height: alto })
      await mock(page, { ocasiones: 'ok' })
      await page.goto('/')
      if (oscuro) {
        await page.locator('header').getByRole('button', { name: /tema/i }).filter({ visible: true }).click()
        await page.mouse.move(0, 0)
      }
      // El tema de verdad cambió: el hero tiene fondo oscuro u claro según corresponda.
      await expect.poll(() => page.locator('section[aria-labelledby="hero-titulo"]')
        .evaluate((e) => Number(getComputedStyle(e).backgroundColor.match(/\d+/)?.[0]) < 128)).toBe(oscuro)
      await expect(page.getByRole('heading', { level: 1 })).toHaveText('Comprá a negocios ticos, sin vueltas')
      await expect(page.locator('#home-confianza')).toBeAttached()

      const hero = (await page.locator('section[aria-labelledby="hero-titulo"]').boundingBox())!
      const nav = (await pestanas(page).boundingBox())!
      expect(Math.abs(hero.y + hero.height - nav.y), 'las pestañas van pegadas al hero').toBeLessThanOrEqual(1)
      // Con el hero entero, las pestañas y el título de los negocios antes de media pantalla y pico.
      expect(nav.y + nav.height).toBeLessThan(alto * 0.65)
      await expect(page.locator('#inicio-negocios')).toBeInViewport()

      const ids = ['inicio-negocios', 'home-categorias', 'inicio-ocasiones', 'inicio-presupuesto', 'inicio-ofertas', 'marcas-asistente', 'home-confianza']
      for (const id of ids) await expect(page.locator(`#${id}`)).toBeAttached()
      const ys = await page.evaluate((lista) => lista.map((id) => document.getElementById(id)?.getBoundingClientRect().top ?? -1), ids)
      expect(ys).not.toContain(-1)
      expect(ys).toEqual([...ys].sort((a, b) => a - b))
      await expect(page.locator('#home-nuevos')).toHaveCount(0)
      expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0)

      const dir = process.env.CAPTURAS_DIR
      if (dir) {
        const nombre = `${dir}/despues-${ancho}-${oscuro ? 'oscuro' : 'claro'}`
        await page.screenshot({ path: `${nombre}-primera-pantalla.png` })
        // Recorre la página para que carguen las fotos diferidas y se revelen las tarjetas.
        for (let y = 0; y < await page.evaluate(() => document.body.scrollHeight); y += 400) {
          await page.evaluate((v) => window.scrollTo(0, v), y)
          await page.waitForTimeout(80)
        }
        await page.evaluate(() => window.scrollTo(0, 0))
        await page.waitForTimeout(500)
        await page.screenshot({ path: `${nombre}-completa.png`, fullPage: true })
      }
    })
  }
}

test('el hero se ve sin observador ni movimiento', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.addInitScript(() => { Reflect.deleteProperty(window, 'IntersectionObserver') })
  await page.setViewportSize({ width: 390, height: 844 })
  await mock(page)
  await page.goto('/')
  const titulo = page.locator('#hero-titulo')
  await expect(titulo).toBeInViewport()
  const opacidades = await titulo.evaluate((el) => {
    const valores: string[] = []
    for (let n: Element | null = el; n; n = n.parentElement) valores.push(getComputedStyle(n).opacity)
    return valores
  })
  expect(new Set(opacidades)).toEqual(new Set(['1']))
})

test('negocios: 6 tarjetas a su tienda y enlace a todas en Explorar', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await mock(page)
  await page.goto('/')
  const seccion = page.getByRole('region', { name: 'Negocios para conocer' })
  await expect(seccion.locator('ul').first().locator('a[href^="/tienda/"]')).toHaveCount(6)
  await seccion.getByRole('link', { name: /^Ver todos/ }).click()
  await expect(page).toHaveURL(/\?vista=explorar#tiendas$/)
  await expect(page.locator('#tiendas-titulo')).toBeInViewport()
})

test('negocios con error: aviso con reintento y el resto de la página sigue', async ({ page }) => {
  await mock(page, { negocios: 500 })
  await page.goto('/')
  await expect(page.getByText('No pudimos cargar los negocios.')).toBeVisible({ timeout: 20_000 })
  await expect(page.getByRole('button', { name: 'Reintentar' })).toBeVisible()
  await expect(page.locator('#marcas-asistente')).toBeAttached()
})

for (const modo of [404, 500, 'html'] as const) {
  test(`ocasiones: con respuesta ${modo} la sección no existe`, async ({ page }) => {
    await mock(page, { ocasiones: modo })
    const respuesta = page.waitForResponse('**/api/public/ocasiones')
    await page.goto('/')
    await respuesta
    await expect(page.locator('#inicio-presupuesto')).toBeAttached()
    await expect(ocasiones(page)).toHaveCount(0)
  })
}

test('ocasiones en celular: 8 en fila, «Ver las 12» y el enlace abre el catálogo', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await mock(page, { ocasiones: 'ok' })
  await page.goto('/')
  const enlaces = ocasiones(page).getByRole('link')
  await expect(enlaces).toHaveCount(8)
  const boton = ocasiones(page).getByRole('button', { name: 'Ver las 12' })
  await boton.click()
  await expect(enlaces).toHaveCount(12)
  await expect(ocasiones(page).getByRole('button', { name: 'Ver menos' })).toHaveAttribute('aria-expanded', 'true')
  await enlaces.filter({ hasText: 'Para mamá' }).click()
  // #951: sin búsqueda ni marca /productos redirige a /categorias; el parámetro de ocasión viaja en el query.
  await expect(page).toHaveURL(/ocasion=para-mama/)
})

test('presupuesto: sin cifras en el inicio y el catálogo abre con el tope puesto', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  await mock(page)
  await page.goto('/')
  const seccion = page.getByRole('region', { name: 'Regalos para todo presupuesto' })
  await expect(seccion.getByRole('link')).toHaveCount(3)
  expect(await seccion.innerText()).not.toMatch(/\d|₡/)
  await seccion.getByRole('link', { name: /Un detalle chiquito/ }).click()
  // #951: /productos sin búsqueda ni marca ya no es un catálogo mezclado y redirige a /categorias (conservando el query).
  // Pendiente de decisión del dueño: a dónde llevan presupuesto y ocasiones. Aquí solo se comprueba que el enlace lleve el tope.
  await expect(page).toHaveURL(/precioMax=\d+/)
})

for (const ancho of [390, 1440]) {
  test(`${ancho}: la sugerencia del asistente escribe en el chat y no envía hasta tocar enviar`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    const envios = await mock(page)
    await page.goto('/')
    if (ancho === 390) {
      // El buscador del encabezado también está en el inicio.
      await page.locator('header').getByRole('button', { name: /Busc/ }).first().click()
      await page.getByRole('dialog', { name: 'Buscar en HotClick' }).getByRole('searchbox').fill('taza')
    } else {
      await page.getByRole('searchbox', { name: 'Buscar' }).fill('taza')
    }
    await page.getByRole('button', { name: 'Preguntale al asistente: taza para regalar' }).click()
    const chat = page.getByRole('dialog', { name: 'Asistente HotClick' })
    const caja = chat.getByRole('textbox')
    await expect(caja).toHaveValue('taza para regalar')
    await expect(caja).toBeFocused()
    // El envío automático de antes salía a los 700 ms.
    await page.waitForTimeout(1500)
    await expect(caja).toHaveValue('taza para regalar')
    expect(envios).toEqual([])
    await chat.getByRole('button', { name: /^Enviar/ }).click()
    await expect.poll(() => envios.length).toBe(1)
  })
}

test('las tarjetas de categoría del inicio abren /categoria/:slug', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  await mock(page)
  await page.goto('/')
  const enlace = page.locator('#home-categorias').locator('xpath=ancestor::section[1]').getByRole('link', { name: /Categoría 1/ }).first()
  await expect(enlace).toHaveAttribute('href', '/categoria/categoria-1')
})

// Solo con `CAPTURAS_DIR`: capturas de Explorar (buscador de tiendas, colecciones y mapa) para la aprobación.
for (const [ancho, alto] of [[390, 844], [1440, 900]] as const) {
  for (const oscuro of [false, true]) {
    test(`captura Explorar ${ancho} ${oscuro ? 'oscuro' : 'claro'}`, async ({ page }) => {
      test.skip(!process.env.CAPTURAS_DIR, 'solo con CAPTURAS_DIR')
      await page.setViewportSize({ width: ancho, height: alto })
      await mock(page, { ocasiones: 'ok' })
      await page.goto('/?vista=explorar')
      if (oscuro) {
        await page.locator('header').getByRole('button', { name: /tema/i }).filter({ visible: true }).click()
        await page.mouse.move(0, 0)
      }
      await page.waitForTimeout(800)
      const nombre = `${process.env.CAPTURAS_DIR}/explorar-${ancho}-${oscuro ? 'oscuro' : 'claro'}`
      await page.screenshot({ path: `${nombre}-primera-pantalla.png` })
      for (let y = 0; y < await page.evaluate(() => document.body.scrollHeight); y += 400) {
        await page.evaluate((v) => window.scrollTo(0, v), y)
        await page.waitForTimeout(80)
      }
      await page.evaluate(() => window.scrollTo(0, 0))
      await page.waitForTimeout(500)
      await page.screenshot({ path: `${nombre}-completa.png`, fullPage: true })
    })
  }
}
