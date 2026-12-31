import { test, expect, type Page } from '@playwright/test'
import { mockCategorias } from './helpers/categoriasFixtures'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/** Camino móvil del shell Figma: barra inferior «Categorías» (`43:1530`) → mosaico de la categoría. */
async function abrirCategoriaDelMenu(page: Page, nombre: string) {
  await page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link', { name: 'Categorías' }).click()
  await expect(page).toHaveURL(/\/categorias$/)
  await page.getByRole('main').getByRole('link', { name: nombre }).click()
}

test.describe('Nav móvil — categorías desde la barra inferior', () => {
  test.use({ viewport: { width: 375, height: 700 } })

  test('cada categoría abre su página y muestra solo lo suyo', async ({ page }) => {
    await mockCategorias(page)
    await page.goto('/', { waitUntil: 'domcontentloaded' })

    await abrirCategoriaDelMenu(page, 'Tecnología y Accesorios')
    await expect(page).toHaveURL(/\/categoria\/tecnologia-y-accesorios$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Tecnología y Accesorios' })).toBeVisible()
    await expect(page.getByText('Mouse gamer RGB')).toBeVisible()
    await expect(page.getByText('Silla de comedor')).toHaveCount(0)

    await abrirCategoriaDelMenu(page, 'Hogar y Decoración')
    await expect(page).toHaveURL(/\/categoria\/hogar-y-decoracion$/)
    await expect(page.getByRole('heading', { level: 1, name: 'Hogar y Decoración' })).toBeVisible()
    await expect(page.getByText('Silla de comedor')).toBeVisible()
    await expect(page.getByText('Mouse gamer RGB')).toHaveCount(0)
  })
})
