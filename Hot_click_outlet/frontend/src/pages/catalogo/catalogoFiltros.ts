import type { Producto } from '@/types/producto'
import { camposCoincidenConsulta } from './buscarExplorar'



export const PAGE_SIZE = 24



export type FiltroOption = { value: string; labelKey: string }



export const SORT_OPTIONS: FiltroOption[] = [

  { value: 'default',    labelKey: 'products.sortRelevance' },

  { value: 'para_vos',   labelKey: 'products.sortForYou' },

  { value: 'featured',   labelKey: 'products.featured' },

  { value: 'price_asc',  labelKey: 'products.sortPriceAsc' },

  { value: 'price_desc', labelKey: 'products.sortPriceDesc' },

  { value: 'name',       labelKey: 'products.nameAsc' },

]



export const STOCK_OPTIONS: FiltroOption[] = [

  { value: '',    labelKey: 'products.all' },

  { value: 'ok',  labelKey: 'products.inStock' },

  { value: 'low', labelKey: 'products.lowStockLabel' },

  { value: 'out', labelKey: 'products.outOfStock' },

]



type CategoryScopeInput = string | number | boolean | null | undefined



type FiltrarCatalogoArgs = {

  products: Producto[]


  search: string

  categoryScope: Set<string> | null

  marcasFilter: Set<string>

  filterStock: string

  filterCond: string

  filterTalla: string

  minPrice: number | null

  maxPrice: number | null

}



/**

 * IDs de la categoría seleccionada y todos sus descendientes (BFS).

 */

export function categoryScopeIds(

  category: CategoryScopeInput,

  categories: { id?: unknown; padreId?: unknown }[],

): Set<string> | null {

  if (!category) return null

  const ids = new Set([String(category)])

  const queue = [String(category)]

  while (queue.length > 0) {

    const pid = queue.shift()

    categories

      .filter(c => String(c.padreId ?? '') === pid)

      .forEach(c => { ids.add(String(c.id)); queue.push(String(c.id)) })

  }

  return ids

}



/** Texto sin tildes ni mayúsculas: "Sofá" y "sofa" coinciden (Figma `26:722`). */

export function normalizarBusqueda(texto: string): string {

  return texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim()

}



/** El producto coincide con la búsqueda por nombre o marca (inicio de palabra), o por tienda con 4+ letras; sin distinguir tildes. */

export function coincideBusqueda(p: Pick<Producto, 'nombre' | 'marcaNombre' | 'empresaNombre'>, search: string): boolean {

  if (!normalizarBusqueda(search)) return true

  return camposCoincidenConsulta([p.nombre, p.marcaNombre], search, [p.empresaNombre])

}



/**

 * Aplica los filtros del catálogo (sin ordenar).

 */

export function filtrarCatalogo({

  products, search, categoryScope,

  marcasFilter, filterStock, filterCond, filterTalla, minPrice, maxPrice,

}: FiltrarCatalogoArgs): Producto[] {

  return products

    .filter(p => coincideBusqueda(p, search))

    .filter(p => !categoryScope || categoryScope.has(String(p.categoriaId)))

    .filter(p => marcasFilter.size === 0 || marcasFilter.has(String(p.marcaId)))

    .filter(p => {

      if (filterStock === 'ok')  return p.stock > 0

      if (filterStock === 'low') return p.stock > 0 && p.stock <= 3

      if (filterStock === 'out') return p.stock === 0

      return true

    })

    .filter(p => !filterCond  || p.condicion === filterCond)

    .filter(p => !filterTalla || p.talla    === filterTalla)

    .filter(p => (minPrice === null || p.precio >= minPrice) && (maxPrice === null || p.precio <= maxPrice))

}



/**

 * Ordena la lista filtrada. `affinityOf` se inyecta para no acoplar gustos aquí.

 */

export function sortCatalogo(

  lista: Producto[],

  sort: string,

  gustosScores: Map<string, number> | null,

  affinityOf: (producto: Producto, scores: Map<string, number>) => number,

): Producto[] {

  return lista.sort((a, b) => {

    if (sort === 'para_vos' && gustosScores)

      return affinityOf(b, gustosScores) - affinityOf(a, gustosScores)

    if (sort === 'featured')   return (b.destacado ? 1 : 0) - (a.destacado ? 1 : 0)

    if (sort === 'price_asc')  return a.precio - b.precio

    if (sort === 'price_desc') return b.precio - a.precio

    if (sort === 'name')       return a.nombre?.localeCompare(b.nombre)

    return 0

  })

}



