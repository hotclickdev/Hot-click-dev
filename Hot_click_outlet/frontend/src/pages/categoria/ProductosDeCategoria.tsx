import { useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { RetryBanner } from '@/components/ui/RetryBanner'
import CatalogProductGrid from '@/pages/catalogo/CatalogProductGrid'
import FiltrosPanel from '@/pages/catalogo/FiltrosPanel'
import HojaFiltros from '@/pages/catalogo/HojaFiltros'
import OrdenarResultados from '@/pages/catalogo/OrdenarResultados'
import { tiendasDelCatalogo } from '@/pages/catalogo/buscarExplorar'
import { PAGE_SIZE, paginaEnRango, parsePageFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import { topeDeRango } from '@/pages/catalogo/rangoPrecioHelpers'
import type { Producto } from '@/types/producto'
import {
  FILTROS_CATEGORIA_VACIOS, hayFiltrosCategoria, ORDENES_CATEGORIA, ordenDesdeUrl, productosVisibles, type FiltrosCategoria,
} from './productosCategoria'

type ProductosDeCategoriaProps = {
  productos: Producto[]
  cargando: boolean
  error: boolean
  onReintentar: () => void
}

/**
 * Productos de la categoría abierta. Reutiliza la grilla y los filtros del catálogo (Figma `30:1824`, `26:887`),
 * pero sin el grupo «Categoría»: para ver otra se vuelve a /categorias. Orden y página viven en la URL.
 */
export default function ProductosDeCategoria({ productos, cargando, error, onReintentar }: ProductosDeCategoriaProps) {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const [filtros, setFiltros] = useState<FiltrosCategoria>(FILTROS_CATEGORIA_VACIOS)
  const [hojaAbierta, setHojaAbierta] = useState(false)
  const grilla = useRef<HTMLDivElement>(null)

  const orden = ordenDesdeUrl(params)
  const visibles = useMemo(() => productosVisibles(productos, filtros, orden), [productos, filtros, orden])
  const tiendas = useMemo(() => tiendasDelCatalogo(productos), [productos])
  const precioTope = useMemo(() => topeDeRango(productos.map((p) => p.precio ?? 0)), [productos])
  const paginas = Math.max(1, Math.ceil(visibles.length / PAGE_SIZE))
  const pagina = paginaEnRango(parsePageFromSearchParams(params), paginas)
  const filtrado = hayFiltrosCategoria(filtros)

  const conParam = (clave: string, valor: string | null, base = params) => {
    const siguiente = new URLSearchParams(base)
    if (valor === null) siguiente.delete(clave)
    else siguiente.set(clave, valor)
    return siguiente
  }
  const irAPagina = (n: number) => setParams(conParam('page', n > 0 ? String(n + 1) : null))
  const ordenar = (valor: string) => setParams(conParam('page', null, conParam('sort', valor === 'default' ? null : valor)), { replace: true })
  const filtrar = (cambio: (previo: FiltrosCategoria) => FiltrosCategoria) => {
    setFiltros(cambio)
    if (params.has('page')) setParams(conParam('page', null), { replace: true })
  }
  const limpiar = () => filtrar(() => FILTROS_CATEGORIA_VACIOS)

  const propsFiltros = {
    priceMin: filtros.priceMin,
    priceMax: filtros.priceMax,
    setPriceMin: (v: string) => filtrar((f) => ({ ...f, priceMin: v })),
    setPriceMax: (v: string) => filtrar((f) => ({ ...f, priceMax: v })),
    categories: [],
    categoryTotalCount: {},
    category: '',
    setCategory: () => {},
    tiendas,
    extras: filtros.extras,
    setExtras: (cambio: (previo: FiltrosCategoria['extras']) => FiltrosCategoria['extras']) =>
      filtrar((f) => ({ ...f, extras: cambio(f.extras) })),
    soloConStock: filtros.soloConStock,
    setSoloConStock: (v: boolean) => filtrar((f) => ({ ...f, soloConStock: v })),
    hayRetiro: productos.some((p) => p.bodegaPermiteRetiro === true),
    precioTope,
  }

  return (
    <section aria-labelledby="productos-categoria" className="flex flex-col gap-3 lg:gap-4">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="flex items-baseline gap-3">
          <h2 id="productos-categoria" className="font-display text-[17px] font-bold leading-[normal] text-hc-n-900">{t('categoriaPagina.productosTitulo')}</h2>
          <p role="status" className="text-[13px] leading-[normal] text-hc-n-600">
            {filtrado ? t('products.resultsCount', { count: visibles.length }) : ''}
          </p>
        </div>
        <div className="flex items-center gap-4">
          <button
            type="button"
            onClick={() => setHojaAbierta(true)}
            aria-haspopup="dialog"
            className="min-h-11 rounded-full border border-hc-n-200 bg-hc-n-0 px-4 text-[13px] font-semibold leading-[normal] text-hc-n-900 lg:hidden"
          >
            {t('products.filters')}
          </button>
          <OrdenarResultados sort={orden} setSort={ordenar} variante="movil" opciones={ORDENES_CATEGORIA} />
          <OrdenarResultados sort={orden} setSort={ordenar} variante="escritorio" opciones={ORDENES_CATEGORIA} />
        </div>
      </div>

      <div className="lg:flex lg:items-start lg:gap-8">
        <aside aria-label={t('products.filters')} className="hidden shrink-0 lg:block">
          <FiltrosPanel {...propsFiltros} variante="columna" />
        </aside>
        <div className="min-w-0 flex-1">
          {error ? (
            <RetryBanner message={t('categoriaPagina.errorProductos')} onRetry={onReintentar} />
          ) : (
            <CatalogProductGrid
              gridRef={grilla}
              shouldRender
              loading={cargando}
              filtered={visibles}
              filteredSlice={visibles.slice(pagina * PAGE_SIZE, (pagina + 1) * PAGE_SIZE)}
              filteredPages={paginas}
              filterViewPage={pagina}
              onPageChange={irAPagina}
              hasFilters={filtrado}
              onClearFilters={limpiar}
              flatGrid
              animKey={orden}
              search=""
              products={productos}
              categories={[]}
              onVerMas={() => {}}
              page={pagina}
            />
          )}
        </div>
      </div>

      <HojaFiltros abierta={hojaAbierta} onCerrar={() => setHojaAbierta(false)} onLimpiar={limpiar} cantidad={visibles.length}>
        <FiltrosPanel {...propsFiltros} variante="hoja" />
      </HojaFiltros>
    </section>
  )
}
