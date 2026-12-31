import { expect, test, type Page } from '@playwright/test'
import { ALTOS, ANCHOS, SELECTORES_V2, type Ancho } from './especificacion'
import { esperarPantallaQuieta, simularApi } from './datosFidelidad'
import { compararConReferencia, soloConConfigFidelidad } from './visual'

soloConConfigFidelidad()

/** Pestañas Productos y Explorar (bandera encendida): orden que fija la ESPECIFICACION y comparación visual. */

async function abrir(page: Page, ancho: Ancho, vista: 'productos' | 'explorar') {
  await page.setViewportSize({ width: ANCHOS[ancho], height: ALTOS[ancho] })
  await simularApi(page)
  await page.goto(`/?vista=${vista}`)
  await esperarPantallaQuieta(page)
  test.skip(await page.locator(SELECTORES_V2.pestanas).count() === 0,
    'Este servidor tiene la navegación nueva apagada: correr con -c tests/fidelidad/playwright.fidelidad.config.ts (proyecto v2).')
}

const yDe = (page: Page, nombre: string) => page.getByRole('heading', { name: nombre }).first()
  .evaluate((e) => e.getBoundingClientRect().top + window.scrollY)

for (const ancho of ['celular', 'pc'] as const) {
  test(`Explorar a ${ANCHOS[ancho]} px: Detrás de cada negocio va primero y la tienda destacada después`, async ({ page }) => {
    await abrir(page, ancho, 'explorar')
    await expect(page.getByRole('heading', { name: 'Detrás de cada negocio' }).first()).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Tienda destacada' }).first()).toBeVisible()
    expect(await yDe(page, 'Detrás de cada negocio'), 'Detrás de cada negocio arriba de Tienda destacada')
      .toBeLessThan(await yDe(page, 'Tienda destacada'))
  })
}

test.describe('comparación visual con el prototipo', () => {
  test('Productos a 1440 (PCProductos)', async ({ page }) => {
    await abrir(page, 'pc', 'productos')
    await compararConReferencia(page, 'PCProductos-1440')
  })
  test('Productos a 390 (CelularProductos)', async ({ page }) => {
    await abrir(page, 'celular', 'productos')
    await compararConReferencia(page, 'CelularProductos-390')
  })
  test('Explorar a 1440 (PCExplorar)', async ({ page }) => {
    await abrir(page, 'pc', 'explorar')
    await compararConReferencia(page, 'PCExplorar-1440')
  })
  test('Explorar a 390 (CelularExplorar)', async ({ page }) => {
    await abrir(page, 'celular', 'explorar')
    await compararConReferencia(page, 'CelularExplorar-390')
  })
})
