import { expect, type Locator, type Page, type TestInfo } from '@playwright/test'
import { TOLERANCIA_PX } from './especificacion'

/**
 * Medidas de fidelidad: columnas, ancho y alto de tarjeta, separación, elementos del encabezado, orden de bloques
 * y transiciones. Todo se lee del DOM ya pintado (getBoundingClientRect y getComputedStyle), sin tocar pantallas.
 */

export interface Caja { x: number; y: number; ancho: number; alto: number }

export interface MedidasCuadricula {
  /** Elementos visibles (alto y ancho mayores que 0). */
  total: number
  /** Elementos de la primera fila (misma `y` que el primero, ±2 px). */
  columnas: number
  anchos: number[]
  altos: number[]
  /** Hueco horizontal entre tarjetas de la primera fila. */
  separacionesX: number[]
  /** Hueco vertical entre la primera y la segunda fila (null si hay una sola fila). */
  separacionY: number | null
  /** El contenedor desplaza en horizontal (scrollWidth > clientWidth). */
  desplazaHorizontal: boolean
}

/** Cajas visibles de los elementos que coinciden con `selector`, en orden del documento. */
export async function cajas(page: Page, selector: string): Promise<Caja[]> {
  return page.locator(selector).evaluateAll((els) => els
    .map((e) => e.getBoundingClientRect())
    .filter((r) => r.width > 0 && r.height > 0)
    .map((r) => ({ x: Math.round(r.left * 10) / 10, y: Math.round(r.top * 10) / 10, ancho: Math.round(r.width * 10) / 10, alto: Math.round(r.height * 10) / 10 })))
}

/** Columnas, tamaños y separación de una cuadrícula o fila de tarjetas. */
export async function medirCuadricula(page: Page, selectorItems: string): Promise<MedidasCuadricula> {
  const lista = await cajas(page, selectorItems)
  if (lista.length === 0) {
    return { total: 0, columnas: 0, anchos: [], altos: [], separacionesX: [], separacionY: null, desplazaHorizontal: false }
  }
  const desplazaHorizontal = await page.locator(selectorItems).first().evaluate((e) => {
    const padre = e.parentElement
    return padre ? padre.scrollWidth > padre.clientWidth + 1 : false
  })
  const y0 = lista[0].y
  const fila1 = lista.filter((c) => Math.abs(c.y - y0) <= 2)
  const resto = lista.filter((c) => c.y > y0 + 2)
  const separacionesX = fila1.slice(1).map((c, i) => Math.round((c.x - (fila1[i].x + fila1[i].ancho)) * 10) / 10)
  const fondoFila1 = Math.max(...fila1.map((c) => c.y + c.alto))
  const separacionY = resto.length > 0 ? Math.round((Math.min(...resto.map((c) => c.y)) - fondoFila1) * 10) / 10 : null
  return {
    total: lista.length,
    columnas: fila1.length,
    anchos: lista.map((c) => c.ancho),
    altos: lista.map((c) => c.alto),
    separacionesX,
    separacionY,
    desplazaHorizontal,
  }
}

/** Todas las medidas iguales entre sí (±tolerancia). */
export function esParejo(valores: number[], tolerancia = 1): boolean {
  if (valores.length < 2) return true
  return Math.max(...valores) - Math.min(...valores) <= tolerancia
}

/**
 * Compara una medida con la del prototipo. Si la especificación no trae el número (`null`), solo deja una anotación
 * con el valor real para que la cuenta 1 lo compare con el prototipo.
 */
export function compararConPrototipo(testInfo: TestInfo, nombre: string, real: number, esperado: number | null) {
  if (esperado === null) {
    testInfo.annotations.push({ type: 'sin-valor-en-especificacion', description: `${nombre}: real ${real} px (el prototipo no da el número todavía)` })
    return
  }
  expect(Math.abs(real - esperado), `${nombre}: real ${real} px, prototipo ${esperado} px`).toBeLessThanOrEqual(TOLERANCIA_PX)
}

export interface ElementosEncabezado {
  logo: boolean
  buscador: boolean
  textos: string
  alto: number
}

/** Qué hay en el encabezado (el primer `header` visible, o el banner): logo, buscador, texto visible y alto. */
export async function elementosEncabezado(page: Page): Promise<ElementosEncabezado> {
  const header = page.locator('header').first()
  await expect(header).toBeVisible()
  const logo = await header.getByRole('link', { name: /HotClick/i }).first().isVisible().catch(() => false)
  const buscador = await header.locator('input[type="search"], input[role="searchbox"], input[role="combobox"], input[type="text"]')
    .filter({ visible: true }).count() > 0
  const textos = await header.evaluate((e) => (e as HTMLElement).innerText.replace(/\s+/g, ' ').trim())
  const alto = await header.evaluate((e) => Math.round(e.getBoundingClientRect().height))
  return { logo, buscador, textos, alto }
}

/** Textos visibles en toda la parte de arriba (encabezado + pestañas), para buscar barras que no deben estar. */
export async function textoSobre(page: Page, limiteY: number): Promise<string> {
  return page.evaluate((limite) => {
    const partes: string[] = []
    const recorrido = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
    for (let n = recorrido.nextNode(); n; n = recorrido.nextNode()) {
      const padre = n.parentElement
      const texto = n.textContent?.trim()
      if (!padre || !texto) continue
      const r = padre.getBoundingClientRect()
      const estilo = getComputedStyle(padre)
      if (r.height > 0 && r.top < limite && estilo.visibility !== 'hidden' && estilo.display !== 'none') partes.push(texto)
    }
    return partes.join(' ')
  }, limiteY)
}

/** `y` de cada bloque (en el orden pedido). Un bloque que no está devuelve null. */
export async function posicionesDeBloques(page: Page, selectores: Record<string, string>, orden: readonly string[]) {
  const resultado: { bloque: string; y: number | null }[] = []
  for (const bloque of orden) {
    const loc = page.locator(selectores[bloque]).first()
    const y = await loc.count() > 0 ? await loc.evaluate((e) => Math.round(e.getBoundingClientRect().top + window.scrollY)) : null
    resultado.push({ bloque, y })
  }
  return resultado
}

/** Exige que los bloques estén todos y en ese orden de arriba hacia abajo. */
export async function esperarOrdenDeBloques(page: Page, selectores: Record<string, string>, orden: readonly string[]) {
  const pos = await posicionesDeBloques(page, selectores, orden)
  const faltan = pos.filter((p) => p.y === null).map((p) => p.bloque)
  expect(faltan, `bloques que no están en la página: ${faltan.join(', ')}`).toEqual([])
  const ys = pos.map((p) => p.y as number)
  const ordenado = [...pos].sort((a, b) => (a.y as number) - (b.y as number)).map((p) => p.bloque)
  expect(ordenado, `orden real (por posición): ${ordenado.join(' → ')}; posiciones ${ys.join(', ')}`).toEqual([...orden])
}

export interface Transicion { propiedad: string; duracion: string; curva: string }

/** Transición CSS calculada de un elemento (para comparar duración y tipo de animación con el prototipo). */
export async function transicion(loc: Locator): Promise<Transicion> {
  return loc.evaluate((e) => {
    const s = getComputedStyle(e)
    return { propiedad: s.transitionProperty, duracion: s.transitionDuration, curva: s.transitionTimingFunction }
  })
}

/** Color del borde inferior (subrayado de la pestaña activa). */
export async function colorSubrayado(loc: Locator): Promise<string> {
  return loc.evaluate((e) => getComputedStyle(e).borderBottomColor)
}
