import { test, expect, type Locator, type Page } from '@playwright/test'
import { mockCategorias, PRODUCTOS } from './helpers/categoriasFixtures'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const TECNOLOGIA = 'tecnologia-y-accesorios'
const ID_TECNOLOGIA = 7
const CONTRASTE_AA = 4.5

const sinDesborde = async (page: Page) =>
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0)

/** Contraste WCAG entre el color del texto y el primer fondo opaco que tiene detrás. */
const contraste = (texto: Locator) => texto.evaluate((el) => {
  const canales = (color: string) => (/[\d.]+/g[Symbol.match](color) ?? []).map(Number)
  const luminancia = (color: string) => {
    const [r, g, b] = canales(color).slice(0, 3).map((v) => {
      const c = v / 255
      return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
    })
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
  }
  let nodo: Element | null = el
  while (nodo && canales(getComputedStyle(nodo).backgroundColor)[3] === 0) nodo = nodo.parentElement
  const a = luminancia(getComputedStyle(el).color)
  const b = luminancia(getComputedStyle(nodo ?? document.body).backgroundColor)
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)
})

test.describe('Página de una categoría', () => {
  test('desde /categorias se entra a una sola categoría y el botón vuelve a todas', async ({ page }) => {
    await mockCategorias(page)
    await page.goto('/categorias')
    await page.getByRole('main').getByRole('link', { name: 'Tecnología y Accesorios' }).click()

    await expect(page).toHaveURL(new RegExp(`/categoria/${TECNOLOGIA}$`))
    await expect(page.getByRole('heading', { level: 1, name: 'Tecnología y Accesorios' })).toBeVisible()
    for (const p of PRODUCTOS) {
      await expect(page.locator(`main a[href="/productos/${p.id}"]`).first()).toBeAttached({ attached: p.categoriaId === ID_TECNOLOGIA })
    }
    // Sin casillas de otras categorías.
    await expect(page.getByRole('checkbox', { name: /Hogar|Ropa|Mascotas/ })).toHaveCount(0)

    await page.getByRole('main').getByRole('link', { name: 'Todas las categorías' }).click()
    await expect(page).toHaveURL(/\/categorias$/)
  })

  test('los negocios de la categoría enlazan a su tienda', async ({ page }) => {
    await mockCategorias(page)
    await page.goto(`/categoria/${TECNOLOGIA}`)
    const negocios = page.getByRole('region', { name: 'Negocios de esta categoría' })
    await expect(negocios.getByRole('link')).toHaveCount(3)
    await expect(negocios.getByRole('link', { name: /TicoTech Cartago/ })).toHaveAttribute('href', '/tienda/ticotech')
    await expect(negocios.getByRole('link', { name: /TicoTech Cartago/ })).toContainText('Cartago')
  })

  test('ordenar por precio cambia el orden y queda en la URL', async ({ page }) => {
    await mockCategorias(page)
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto(`/categoria/${TECNOLOGIA}?sort=price_desc`)
    await expect(page.locator('main article').first()).toContainText('Soporte para laptop')
    await page.goto(`/categoria/${TECNOLOGIA}?sort=price_asc`)
    await expect(page.locator('main article').first()).toContainText('Mouse gamer RGB')
  })

  test('una categoría que no existe da un aviso amable con salida a /categorias', async ({ page }) => {
    await mockCategorias(page)
    await page.goto('/categoria/no-existe')
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
    await expect(page.getByRole('main').locator('a[href="/categorias"]')).toHaveCount(2)
    await expect(page.locator('meta[name="robots"][content*="noindex"]').first()).toBeAttached()
  })

  test('una categoría sin productos muestra el estado vacío', async ({ page }) => {
    await mockCategorias(page, { vacia: { slug: 'jardin', nombre: 'Jardín' } })
    await page.goto('/categoria/jardin')
    await expect(page.getByRole('heading', { level: 1, name: 'Jardín' })).toBeVisible()
    await expect(page.locator('main article')).toHaveCount(0)
    await expect(page.getByRole('main').locator('a[href="/categorias"]')).toHaveCount(2)
  })

  test('el botón de volver recibe el foco del teclado y se ve', async ({ page }) => {
    await mockCategorias(page)
    await page.goto(`/categoria/${TECNOLOGIA}`)
    const volver = page.getByRole('main').getByRole('link', { name: 'Todas las categorías' })
    await expect(volver).toBeVisible()
    await page.keyboard.press('Tab')
    await volver.focus()
    const foco = await volver.evaluate((el) => {
      const s = getComputedStyle(el)
      return { contorno: s.outlineStyle !== 'none' && parseFloat(s.outlineWidth) > 0, sombra: s.boxShadow !== 'none' }
    })
    expect(foco.contorno || foco.sombra).toBe(true)
  })

  for (const tema of ['light', 'dark'] as const) {
    test(`tema ${tema}: el acento contrasta y no hay desborde a 390, 768 y 1440`, async ({ page }) => {
      await mockCategorias(page, { tema })
      for (const slug of [TECNOLOGIA, 'velas-de-dona-ana']) {
        for (const ancho of [390, 768, 1440]) {
          await page.setViewportSize({ width: ancho, height: 900 })
          await page.goto(`/categoria/${slug}`)
          const titulo = page.getByRole('heading', { level: 1 })
          await expect(titulo).toBeVisible()
          await expect(page.locator('main article').first()).toBeVisible()
          expect(await contraste(titulo)).toBeGreaterThanOrEqual(CONTRASTE_AA)
          await sinDesborde(page)
        }
      }
    })
  }
})

test.describe('/productos ya no muestra el catálogo mezclado', () => {
  for (const [vieja, nueva] of [
    ['/productos', '/categorias'],
    ['/productos?categoria=7', `/categoria/${TECNOLOGIA}`],
    ['/productos?cat=7', `/categoria/${TECNOLOGIA}`],
    ['/productos?categoria=ropa-y-moda', '/categoria/ropa-y-moda'],
    ['/productos?categoria=Ropa%20y%20Moda&utm_source=ig', '/categoria/ropa-y-moda?utm_source=ig'],
    ['/productos?categoria=inventada', '/categorias'],
  ]) {
    test(`${vieja} lleva a ${nueva}`, async ({ page }) => {
      await mockCategorias(page)
      await page.goto(vieja)
      await expect.poll(() => { const u = new URL(page.url()); return u.pathname + u.search }).toBe(nueva)
      await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible()
    })
  }

  test('el buscador del encabezado sigue buscando en todo el catálogo', async ({ page }) => {
    await mockCategorias(page)
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto(`/categoria/${TECNOLOGIA}`)
    const buscador = page.locator('header').getByRole('combobox').or(page.locator('header form[role="search"] input')).first()
    await buscador.fill('silla')
    await buscador.press('Enter')
    await expect(page).toHaveURL(/\/productos\?.*(search|q)=silla/)
    await expect(page.locator('main').getByText('Silla de comedor').first()).toBeVisible()
  })
})
