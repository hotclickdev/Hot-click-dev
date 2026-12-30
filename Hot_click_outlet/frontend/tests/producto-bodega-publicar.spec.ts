/**
 * QA 2026-12-04 (P0-3, P1-9, P1-10, P3-19): alta de producto con bodega, mensaje veraz y primer clic.
 * API simulada. Run: pnpm exec playwright test tests/producto-bodega-publicar.spec.ts
 */
import { test, expect, type Page, type Route } from '@playwright/test'
import { entrarSeller } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

type Bodega = { id: number; nombreBodega: string; direccionExacta: string; productosActivos: number }

async function simularApi(page: Page, bodegas: Bodega[], visibleCatalogo: boolean) {
  const enviados: Record<string, unknown>[] = []
  await page.route('**/api/bodegas', async (route: Route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: bodegas }),
    })
  })
  await page.route('**/api/productos', async (route: Route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    enviados.push(route.request().postDataJSON() as Record<string, unknown>)
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        success: true,
        message: visibleCatalogo
          ? 'Producto creado'
          : 'Producto creado — se publicará en el catálogo cuando tu negocio sea aprobado',
        data: { id: 99, visibleCatalogo },
      }),
    })
  })
  return enviados
}

/** Llega al último paso (Descripción y stock) del alta de catálogo. */
async function llegarAlUltimoPaso(page: Page) {
  await page.goto('/emprendedor/productos/nuevo/catalogo', { waitUntil: 'domcontentloaded' })
  await expect(page.getByText('Paso 2 de 5')).toBeVisible({ timeout: 15_000 })
  await page.getByRole('button', { name: 'Continuar' }).click()
  await page.getByLabel('Nombre del producto').fill('Tortillas')
  await page.getByRole('button', { name: /Ropa/i }).click()
  await page.getByRole('button', { name: 'Continuar' }).click()
  await expect(page.getByRole('heading', { name: 'Precios' })).toBeVisible()
  await page.getByRole('spinbutton', { name: 'Precio de venta' }).fill('2500')
  await page.getByRole('button', { name: 'Continuar' }).click()
  await expect(page.getByRole('heading', { name: 'Descripción y stock' })).toBeVisible()
  await page.getByLabel('Stock disponible').fill('20')
}

test.describe('Alta de producto: bodega, mensaje y primer clic', () => {
  test('una sola bodega: no pregunta, la usa, y publicar responde al primer clic sin esperar', async ({ page }) => {
    await entrarSeller(page, 'EMPRENDEDOR', { categorias: true })
    const enviados = await simularApi(page, [
      { id: 7, nombreBodega: 'San José', direccionExacta: 'Centro', productosActivos: 0 },
    ], true)
    await llegarAlUltimoPaso(page)
    await expect(page.getByTestId('bodega-unica')).toHaveText('Este stock queda en tu bodega San José.')
    await expect(page.getByRole('group', { name: 'Bodega del stock' })).toHaveCount(0)

    // Primer clic inmediato (sin esperar los 600 ms de la guardia): debe enviarse la petición.
    await page.getByRole('button', { name: 'Publicar producto' }).click()
    await expect(page.getByRole('heading', { name: 'Producto publicado' })).toBeVisible()
    expect(enviados).toHaveLength(1)
    expect(enviados[0]).toMatchObject({ bodegaId: 7, stockActual: 20 })
  })

  test('varias bodegas: elige con chips y la elegida viaja en la petición', async ({ page }) => {
    await entrarSeller(page, 'EMPRENDEDOR', { categorias: true })
    const enviados = await simularApi(page, [
      { id: 7, nombreBodega: 'San José', direccionExacta: 'Centro', productosActivos: 0 },
      { id: 9, nombreBodega: 'Cartago', direccionExacta: 'Oeste', productosActivos: 0 },
    ], true)
    await llegarAlUltimoPaso(page)
    const grupo = page.getByRole('group', { name: 'Bodega del stock' })
    await expect(grupo.getByRole('button', { name: 'San José' })).toBeVisible()
    await grupo.getByRole('button', { name: 'Cartago' }).click()
    await page.getByRole('button', { name: 'Publicar producto' }).click()
    await expect(page.getByRole('heading', { name: 'Producto publicado' })).toBeVisible()
    expect(enviados[0]).toMatchObject({ bodegaId: 9 })
  })

  test('negocio sin aprobar: el mensaje final no dice publicado y explica la pausa', async ({ page }) => {
    await entrarSeller(page, 'EMPRENDEDOR', { categorias: true })
    await simularApi(page, [
      { id: 7, nombreBodega: 'San José', direccionExacta: 'Centro', productosActivos: 0 },
    ], false)
    await llegarAlUltimoPaso(page)
    await page.getByRole('button', { name: 'Publicar producto' }).click()
    await expect(page.getByRole('heading', { name: 'Producto guardado' })).toBeVisible()
    await expect(page.getByText('Quedó pausado. Se publicará en el catálogo cuando tu negocio sea aprobado.')).toBeVisible()
    await expect(page.getByText('Ya está en tu catálogo')).toHaveCount(0)
  })

  test('Mis Bodegas muestra los productos reales de cada bodega', async ({ page }) => {
    await entrarSeller(page, 'EMPRENDEDOR')
    await simularApi(page, [
      { id: 7, nombreBodega: 'San José', direccionExacta: 'Centro', productosActivos: 2 },
    ], true)
    await page.goto('/emprendedor/opciones/bodegas', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(/Centro · 2 productos/)).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText(/0 productos/)).toHaveCount(0)
  })
})
