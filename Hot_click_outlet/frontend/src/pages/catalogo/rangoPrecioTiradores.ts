/**
 * Lógica pura de los dos tiradores del rango de precio (`RangoPrecio`): posiciones dibujadas,
 * qué tirador queda arriba y a cuánto se mueve el campo al arrastrar.
 */

/** Texto escrito en un campo de precio: número, o null si está vacío, no es número o es negativo (se dibuja como vacío). */
export function numeroDeCampo(texto: string): number | null {
  const numero = Number(texto)
  if (texto.trim() === '' || Number.isNaN(numero) || numero < 0) return null
  return numero
}

export type PosicionesRango = {
  minimo: number
  maximo: number
  /** Posición del tirador mínimo, en % de la barra. */
  izquierda: number
  /** Ancho del tramo azul, en % de la barra. */
  ancho: number
}

/** Posiciones dibujadas: los campos se leen tal cual, sin redondear al salto; texto inválido o negativo cuenta como vacío. */
export function posicionesRango(priceMin: string, priceMax: string, tope: number): PosicionesRango {
  if (tope <= 0) return { minimo: 0, maximo: 0, izquierda: 0, ancho: 0 }
  const minimo = Math.min(numeroDeCampo(priceMin) ?? 0, tope)
  const maximo = Math.min(numeroDeCampo(priceMax) ?? tope, tope)
  return {
    minimo,
    maximo,
    izquierda: (minimo / tope) * 100,
    ancho: Math.max(0, ((maximo - minimo) / tope) * 100),
  }
}

/** El mínimo queda arriba cuando los dos tiradores coinciden en la mitad derecha: si no, ya no se puede volver a bajar el mínimo. */
export function minimoVaArriba(minimo: number, maximo: number, tope: number): boolean {
  if (tope <= 0) return false
  return minimo === maximo && (minimo / tope) * 100 > 50
}

/** Valor del mínimo al arrastrar: con campos cruzados (mínimo mayor que máximo) se mueve solo el tirador tocado, sin corregir el otro. */
export function valorArrastreMinimo(valor: number, minimo: number, maximo: number): number {
  return minimo > maximo ? valor : Math.min(valor, maximo)
}

/** Valor del máximo al arrastrar: con campos cruzados se mueve solo el tirador tocado, sin corregir el otro. */
export function valorArrastreMaximo(valor: number, minimo: number, maximo: number): number {
  return minimo > maximo ? valor : Math.max(valor, minimo)
}
