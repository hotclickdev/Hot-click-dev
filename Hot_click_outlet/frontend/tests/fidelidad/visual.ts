import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { expect, test, type Locator, type Page } from '@playwright/test'

const DIR = path.dirname(fileURLToPath(import.meta.url))
export const DIR_REFERENCIAS = path.join(DIR, 'referencias')

/**
 * Las pruebas de fidelidad solo corren con su configuración (proyectos `v2` y `viejo`). Con la general (por ejemplo
 * el check E5 de CI) se saltan: las `v2` quedan en rojo a propósito hasta que el diseño sea fiel y no deben trabar PR.
 */
export function soloConConfigFidelidad() {
  test.beforeEach(() => {
    test.skip(!['v2', 'viejo'].includes(test.info().project.name),
      'Verificador de fidelidad: correr con -c tests/fidelidad/playwright.fidelidad.config.ts (no forma parte de la suite general).')
  })
}

/** Umbrales de la comparación visual: estrictos en estructura, con fotos y datos enmascarados. */
export const UMBRAL_VISUAL = { maxDiffPixelRatio: 0.02, threshold: 0.2 }

/** La portada vieja se compara consigo misma: casi sin tolerancia (un aviso o un bloque que se mueve ya falla). */
export const UMBRAL_SIN_CAMBIOS = { maxDiffPixelRatio: 0.001, threshold: 0.1 }

/** Lo que cambia con los datos: fotos, nombres y precios de productos, tiendas. Se tapa en la captura. */
export function mascarasDeDatos(page: Page): Locator[] {
  return [
    page.locator('img, picture, video'),
    page.locator('a[href^="/productos/"]'),
    page.locator('a[href^="/tienda/"]'),
    page.getByText(/₡\s?[\d.,]+/),
  ]
}

/**
 * Compara la pantalla (o un bloque) con `referencias/<nombre>.png`.
 * - Si la imagen no está todavía (la cuenta 1 las agrega), la prueba se salta con el motivo.
 * - Si se corre con la configuración general (las referencias se buscarían en otra carpeta), también se salta.
 */
export async function compararConReferencia(
  page: Page,
  nombre: string,
  opciones: { bloque?: Locator; mascaras?: Locator[]; umbral?: { maxDiffPixelRatio: number; threshold: number } } = {},
) {
  const archivo = `${nombre}.png`
  const referencia = path.join(DIR_REFERENCIAS, archivo)
  const info = test.info()
  test.skip(path.resolve(info.snapshotPath(archivo)) !== path.resolve(referencia),
    'Prueba visual: correr con -c tests/fidelidad/playwright.fidelidad.config.ts (lee las referencias de tests/fidelidad/referencias/).')
  // Solo las capturas de la portada vieja (viejo-*) se pueden grabar desde la app, con --update-snapshots=missing.
  // Las del prototipo nunca: salen del lienzo del prototipo.
  const grabarViejo = nombre.startsWith('viejo-') && info.config.updateSnapshots !== 'none'
  test.skip(!grabarViejo && !fs.existsSync(referencia),
    `Prueba visual saltada: falta la referencia del prototipo tests/fidelidad/referencias/${archivo} (la agrega la cuenta 1; ver referencias/LEEME.md).`)
  const mask = opciones.mascaras ?? mascarasDeDatos(page)
  const comunes = { ...(opciones.umbral ?? UMBRAL_VISUAL), mask, animations: 'disabled' as const, caret: 'hide' as const }
  if (opciones.bloque) await expect(opciones.bloque).toHaveScreenshot(archivo, comunes)
  else await expect(page).toHaveScreenshot(archivo, comunes)
}
