import { useState, useEffect, useCallback, useRef } from 'react'
import type { SetURLSearchParams } from 'react-router-dom'
import { hasGustos } from '@/utils/gustos'
import { useGustosPerfil } from '@/hooks/useGustosPerfil'
import {
  parsePageFromSearchParams,
  parseSearchFromSearchParams,
  parseCategoryFromSearchParams,
  parseMarcasFilterFromSearchParams,
  catalogoSearchParamsFromState,
  claveMarcas,
  debeReiniciarPagina,
  soloCambiaPagina,
  type FiltrosPaginados,
} from './catalogoFiltros'

function mismosIds(actual: Set<string>, siguiente: Set<string>): boolean {
  if (actual.size !== siguiente.size) return false
  for (const id of actual) {
    if (!siguiente.has(id)) return false
  }
  return true
}

/**
 * Estado de filtros del catálogo y sync URL ↔ filtros.
 * La página visible vive en `?page=` (1-based): "Siguiente" cambia la URL y `/productos?page=2` abre la página 2.
 */
export function useCatalogoFiltros(searchParams: URLSearchParams, setSearchParams: SetURLSearchParams) {
  const [page, setPage] = useState(() => parsePageFromSearchParams(searchParams))
  const [search, setSearch] = useState(() => parseSearchFromSearchParams(searchParams))
  const [category, setCategory] = useState(() => parseCategoryFromSearchParams(searchParams))
  const [marcasFilter, setMarcasFilter] = useState(() => parseMarcasFilterFromSearchParams(searchParams))
  const [sort, setSort] = useState(
    () => searchParams.get('sort') ?? localStorage.getItem('hc-products-sort') ?? 'default',
  )
  const { perfil: gustosPerfilHook, loading: gustosLoading } = useGustosPerfil(sort === 'para_vos')
  const gustosPerfil = sort === 'para_vos' ? gustosPerfilHook : null
  const gustosScores = gustosPerfil?.scores ?? null
  const tieneGustos = sort === 'para_vos' && !gustosLoading && hasGustos(gustosPerfil ?? undefined)
  const [filterStock, setFilterStock] = useState('ok')
  const [filterCond, setFilterCond] = useState('')
  const [filterTalla, setFilterTalla] = useState('')
  const [priceMin, setPriceMin] = useState('')
  const [priceMax, setPriceMax] = useState('')
  const query = searchParams.toString()
  const queryRef = useRef(query)
  // react-router cambia la identidad de setSearchParams con cada navegación. Si el efecto que escribe la URL
  // dependiera de ella, correría con la URL nueva y el estado viejo (un clic en otra categoría del header) y
  // reescribiría la categoría anterior. Se lee por ref: el efecto solo corre cuando cambian los filtros.
  const setSearchParamsRef = useRef(setSearchParams)

  // Un filtro nuevo vuelve a la página 1. Se ajusta en el render (no en un efecto) para que la URL
  // se escriba una sola vez, sin dejar una entrada de historial intermedia con la página vieja.
  const filtrosActuales: FiltrosPaginados = {
    search,
    category,
    marcas: claveMarcas(marcasFilter),
    resto: [sort, filterStock, filterCond, filterTalla, priceMin, priceMax].join('|'),
  }
  const [filtrosPrevios, setFiltrosPrevios] = useState(filtrosActuales)
  if (
    filtrosPrevios.search !== filtrosActuales.search || filtrosPrevios.category !== filtrosActuales.category
    || filtrosPrevios.marcas !== filtrosActuales.marcas || filtrosPrevios.resto !== filtrosActuales.resto
  ) {
    setFiltrosPrevios(filtrosActuales)
    const url = {
      search: parseSearchFromSearchParams(searchParams),
      category: parseCategoryFromSearchParams(searchParams),
      marcas: claveMarcas(parseMarcasFilterFromSearchParams(searchParams)),
    }
    if (page !== 0 && debeReiniciarPagina(filtrosPrevios, filtrosActuales, url)) setPage(0)
  }

  useEffect(() => {
    queryRef.current = query
  }, [query])

  useEffect(() => {
    setSearchParamsRef.current = setSearchParams
  }, [setSearchParams])

  useEffect(() => {
    const params = new URLSearchParams(query)
    const catUrl = parseCategoryFromSearchParams(params)
    const searchUrl = parseSearchFromSearchParams(params)
    const pageUrl = parsePageFromSearchParams(params)
    const marcasUrl = parseMarcasFilterFromSearchParams(params)
    // eslint-disable-next-line react-hooks/set-state-in-effect -- click del menú o atrás/adelante cambia la URL sin remount
    setCategory((prev) => (prev === catUrl ? prev : catUrl))
    setSearch((prev) => (prev === searchUrl ? prev : searchUrl))
    setPage((prev) => (prev === pageUrl ? prev : pageUrl))
    setMarcasFilter((prev) => (mismosIds(prev, marcasUrl) ? prev : marcasUrl))
  }, [query])

  useEffect(() => {
    const actual = new URLSearchParams(queryRef.current)
    // `?vista=` es de la navegación del inicio (Marcas / Productos / Explorar): se conserva, y va primero.
    const siguiente = new URLSearchParams()
    const vista = actual.get('vista')
    if (vista) siguiente.set('vista', vista)
    for (const [clave, valor] of Object.entries(catalogoSearchParamsFromState({ search, category, marcasFilter, page, sort }))) siguiente.set(clave, valor)
    if (siguiente.toString() === actual.toString()) return
    // Cambiar de página agrega una entrada al historial (Atrás vuelve a la página anterior); el resto reemplaza.
    setSearchParamsRef.current(siguiente, { replace: !soloCambiaPagina(actual, siguiente) })
  }, [search, category, marcasFilter, page, sort])

  const toggleMarca = useCallback((id: string) => {
    setMarcasFilter((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }, [])

  const clearMarcas = useCallback(() => setMarcasFilter(new Set()), [])

  const clearFilters = useCallback(() => {
    setCategory('')
    clearMarcas()
    setFilterStock('')
    setFilterCond('')
    setFilterTalla('')
    setSearch('')
    setPriceMin('')
    setPriceMax('')
  }, [clearMarcas])

  return {
    page,
    setPage,
    search,
    setSearch,
    category,
    setCategory,
    marcasFilter,
    sort,
    setSort,
    gustosScores,
    gustosPerfil,
    tieneGustos,
    filterStock,
    setFilterStock,
    filterCond,
    setFilterCond,
    filterTalla,
    setFilterTalla,
    priceMin,
    setPriceMin,
    priceMax,
    setPriceMax,
    toggleMarca,
    clearMarcas,
    clearFilters,
  }
}
