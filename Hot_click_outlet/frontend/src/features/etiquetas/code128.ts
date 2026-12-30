/**
 * Código de barras Code 128 (juego B, ASCII 32–126) generado en el navegador, sin librerías ni red.
 * Cada patrón son 6 anchos alternados barra/espacio que suman 11 módulos; el de parada tiene 7 y suma 13.
 */
const PATRONES = [
  '212222', '222122', '222221', '121223', '121322', '131222', '122213', '122312', '132212', '221213',
  '221312', '231212', '112232', '122132', '122231', '113222', '123122', '123221', '223211', '221132',
  '221231', '213212', '223112', '312131', '311222', '321122', '321221', '312212', '322112', '322211',
  '212123', '212321', '232121', '111323', '131123', '131321', '112313', '132113', '132311', '211313',
  '231113', '231311', '112133', '112331', '132131', '113123', '113321', '133121', '313121', '211331',
  '231131', '213113', '213311', '213131', '311123', '311321', '331121', '312113', '312311', '332111',
  '314111', '221411', '431111', '111224', '111422', '121124', '121421', '141122', '141221', '112214',
  '112412', '122114', '122411', '142112', '142211', '241211', '221114', '413111', '241112', '134111',
  '111242', '121142', '121241', '114212', '124112', '124211', '411212', '421112', '421211', '212141',
  '214121', '412121', '111143', '111341', '131141', '114113', '114311', '411113', '411311', '113141',
  '114131', '311141', '411131', '211412', '211214', '211232',
] as const

const PATRON_PARADA = '2331112'
const INICIO_B = 104

export const PATRONES_CODE128 = PATRONES
export const PATRON_PARADA_CODE128 = PATRON_PARADA

/** Solo ASCII imprimible: el juego B no representa tildes ni controles. */
export function esCodigoValido(valor: string): boolean {
  return valor.length > 0 && valor.length <= 40 && /^[\x20-\x7e]+$/.test(valor)
}

/** Valores del símbolo (inicio B, datos, dígito de control) sin la parada. */
export function valoresCode128(valor: string): number[] {
  if (!esCodigoValido(valor)) throw new Error('Código no válido para Code 128')
  const datos = [...valor].map((c) => c.charCodeAt(0) - 32)
  const suma = datos.reduce((acc, v, i) => acc + v * (i + 1), INICIO_B)
  return [INICIO_B, ...datos, suma % 103]
}

/** Anchos alternados barra/espacio (en módulos), empezando por barra, con la parada incluida. */
export function anchosCode128(valor: string): number[] {
  const anchos: number[] = []
  for (const v of valoresCode128(valor)) for (const d of PATRONES[v]) anchos.push(Number(d))
  for (const d of PATRON_PARADA) anchos.push(Number(d))
  return anchos
}

export type RectBarra = { x: number; ancho: number }

/** Barras negras en módulos, con zona de silencio de 10 módulos a cada lado. Devuelve también el ancho total. */
export function barrasCode128(valor: string): { barras: RectBarra[]; modulos: number } {
  const silencio = 10
  const barras: RectBarra[] = []
  let x = silencio
  anchosCode128(valor).forEach((ancho, i) => {
    if (i % 2 === 0) barras.push({ x, ancho })
    x += ancho
  })
  return { barras, modulos: x + silencio }
}
