export const RUTA_BUSCAR_FOTO = '/buscar/foto'
export const RUTA_CATEGORIAS = '/categorias'

/** Página propia de una categoría. */
export function rutaCategoria(slug: string): string {
  return `/categoria/${encodeURIComponent(slug)}`
}

/** Punto de venta del marketplace para el asistente y la búsqueda por imagen. */
export const SLUG_MARKETPLACE = 'hotclick'
