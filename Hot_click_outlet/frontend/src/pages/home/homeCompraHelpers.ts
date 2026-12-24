import type { Producto } from '@/types/producto'

/** Figma `9:218`: la fila de destacados del hero desktop muestra 4. */
export const MAX_DESTACADOS = 4
export const MAX_CATEGORIAS_HOME = 6
export const MAX_VISTOS = 4

export const CONSULTAS_ASISTENTE = [
  'home.compra.consulta1',
  'home.compra.consulta2',
  'home.compra.consulta3',
] as const

/** Figma `12:353`: chips cortos del hero móvil (la tarjeta desktop usa el texto completo). */
export const CHIPS_ASISTENTE = [
  'home.compra.consultaChip1',
  'home.compra.consultaChip2',
  'home.compra.consultaChip3',
] as const

export function conStock(productos: Producto[]): Producto[] {
  return productos.filter((p) => (p.stock ?? 0) > 0)
}

/** Destacados con stock; si faltan, se completa con otros productos para no dejar huecos. */
export function elegirDestacados(destacados: Producto[], catalogo: Producto[], max = MAX_DESTACADOS): Producto[] {
  const elegidos = conStock(destacados).slice(0, max)
  if (elegidos.length >= max) return elegidos
  const ids = new Set(elegidos.map((p) => p.id))
  const relleno = conStock(catalogo).filter((p) => !ids.has(p.id))
  return [...elegidos, ...relleno].slice(0, max)
}
