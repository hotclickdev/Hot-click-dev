import type { CatalogMarca } from '@/pages/catalogo/catalogoTipos'
import type { Producto } from '@/types/producto'

/** Ruta de la página de una marca (solo existe con `VITE_FF_ENCONTRAR_V3`). */
export function rutaMarca(id: number | string): string {
  return `/marca/${encodeURIComponent(String(id))}`
}

/** La marca con ese id entre las públicas; `null` si no está (la API solo devuelve las activas). */
export function marcaPorId(marcas: readonly CatalogMarca[], id: string): CatalogMarca | null {
  return marcas.find((m) => String(m.id) === id) ?? null
}

/** Letras para el círculo cuando la marca no tiene logo: hasta dos iniciales. */
export function inicialesMarca(nombre: string): string {
  return nombre.trim().split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0]?.toUpperCase() ?? '').join('')
}

export type TiendaDeMarca = { slug: string; nombre: string; productos: number }

/** Tiendas donde se vende la marca, con cuántos de sus productos tiene cada una (más productos primero). */
export function tiendasDeMarca(productos: readonly Producto[]): TiendaDeMarca[] {
  const mapa = new Map<string, TiendaDeMarca>()
  for (const p of productos) {
    const slug = p.empresaSlug?.trim()
    const nombre = p.empresaNombre?.trim()
    if (!slug || !nombre) continue
    const previa = mapa.get(slug)
    if (previa) previa.productos += 1
    else mapa.set(slug, { slug, nombre, productos: 1 })
  }
  return [...mapa.values()].sort((a, b) => b.productos - a.productos || a.nombre.localeCompare(b.nombre))
}

/** Id numérico en su forma canónica (`0012` → `12`); `null` si no es un entero positivo seguro. */
export function idMarcaCanonico(id: string): string | null {
  if (!/^\d+$/.test(id)) return null
  const n = Number(id)
  return Number.isSafeInteger(n) && n > 0 ? String(n) : null
}
