import type { Producto } from '@/types/producto'
import { MAX_OCASIONES_PRODUCTO, type Ocasion, type OcasionProducto } from '@/services/ocasionService'

export const RUTA_OCASION = '/ocasion'
export const rutaOcasion = (slug: string): string => `${RUTA_OCASION}/${encodeURIComponent(slug)}`

/** Nombre de la ocasión en el idioma activo (es, en, pt); cae a español y, si falta, al slug. */
export function nombreOcasion(o: Pick<Ocasion, 'slug' | 'nombreEs' | 'nombreEn' | 'nombrePt'>, idioma: string): string {
  const base = idioma.split('-')[0]
  const elegido = base === 'en' ? o.nombreEn : base === 'pt' ? o.nombrePt : o.nombreEs
  return elegido.trim() || o.nombreEs.trim() || o.slug
}

/**
 * Adapta el producto de vitrina de la ocasión a la tarjeta del catálogo. `precio` del servidor ya es el que se
 * cobra: con oferta vigente llega `precioAnterior` (lista) y la tarjeta tacha la lista y muestra el cobrado.
 */
export function productoParaTarjeta(p: OcasionProducto): Producto {
  const conOferta = !p.aCotizar && p.precioAnterior != null && p.precio != null && p.precioAnterior > p.precio
  return {
    id: p.id,
    nombre: p.nombre,
    precio: (conOferta ? p.precioAnterior : p.precio) ?? 0,
    precioOferta: conOferta ? p.precio : null,
    imagenUrl: p.imagenUrl ?? undefined,
    empresaNombre: p.negocioNombre,
    ...(p.aCotizar ? { esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' } : {}),
  } as unknown as Producto
}

/** Alterna una ocasión respetando el tope; devuelve la misma lista si ya hay 3 y se quiere sumar otra. */
export function alternarOcasion(actuales: readonly string[], slug: string): string[] {
  if (actuales.includes(slug)) return actuales.filter((s) => s !== slug)
  if (actuales.length >= MAX_OCASIONES_PRODUCTO) return [...actuales]
  return [...actuales, slug]
}

export const mismasOcasiones = (a: readonly string[], b: readonly string[]): boolean =>
  a.length === b.length && [...a].sort((x, y) => x.localeCompare(y)).join('|') === [...b].sort((x, y) => x.localeCompare(y)).join('|')

/** Id de producto válido (entero positivo) escrito por el administrador; `null` si no lo es. */
export function idProductoValido(entrada: string): number | null {
  const limpio = entrada.trim()
  if (!/^\d{1,12}$/.test(limpio)) return null
  const n = Number(limpio)
  return Number.isSafeInteger(n) && n > 0 ? n : null
}
