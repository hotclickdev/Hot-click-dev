import { test, expect, type Page } from '@playwright/test'
import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const EMPRESA = {
  nombreComercial: 'Demo Store',
  colorPrimario: '#E73B33',
  colorSecundario: '#152B5E',
  colorAcento: '#1747A8',
}

const PRODUCTO = { id: 1, nombre: 'Mouse', precio: 5000, stock: 4 }

async function mockTiendaPdp(page: Page) {
  await page.route('**/api/tienda/demo**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/productos/')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: PRODUCTO }),
      })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: EMPRESA }),
    })
  })
}

test.describe('Ficha de tienda — Comprar ahora', () => {
  test('el primario va al checkout de esta tienda; agregar se queda', async ({ page }) => {
    await mockTiendaPdp(page)
    await page.goto('/tienda/demo/producto/1', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1, name: 'Mouse' })).toBeVisible()

    // Barra fija del móvil o fila del escritorio (Figma 28:977 / 29:2150): una sola está visible.
    const comprar = page.getByRole('button', { name: 'Comprar ahora' }).filter({ visible: true })
    const agregar = page.getByRole('button', { name: /^Agregar · / }).filter({ visible: true })
    await expect(comprar).toBeVisible()
    await expect(agregar).toBeVisible()

    await agregar.click()
    await expect(page).toHaveURL(/\/tienda\/demo\/producto\/1/)
    await expect(page.getByRole('button', { name: 'Agregado al pedido' }).filter({ visible: true })).toBeVisible()

    await comprar.click()
    await expect(page).toHaveURL(/\/tienda\/demo\/checkout/)
    await expect(page.getByRole('heading', { name: 'Finalizar pedido' })).toBeVisible()
    await expect(page.getByText('Mouse')).toBeVisible()
    // a0c6ea812: el checkout de tienda propia va sin cabecera; el nombre de la tienda está en el resumen.
    await expect(page.getByText('Demo Store', { exact: true })).toBeVisible()
  })
})

test('Comprar ahora de tienda usa el carrito de esa tienda', () => {
  const raiz = dirname(fileURLToPath(import.meta.url))
  const pagina = readFileSync(join(raiz, '../src/pages/tienda/TiendaProductoPage.tsx'), 'utf8')
  expect(pagina).toContain('agregarAlCarrito(producto, cantidad)')
  expect(pagina).toContain("navigate(`/tienda/${slug}/checkout`)")
  expect(pagina).toContain('if (!agregado) agregarAlCarrito(producto, cantidad)')
  expect(pagina).not.toContain('useCartStore')
})
