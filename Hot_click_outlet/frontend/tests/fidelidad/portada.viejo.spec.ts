import { expect, test, type Page } from '@playwright/test'
import { ALTOS, ANCHOS, PORTADA_VIEJA, SELECTORES_V2, SELECTORES_VIEJA, type Ancho } from './especificacion'
import { esperarPantallaQuieta, simularApi } from './datosFidelidad'
import { esParejo, esperarOrdenDeBloques, medirCuadricula } from './medidas'
import { UMBRAL_SIN_CAMBIOS, compararConReferencia, soloConConfigFidelidad } from './visual'

soloConConfigFidelidad()

/**
 * Con VITE_FF_NAVEGACION_V2 apagada la portada vieja NO cambia: sus medidas quedan fijadas (PORTADA_VIEJA,
 * medidas en master el 2026-12-13). Si una falla, un PR del diseño nuevo tocó la portada vieja.
 */

async function abrir(page: Page, ancho: Ancho) {
  await page.setViewportSize({ width: ANCHOS[ancho], height: ALTOS[ancho] })
  await simularApi(page)
  await page.goto('/')
  await esperarPantallaQuieta(page)
  test.skip(await page.locator(SELECTORES_V2.pestanas).count() > 0,
    'Este servidor tiene la navegación nueva encendida: correr con -c tests/fidelidad/playwright.fidelidad.config.ts (proyecto viejo).')
}

for (const ancho of ['celular', 'pc'] as const) {
  test.describe(`portada vieja a ${ANCHOS[ancho]} px`, () => {
    test('sin pestañas ni bloques del diseño nuevo', async ({ page }) => {
      await abrir(page, ancho)
      await expect(page.locator(SELECTORES_V2.pestanas)).toHaveCount(0)
      for (const sel of Object.values(SELECTORES_V2.bloques)) await expect(page.locator(sel)).toHaveCount(0)
      await expect(page.locator(SELECTORES_VIEJA.hero)).toBeVisible()
    })

    test('orden de bloques fijado', async ({ page }) => {
      await abrir(page, ancho)
      await esperarOrdenDeBloques(page, SELECTORES_VIEJA.bloques, PORTADA_VIEJA[ancho].ordenBloques)
    })

    for (const bloque of ['destacados', 'categorias', 'nuevos'] as const) {
      test(`${bloque}: columnas y ancho de tarjeta fijados`, async ({ page }) => {
        await abrir(page, ancho)
        const m = await medirCuadricula(page, SELECTORES_VIEJA[bloque])
        test.info().annotations.push({ type: 'medida', description: `${bloque}: ${JSON.stringify(m)}` })
        const fijado = PORTADA_VIEJA[ancho][bloque]
        expect(m.total, `${bloque} tiene tarjetas`).toBeGreaterThan(0)
        if ('columnas' in fijado) expect(m.columnas, `${bloque}: columnas`).toBe(fijado.columnas)
        if ('desplazaHorizontal' in fijado) expect(m.desplazaHorizontal, `${bloque}: fila con desplazamiento horizontal`).toBe(fijado.desplazaHorizontal)
        expect(esParejo(m.anchos), `${bloque}: anchos parejos ${m.anchos.join(', ')}`).toBe(true)
        expect(Math.abs(m.anchos[0] - fijado.anchoTarjeta), `${bloque}: ancho de tarjeta ${m.anchos[0]} px (fijado ${fijado.anchoTarjeta})`).toBeLessThanOrEqual(1)
      })
    }

    test('captura de la portada vieja sin cambios', async ({ page }) => {
      await abrir(page, ancho)
      await compararConReferencia(page, `viejo-portada-${ANCHOS[ancho]}`, { umbral: UMBRAL_SIN_CAMBIOS })
    })
  })
}
