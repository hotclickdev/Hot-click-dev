import type { NegocioPublico } from '@/services/negocioService'
import type { Producto } from '@/types/producto'
import { fotoProducto } from '@/components/comprador/productCardHelpers'

export const MAX_NEGOCIOS_INICIO = 6

const DIA_MS = 86_400_000
/** Costa Rica es UTC-6 todo el año: la rotación cambia a medianoche de acá. */
const DESFASE_CR_MS = 6 * 3_600_000

export function diaCostaRica(ahoraMs: number): number {
  return Math.floor((ahoraMs - DESFASE_CR_MS) / DIA_MS)
}

/**
 * ÚNICO lugar que decide qué negocios salen en el inicio y en qué orden.
 * Hoy rotan: cada día arranca más adelante en la lista, primero los que tienen productos. Cuando el admin los elija,
 * se cambia solo esta función (p. ej. por el orden que mande el backend).
 */
export function elegirNegociosInicio(negocios: NegocioPublico[], dia: number, max = MAX_NEGOCIOS_INICIO): NegocioPublico[] {
  const unicos = [...new Map(negocios.filter((n) => n.slug && n.nombre?.trim()).map((n) => [n.slug, n])).values()]
  const conProductos = unicos.filter((n) => n.productos > 0)
  const vacios = unicos.filter((n) => !(n.productos > 0))
  const total = conProductos.length
  const inicio = total > max ? (((dia * max) % total) + total) % total : 0
  return [...conProductos.slice(inicio), ...conProductos.slice(0, inicio), ...vacios].slice(0, max)
}

/** Foto de portada de cada negocio: la del primer producto suyo que tenga foto. */
export function fotosPorNegocio(catalogo: Producto[]): Map<string, string> {
  const fotos = new Map<string, string>()
  for (const p of catalogo) {
    const foto = fotoProducto(p)
    if (p.empresaSlug && foto && !fotos.has(p.empresaSlug)) fotos.set(p.empresaSlug, foto)
  }
  return fotos
}