/** `cat` es el param canónico; `categoria` queda como alias del menú / chips viejos. */
export function parseCategoryFromSearchParams(searchParams: URLSearchParams): string {
  return searchParams.get('cat') ?? searchParams.get('categoria') ?? ''
}

/** `?page=` es 1-based (lo que ve el usuario); devuelve el índice 0-based. Inválido o < 1 → 0. */
export function parsePageFromSearchParams(searchParams: URLSearchParams): number {
  const p = Number.parseInt(searchParams.get('page') ?? '1', 10)
  return Number.isNaN(p) || p < 1 ? 0 : p - 1
}

/** Tope o piso de precio de la URL, en colones enteros. Cualquier otra cosa → sin filtro. */
export function parsePrecioFromSearchParams(searchParams: URLSearchParams, clave: 'precioMin' | 'precioMax'): string {
  const valor = searchParams.get(clave) ?? ''
  return /^\d{1,9}$/.test(valor) ? valor : ''
}

/** Índice de página dentro de [0, totalPaginas - 1]. */
export function paginaEnRango(page: number, totalPaginas: number): number {
  return Math.min(Math.max(0, page), Math.max(0, totalPaginas - 1))
}

/** `search` es el param canónico; `q` queda como alias, salvo con `?ai=1`, donde `q` es la pregunta para el chat. */
export function parseSearchFromSearchParams(searchParams: URLSearchParams): string {
  const search = searchParams.get('search')
  if (search !== null) return search
  if (searchParams.get('ai') === '1') return ''
  return searchParams.get('q') ?? ''
}

/** Filtros que, al cambiar, devuelven la grilla a la página 1. Los que viven en la URL van aparte. */
export type FiltrosPaginados = {
  search: string
  category: string
  marcas: string
  resto: string
}

/** Las dos URLs son iguales salvo `page`: cambiar de página merece una entrada en el historial. */
export function soloCambiaPagina(actual: URLSearchParams, siguiente: URLSearchParams): boolean {
  const sinPagina = (p: URLSearchParams) => {
    const copia = new URLSearchParams(p)
    copia.delete('page')
    copia.sort()
    return copia.toString()
  }
  return actual.get('page') !== siguiente.get('page') && sinPagina(actual) === sinPagina(siguiente)
}

/** Clave estable de un set de marcas (el orden no importa). */
export function claveMarcas(marcas: Set<string>): string {
  return [...marcas].sort((a, b) => a.localeCompare(b)).join(',')
}

/**
 * ¿Hay que volver a la página 1? Sí cuando el usuario cambia un filtro. No cuando el cambio
 * llegó desde la URL (enlace o atrás/adelante), porque esa URL ya trae su propia `page`.
 */
export function debeReiniciarPagina(
  prev: FiltrosPaginados,
  next: FiltrosPaginados,
  url: Omit<FiltrosPaginados, 'resto'>,
): boolean {
  const cambioUrl = prev.search !== next.search || prev.category !== next.category || prev.marcas !== next.marcas
  if (prev.resto !== next.resto) return true
  if (!cambioUrl) return false
  const vinoDeLaUrl = next.search === url.search && next.category === url.category && next.marcas === url.marcas
  return !vinoDeLaUrl
}



export function parseMarcasFilterFromSearchParams(searchParams: URLSearchParams): Set<string> {

  const raw = searchParams.get('marcas') ?? searchParams.get('marcaId') ?? ''

  return new Set(raw ? raw.split(',').filter(Boolean) : [])

}



export function catalogoSearchParamsFromState({

  search, category, marcasFilter, page, sort,

}: {

  search: string

  category: string

  marcasFilter: Set<string>

  page: number

  sort: string

}): Record<string, string> {

  const params: Record<string, string> = {}

  if (search) params.search = search

  if (category) params.cat = category

  if (marcasFilter.size) params.marcas = [...marcasFilter].join(',')

  if (page > 0) params.page = String(page + 1)

  if (sort && sort !== 'default') params.sort = sort

  return params

}

