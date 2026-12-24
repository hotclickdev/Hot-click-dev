import { expect, test, type Page } from '@playwright/test'
import { ALTOS, ANCHOS, ESPEC_MARCAS, SELECTORES_V2, type Ancho } from './especificacion'
import { esperarPantallaQuieta, simularApi } from './datosFidelidad'
import {
  colorSubrayado, compararConPrototipo, elementosEncabezado, esParejo, esperarOrdenDeBloques, medirCuadricula, textoSobre,
} from './medidas'
import { compararConReferencia, soloConConfigFidelidad } from './visual'

soloConConfigFidelidad()

/**
 * Fidelidad de la pestaña Marcas (bandera VITE_FF_NAVEGACION_V2 encendida) contra DISENO_MIXTO4/ESPECIFICACION.md.
 * Estas pruebas quedan en rojo mientras la pantalla no siga el prototipo: ese es su trabajo.
 */

async function abrir(page: Page, ancho: Ancho, ruta = '/') {
  await page.setViewportSize({ width: ANCHOS[ancho], height: ALTOS[ancho] })
  await simularApi(page)
  await page.goto(ruta)
  await esperarPantallaQuieta(page)
  test.skip(await page.locator(SELECTORES_V2.pestanas).count() === 0,
    'Este servidor tiene la navegación nueva apagada: correr con -c tests/fidelidad/playwright.fidelidad.config.ts (proyecto v2).')
}

for (const ancho of ['celular', 'pc'] as const) {
  test.describe(`Marcas a ${ANCHOS[ancho]} px`, () => {
    test('encabezado: solo lo del prototipo y las 3 pestañas', async ({ page }) => {
      await abrir(page, ancho)
      const enc = await elementosEncabezado(page)
      test.info().annotations.push({ type: 'medida', description: `alto del encabezado: ${enc.alto} px` })
      expect(enc.logo, 'logo HotClick en el encabezado').toBe(true)
      expect(enc.buscador, 'buscador en el encabezado').toBe(ESPEC_MARCAS.encabezado[ancho].conBuscador)
      for (const texto of ESPEC_MARCAS.encabezado[ancho].textosVisibles) expect(enc.textos).toMatch(texto)

      // Nada de categorías ni planes desde arriba hasta el final de las pestañas.
      const pestanas = page.locator(SELECTORES_V2.pestanas)
      const finPestanas = await pestanas.evaluate((e) => e.getBoundingClientRect().bottom)
      const arriba = await textoSobre(page, finPestanas)
      for (const prohibido of ESPEC_MARCAS.encabezado.textosProhibidos) {
        expect(arriba, `no debe verse ${prohibido} en el encabezado`).not.toMatch(prohibido)
      }

      const enlaces = pestanas.getByRole('link')
      await expect(enlaces).toHaveText([...ESPEC_MARCAS.pestanas])
      const activa = pestanas.locator('[aria-current="page"]')
      await expect(activa).toHaveText('Marcas')
      expect(await colorSubrayado(activa), 'la pestaña activa va subrayada en Rojo 600').toBe(ESPEC_MARCAS.colorSubrayadoActiva)
    })

    test('título Tiendas con su subtítulo', async ({ page }) => {
      await abrir(page, ancho, ESPEC_MARCAS.rutaTiendas)
      await expect(page.locator(SELECTORES_V2.titulo)).toHaveText(ESPEC_MARCAS.titulo)
      await expect(page.getByText(ESPEC_MARCAS.subtitulo).first()).toBeVisible()
    })

    test('orden de bloques: Colecciones, mapa, provincias', async ({ page }) => {
      await abrir(page, ancho, ESPEC_MARCAS.rutaTiendas)
      await esperarOrdenDeBloques(page, SELECTORES_V2.bloques, ESPEC_MARCAS.ordenBloques)
    })

    test('Colecciones: columnas, tarjetas parejas y separación', async ({ page }) => {
      await abrir(page, ancho, ESPEC_MARCAS.rutaTiendas)
      const m = await medirCuadricula(page, SELECTORES_V2.tarjetaColeccion)
      test.info().annotations.push({ type: 'medida', description: JSON.stringify(m) })
      expect(m.total, 'hay tarjetas de colección').toBeGreaterThan(0)
      expect(m.columnas, 'columnas de la cuadrícula').toBe(ESPEC_MARCAS.colecciones.columnas[ancho])
      expect(esParejo(m.anchos), `anchos parejos: ${m.anchos.join(', ')}`).toBe(true)
      expect(esParejo(m.separacionesX), `separación horizontal pareja: ${m.separacionesX.join(', ')}`).toBe(true)
      const tarjeta = ESPEC_MARCAS.colecciones.tarjeta
      compararConPrototipo(test.info(), 'ancho de tarjeta', m.anchos[0], tarjeta.ancho[ancho])
      compararConPrototipo(test.info(), 'alto de tarjeta', Math.max(...m.altos.slice(0, m.columnas)), tarjeta.alto[ancho])
      if (m.separacionesX.length > 0) compararConPrototipo(test.info(), 'separación', m.separacionesX[0], tarjeta.separacion[ancho])
    })

    test('Colecciones: cada tarjeta trae collage, nombre, 3 mini productos y Ver N tiendas', async ({ page }) => {
      await abrir(page, ancho, ESPEC_MARCAS.rutaTiendas)
      const tarjetas = page.locator(SELECTORES_V2.tarjetaColeccion)
      await expect(tarjetas.first()).toBeVisible()
      const total = await tarjetas.count()
      for (let i = 0; i < total; i++) {
        const t = tarjetas.nth(i)
        const nombre = (await t.getByRole('heading').first().innerText()).trim()
        expect(ESPEC_MARCAS.colecciones.nombres.some((n) => (typeof n === 'string' ? n === nombre : n.test(nombre))), `nombre de colección del prototipo: ${nombre}`).toBe(true)
        // Collage: una foto grande y dos pequeñas (la primera más ancha que las otras).
        const fotos = await t.locator('img').evaluateAll((els) => els.map((e) => e.getBoundingClientRect().width))
        const collage = fotos.slice(0, ESPEC_MARCAS.colecciones.fotosCollage)
        expect(collage.length, `${nombre}: fotos del collage`).toBe(ESPEC_MARCAS.colecciones.fotosCollage)
        expect(collage[0], `${nombre}: la primera foto del collage es la grande`).toBeGreaterThan(Math.max(...collage.slice(1)))
        await expect(t.locator('a[href^="/productos/"]'), `${nombre}: mini productos`).toHaveCount(ESPEC_MARCAS.colecciones.miniProductos)
        await expect(t.getByRole('button', { name: /Ver \d+ tiendas?/ })).toBeVisible()
      }
    })
  })
}

test.describe('Marcas: comparación visual con el prototipo', () => {
  test('pantalla completa a 1440 (MixPC4Orden)', async ({ page }) => {
    await abrir(page, 'pc')
    await compararConReferencia(page, 'MixPC4Orden-1440')
  })
  test('pantalla completa a 390 (MixCel4Orden)', async ({ page }) => {
    await abrir(page, 'celular')
    await compararConReferencia(page, 'MixCel4Orden-390')
  })
  test('mapa y provincias a 1440 (MarcasPCMapaV2)', async ({ page }) => {
    await abrir(page, 'pc', ESPEC_MARCAS.rutaTiendas)
    const mapa = page.locator(SELECTORES_V2.bloques.mapa)
    await expect(mapa).toBeVisible()
    await compararConReferencia(page, 'MarcasPCMapaV2-1440', { bloque: mapa })
  })
})
