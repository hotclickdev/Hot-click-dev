import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const NEGOCIOS = [
  { slug: 'bruma-cafe', nombre: 'Bruma Café', logoUrl: '', categoria: 'Comidas', plan: 'EMPRENDEDOR', productos: 4 },
  { slug: 'casa-luna-506', nombre: 'Casa Luna 506', logoUrl: '', categoria: 'Hogar', plan: 'PYME', productos: 8 },
]

async function mockApis(page: Page) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    if (url.pathname === '/api/public/negocios') {
      const q = (url.searchParams.get('q') ?? '').toLowerCase()
      const data = NEGOCIOS.filter((n) => !q || n.nombre.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').includes(q))
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(data) })
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
}

/**
 * Mixto 4 (VITE_FF_NAVEGACION_V2, encendida en estos e2e): el encabezado ya no lleva la barra de categorías ni de
 * planes (Emprendimientos, Pymes, Negocio Plus, Servicios HOT). Debajo solo quedan Marcas, Productos y Explorar.
 */
test.describe('Encabezado del Mixto 4 sin barra de categorías ni de planes', () => {
  for (const [nombre, ancho] of [['desktop', 1440], ['móvil', 390]] as const) {
    test(`${nombre}: sin planes ni categorías en el header y con las tres pestañas debajo`, async ({ page }) => {
      await page.setViewportSize({ width: ancho, height: 900 })
      await mockApis(page)
      await page.goto('/', { waitUntil: 'domcontentloaded' })
      const header = page.locator('header')
      for (const texto of ['Todas las categorías', 'Emprendimientos', 'Pymes', 'Negocio Plus', 'Servicios HOT']) {
        await expect(header.getByRole('link', { name: texto, exact: true })).toHaveCount(0)
      }
      await expect(header.locator('a[href^="/negocios"], a[href^="/emprendimientos"]')).toHaveCount(0)
      await expect(header.locator('a[href="/carrito"]:visible')).toHaveAttribute('aria-label', /^Tu pedido/)
      const pestanas = page.getByRole('navigation', { name: 'Secciones del inicio' })
      expect((await pestanas.getByRole('link').allInnerTexts()).map((t) => t.trim())).toEqual(['Marcas', 'Productos', 'Explorar'])
    })
  }

  test('desktop: Vendé en HotClick y el botón Tu pedido en el header', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 })
    await mockApis(page)
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    const header = page.locator('header')
    await expect(header.getByRole('link', { name: 'Vendé en HotClick' })).toBeVisible()
    await expect(header.locator('a[href="/carrito"]:visible')).toHaveText('Tu pedido')
    await expect(header.getByRole('searchbox', { name: 'Buscar' })).toHaveAttribute('placeholder', 'Buscá una tienda o un producto')
  })
})

test.describe('Buscador: negocios por nombre', () => {
  test.use({ viewport: { width: 390, height: 844 } })

  // Mixto 4: en el inicio móvil el header no trae buscador; se abre desde Buscar de la barra inferior.
  const abrirBusqueda = (page: Page) =>
    page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('button', { name: 'Buscar' }).click()

  test('grupo Negocios con plan y enlace a la tienda, sin contacto', async ({ page }) => {
    await mockApis(page)
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    await abrirBusqueda(page)
    await page.getByRole('dialog').getByRole('searchbox').fill('luna')
    const dialogo = page.getByRole('dialog')
    await expect(dialogo.getByText('Negocios', { exact: true })).toBeVisible()
    await expect(dialogo.getByRole('button', { name: 'Casa Luna 506: ver tienda' })).toContainText('Pyme')
    await expect(dialogo.locator('a[href*="wa.me"]')).toHaveCount(0)
    await dialogo.getByRole('button', { name: 'Casa Luna 506: ver tienda' }).click()
    await expect(page).toHaveURL(/\/tienda\/casa-luna-506$/)
  })

  test('estado vacío sin productos ni negocios', async ({ page }) => {
    await mockApis(page)
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    await abrirBusqueda(page)
    await page.getByRole('dialog').getByRole('searchbox').fill('zzqx')
    await expect(page.getByRole('dialog').getByText(/No encontramos productos ni negocios para “zzqx”/)).toBeVisible()
  })
})
