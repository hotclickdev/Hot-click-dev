import { RUTA_CATEGORIAS } from '@/components/comprador/header/useHeaderComprador'

/** Bloque «Tiendas» (buscador, colecciones, mapa y provincias) dentro de la pestaña Explorar. */
export const ANCLA_TIENDAS = 'tiendas'
export const RUTA_TODAS_LAS_TIENDAS = `/?vista=explorar#${ANCLA_TIENDAS}`

/**
 * Destino de cada tarjeta de categoría. `/categoria/:slug` todavía no existe en master: mientras tanto va a
 * `/categorias` (decisión del dueño, 23 dic 2026). Al llegar esa página se cambia solo acá.
 */
export function rutaCategoriaInicio(): string {
  return RUTA_CATEGORIAS
}

/** `/ocasion/:slug` se construye en otra fase; mientras tanto abre el catálogo, que ignora el parámetro sin romperse. */
export function rutaOcasion(slug: string): string {
  return `/productos?ocasion=${encodeURIComponent(slug)}`
}
