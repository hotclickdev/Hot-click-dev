import { filtrarCatalogo, sortCatalogo, SORT_OPTIONS } from '@/pages/catalogo/catalogoFiltros'
import { filtrarExtras, hayFiltrosExtra, FILTROS_EXTRA_VACIOS, type FiltrosExtra } from '@/pages/catalogo/buscarExplorar'
import type { Producto } from '@/types/producto'

export type FiltrosCategoria = {
  priceMin: string
  priceMax: string
  soloConStock: boolean
  extras: FiltrosExtra
}

export const FILTROS_CATEGORIA_VACIOS: FiltrosCategoria = {
  priceMin: '', priceMax: '', soloConStock: false, extras: FILTROS_EXTRA_VACIOS,
}

/** «Según tus gustos» mezcla categorías: no aplica dentro de una. */
export const ORDENES_CATEGORIA = SORT_OPTIONS.filter((o) => o.value !== 'para_vos')

export function ordenDesdeUrl(params: URLSearchParams): string {
  const pedido = params.get('sort')
  return ORDENES_CATEGORIA.some((o) => o.value === pedido) ? pedido as string : 'default'
}

export function hayFiltrosCategoria(f: FiltrosCategoria): boolean {
  return f.priceMin !== '' || f.priceMax !== '' || f.soloConStock || hayFiltrosExtra(f.extras)
}

/** Filtra y ordena; en el orden por defecto los agotados van al final, sin esconderlos. */
export function productosVisibles(productos: readonly Producto[], filtros: FiltrosCategoria, orden: string): Producto[] {
  const lista = filtrarExtras(filtrarCatalogo({
    products: [...productos],
    search: '',
    categoryScope: null,
    marcasFilter: new Set(),
    filterStock: filtros.soloConStock ? 'ok' : '',
    filterCond: '',
    filterTalla: '',
    minPrice: filtros.priceMin === '' ? null : Number(filtros.priceMin),
    maxPrice: filtros.priceMax === '' ? null : Number(filtros.priceMax),
  }), filtros.extras)
  if (orden === 'default') return lista.sort((a, b) => Number(b.stock > 0) - Number(a.stock > 0))
  return sortCatalogo(lista, orden, null, () => 0)
}
