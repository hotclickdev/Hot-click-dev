import { rutaCategoria } from '@/components/comprador/header/useHeaderComprador'

/** Bloque «Tiendas» (buscador, colecciones, mapa y provincias) dentro de la pestaña Explorar. */
export const ANCLA_TIENDAS = 'tiendas'
export const RUTA_TODAS_LAS_TIENDAS = `/?vista=explorar#${ANCLA_TIENDAS}`

/** Destino de cada tarjeta de categoría: el catálogo ya filtrado por ella (`/categoria/:slug` aún no existe). */
export function rutaCategoriaInicio(id: number): string {
  return rutaCategoria(id)
}

/** `/ocasion/:slug` se construye en otra fase; mientras tanto abre el catálogo, que ignora el parámetro sin romperse. */
export function rutaOcasion(slug: string): string {
  return `/productos?ocasion=${encodeURIComponent(slug)}`
}
