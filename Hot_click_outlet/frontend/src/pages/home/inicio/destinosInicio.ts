import { rutaCategoria } from '@/components/comprador/header/useHeaderComprador'

/** Bloque «Tiendas» (buscador, colecciones, mapa y provincias) dentro de la pestaña Explorar. */
export const ANCLA_TIENDAS = 'tiendas'
export const RUTA_TODAS_LAS_TIENDAS = `/?vista=explorar#${ANCLA_TIENDAS}`

/** Destino de cada tarjeta de categoría: su página propia `/categoria/:slug`. */
export function rutaCategoriaInicio(slug: string): string {
  return rutaCategoria(slug)
}

/** `/ocasion/:slug` se construye en otra fase; mientras tanto abre el catálogo, que ignora el parámetro sin romperse. */
export function rutaOcasion(slug: string): string {
  return `/productos?ocasion=${encodeURIComponent(slug)}`
}
