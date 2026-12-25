import type { CategoriaConProductos } from '@/services/categoriaCatalogoService'
import { RUTA_CATEGORIAS, rutaCategoria } from '@/pages/buscar/rutasBuscar'
import { claveCategoria } from '@/utils/categoriaI18n'
import { parseCategoryFromSearchParams, parseMarcasFilterFromSearchParams, parseSearchFromSearchParams } from './catalogoFiltros'

type CategoriaConSlug = Pick<CategoriaConProductos, 'id' | 'slug'> & { nombreOriginal?: string }

/** Parámetros del listado viejo: no viajan al destino. El resto (utm_*, ref) sí. Misma lista en SpaController. */
const PARAMS_LISTADO = ['cat', 'categoria', 'page', 'sort', 'vista', 'search', 'q', 'marcaId', 'marcas', 'marcaNombre', 'ai']

/**
 * /productos solo muestra resultados de algo: una búsqueda, una marca, «según tus gustos» o el asistente abierto.
 * Sin eso sería el catálogo mezclado, que ya no existe.
 */
export function esConsultaDeCatalogo(params: URLSearchParams): boolean {
  return parseSearchFromSearchParams(params).trim() !== ''
    || parseMarcasFilterFromSearchParams(params).size > 0
    || params.get('ai') === '1'
    || params.get('sort') === 'para_vos'
}

/** Slug a partir de un enlace viejo: por id (`?cat=7`), slug o nombre (`?categoria=Ropa y Moda`). */
export function slugDeEnlaceViejo(valor: string, categorias: readonly CategoriaConSlug[]): string | null {
  const limpio = valor.trim()
  if (!limpio) return null
  const clave = claveCategoria(limpio)
  // El slug no cambia al renombrar la categoría: por eso también se compara el nombre original (no el traducido).
  return categorias.find((c) => String(c.id) === limpio || c.slug === clave
    || (c.nombreOriginal != null && claveCategoria(c.nombreOriginal) === clave))?.slug ?? null
}

/** A dónde manda /productos cuando no hay consulta: la página de la categoría pedida o la lista de categorías. */
export function destinoCatalogo(params: URLSearchParams, categorias: readonly CategoriaConSlug[]): string {
  const slug = slugDeEnlaceViejo(parseCategoryFromSearchParams(params), categorias)
  const resto = new URLSearchParams(params)
  for (const clave of PARAMS_LISTADO) resto.delete(clave)
  const query = resto.toString()
  return `${slug ? rutaCategoria(slug) : RUTA_CATEGORIAS}${query ? `?${query}` : ''}`
}
