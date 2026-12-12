import { Fragment, useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import Chip from '@/components/comprador/Chip'
import ProductCard from '@/components/comprador/ProductCard'
import Spinner from '@/components/ui/Spinner'
import { RetryBanner } from '@/components/ui/RetryBanner'
import FiltrosPanel from '@/pages/catalogo/FiltrosPanel'
import HojaFiltros from '@/pages/catalogo/HojaFiltros'
import OrdenarResultados from '@/pages/catalogo/OrdenarResultados'
import { tiendasDelCatalogo, leerRangoPrecio, type ChipEntendi } from '@/pages/catalogo/buscarExplorar'
import { topeDeRango } from '@/pages/catalogo/rangoPrecioHelpers'
import { useCatalogoPage } from '@/pages/catalogo/useCatalogoPage'
import { formatPrice } from '@/utils/format'
import { BannerTienda, CategoriaParaDescubrir, FilaProductos, ListaCompacta, ProductoGrande } from './BloquesProductos'
import TarjetaContenido from './TarjetaContenido'
import { useContenidoLista } from './useContenidoLista'
import {
  componerPagina, desfaseCascada, elegirCategoriaDestacada, elegirContenido, favoritas, filtrosActivos, modoPorPagina, ofertasDeLaSemana, quitarFiltro,
} from './navV2Helpers'

const MARGEN = 'px-4 lg:px-8 xl:px-[max(120px,calc((100%_-_1200px)/2))]'
const GRILLA = 'grid grid-cols-[repeat(2,minmax(0,1fr))] gap-3 sm:grid-cols-[repeat(auto-fill,minmax(167px,1fr))] sm:gap-4'
/** Muro en cascada del celular (D-04): la columna derecha baja media fila; en PC la grilla queda igual. */
const DESFASE_CELULAR = 'max-sm:translate-y-6'

function etiquetaChip(chip: ChipEntendi, t: (k: string, o?: Record<string, unknown>) => string): string {
  if (chip.tipo === 'precio') {
    const { desde, hasta } = leerRangoPrecio(chip.valor)
    if (desde != null && hasta != null) return `${formatPrice(desde)} – ${formatPrice(hasta)}`
    if (hasta != null) return t('products.priceUpTo', { precio: formatPrice(hasta) })
    return t('products.priceFrom', { precio: formatPrice(desde) })
  }
  if (chip.tipo === 'pedido') return t('products.madeToOrder')
  if (chip.tipo === 'retiro') return t('products.storePickup')
  if (chip.tipo === 'marca') return chip.etiqueta ?? chip.valor
  return chip.valor
}

/**
 * Pestaña Productos: categorías en una fila de chips, botón Filtros, filtros activos con «×», dos filas
 * (ofertas y favoritas) y una grilla cuya composición cambia con la página (MODO = página % 3).
 * Reutiliza el catálogo de siempre (`useCatalogoPage`): el catálogo llega completo y se pagina en el navegador.
 */
export default function VistaProductos() {
  const { t } = useTranslation()
  const catalogo = useCatalogoPage()
  const {
    products, categories, marcas, loading, error, retry, category, setCategory, marcasFilter, toggleMarca,
    sort, setSort, filterStock, setFilterStock, priceMin, setPriceMin, priceMax, setPriceMax,
    filterViewPage, setFilterViewPage, clearFilters, filtered, filteredSlice, filteredPages,
    categoryTotalCount, activeCatName, extras, setExtras, filtrosAbiertos, setFiltrosAbiertos,
  } = catalogo

  const modo = modoPorPagina(filterViewPage)
  const tiendas = useMemo(() => tiendasDelCatalogo(products), [products])
  const precioTope = useMemo(() => topeDeRango(products.map((p) => p.precio ?? 0)), [products])
  const hayRetiro = useMemo(() => products.some((p) => p.bodegaPermiteRetiro === true), [products])
  const raices = useMemo(
    () => categories.filter((c) => (categoryTotalCount[String(c.id)] ?? 0) > 0 && !c.padreId),
    [categories, categoryTotalCount],
  )
  const marcasActivas = useMemo(
    () => marcas.filter((m) => marcasFilter.has(String(m.id))).map((m) => ({ id: String(m.id), nombre: m.nombreMarca ?? String(m.id) })),
    [marcas, marcasFilter],
  )
  const chips = filtrosActivos({
    search: '', categoriaNombre: activeCatName ?? null, priceMin, priceMax, extras, marcas: marcasActivas,
  })

  const { items: contenidos } = useContenidoLista({ size: 6 }, modo === 'B')
  const categoriaDestacada = elegirCategoriaDestacada(raices, categoryTotalCount, category, filterViewPage)
  const bloques = useMemo(
    () => componerPagina(filteredSlice, modo, {
      todos: filtered,
      contenido: elegirContenido(contenidos, filterViewPage),
      categoria: categoriaDestacada,
    }),
    [filteredSlice, modo, filtered, contenidos, filterViewPage, categoriaDestacada],
  )
  const desfase = useMemo(() => desfaseCascada(bloques), [bloques])
  // Tras un producto desplazado, la pieza de ancho completo que sigue deja espacio para que no se encimen.
  const trasCascada = (i: number) => (i > 0 && desfase[i - 1] ? 'max-sm:mt-6' : '')

  const mostrarFilas = filterViewPage === 0 && chips.length === 0
  const ofertas = mostrarFilas ? ofertasDeLaSemana(filtered) : []
  const lasFavoritas = mostrarFilas ? favoritas(filtered, new Set(ofertas.map((p) => p.id))) : []

  const quitar = (chip: ChipEntendi) => quitarFiltro(chip, {
    setCategory,
    setPrice: (min, max) => { setPriceMin(min); setPriceMax(max) },
    quitarTienda: (nombre) => setExtras((prev) => ({ ...prev, tiendas: new Set([...prev.tiendas].filter((x) => x !== nombre)) })),
    quitarPedido: () => setExtras((prev) => ({ ...prev, hechoAPedido: false })),
    quitarRetiro: () => setExtras((prev) => ({ ...prev, retiroEnTienda: false })),
    quitarMarca: toggleMarca,
  })

  const propsFiltros = {
    priceMin, priceMax, setPriceMin, setPriceMax, categories, categoryTotalCount, category, setCategory,
    tiendas, extras, setExtras, soloConStock: filterStock === 'ok', setSoloConStock: (v: boolean) => setFilterStock(v ? 'ok' : ''),
    hayRetiro, precioTope,
  }
  const irA = (pagina: number) => { setFilterViewPage(pagina); globalThis.scrollTo({ top: 0, behavior: 'smooth' }) }

  return (
    <div className="flex flex-col gap-4 bg-hc-n-50 py-4 lg:gap-5 lg:py-6">
      <h1 className="sr-only">{t('navegacionV2.productos.titulo')}</h1>

      <div className={`flex flex-col gap-3 ${MARGEN}`}>
        <div className="flex items-center gap-2">
          <nav aria-label={t('navegacionV2.productos.categoriasAria')} className="flex min-w-0 flex-1 gap-2 overflow-x-auto [scrollbar-width:none]">
            <Chip texto={t('navegacionV2.productos.todas')} variante={category ? 'categoria' : 'seleccionado'} presionado={!category} onClick={() => setCategory('')} />
            {raices.map((c) => (
              <Chip
                key={c.id}
                texto={c.nombreCategoria ?? c.nombre ?? ''}
                variante={String(c.id) === category ? 'seleccionado' : 'categoria'}
                presionado={String(c.id) === category}
                onClick={() => setCategory(String(c.id))}
              />
            ))}
          </nav>
          <button
            type="button"
            onClick={() => setFiltrosAbiertos(true)}
            aria-haspopup="dialog"
            className="shrink-0 rounded-full border border-hc-n-900 bg-hc-n-0 px-4 py-2 text-[13px] font-semibold leading-[normal] text-hc-n-900"
          >
            {t('navegacionV2.productos.filtros')}{chips.length > 0 ? ` (${chips.length})` : ''}
          </button>
        </div>

        {chips.length > 0 && (
          <ul aria-label={t('navegacionV2.productos.filtrosActivosAria')} className="flex flex-wrap items-center gap-2">
            {chips.map((chip) => {
              const texto = etiquetaChip(chip, t)
              return (
                <li key={chip.clave}>
                  <button
                    type="button"
                    onClick={() => quitar(chip)}
                    aria-label={t('navegacionV2.productos.quitarFiltro', { filtro: texto })}
                    className="flex items-center gap-[6px] rounded-full border border-hc-n-200 bg-hc-n-0 px-[14px] py-2 text-[13px] font-medium leading-[normal] text-hc-n-900"
                  >
                    {texto}<span aria-hidden="true" className="text-hc-n-600">×</span>
                  </button>
                </li>
              )
            })}
            <li><button type="button" onClick={clearFilters} className="px-1 text-[13px] font-semibold text-hc-blue-600">{t('navegacionV2.productos.limpiar')}</button></li>
          </ul>
        )}

        <div className="flex items-center justify-between gap-3">
          <p className="text-[13px] leading-[normal] text-hc-n-600">
            {t('navegacionV2.productos.cantidad', { count: filtered.length })} · {t('navegacionV2.productos.ivaIncluido')}
          </p>
          <OrdenarResultados sort={sort} setSort={setSort} variante="movil" />
          <OrdenarResultados sort={sort} setSort={setSort} variante="escritorio" />
        </div>
      </div>

      {error ? (
        <div className={MARGEN}><RetryBanner message="No pudimos cargar los productos. Verificá tu conexión." onRetry={retry} /></div>
      ) : loading ? (
        <div role="status" aria-label={t('navegacionV2.productos.cargando')} className="flex justify-center py-16"><Spinner variante="figma" /></div>
      ) : (
        <div className={`flex flex-col gap-6 lg:gap-8 ${MARGEN}`}>
          <FilaProductos id="vp-ofertas" titulo={t('navegacionV2.productos.ofertas')} productos={ofertas} />
          <FilaProductos id="vp-favoritas" titulo={t('navegacionV2.productos.favoritas')} productos={lasFavoritas} />

          {filtered.length === 0 ? (
            <div className="flex flex-col items-start gap-2 py-8">
              <p className="text-[14px] text-hc-n-600">{t('navegacionV2.productos.vacio')}</p>
              <button type="button" onClick={clearFilters} className="text-[14px] font-semibold text-hc-blue-600">{t('navegacionV2.productos.limpiar')}</button>
            </div>
          ) : (
            <ul data-modo={modo} data-cascada="celular" className={`${GRILLA} max-sm:pb-6`}>
              {bloques.map((b, i) => {
                const tras = trasCascada(i)
                return (
                <Fragment key={`${b.tipo}-${'producto' in b ? b.producto.id : 'tienda' in b ? b.tienda.slug : 'contenido' in b ? b.contenido.id : 'categoria' in b ? b.categoria.id : 'lista'}`}>
                  {b.tipo === 'producto' && <li className={desfase[i] ? DESFASE_CELULAR : undefined}><ProductCard product={b.producto} className="h-full" /></li>}
                  {b.tipo === 'grande' && <li className={`col-span-2 flex ${tras}`}><ProductoGrande producto={b.producto} etiqueta={b.etiqueta} /></li>}
                  {b.tipo === 'tienda' && <li className={`col-span-full ${tras}`}><BannerTienda tienda={b.tienda} /></li>}
                  {b.tipo === 'lista' && <li className={`col-span-full ${tras}`}><ListaCompacta productos={b.productos} /></li>}
                  {b.tipo === 'categoria' && <li className={`col-span-2 flex ${tras}`}><CategoriaParaDescubrir categoria={b.categoria} onElegir={(id) => { setCategory(id); globalThis.scrollTo({ top: 0, behavior: 'smooth' }) }} /></li>}
                  {b.tipo === 'contenido' && (
                    <li className={`col-span-full flex flex-col gap-2 ${tras}`}>
                      <h2 className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900">{t('navegacionV2.explorar.detras')}</h2>
                      <TarjetaContenido contenido={b.contenido} grande />
                    </li>
                  )}
                </Fragment>
                )
              })}
            </ul>
          )}

          {filteredPages > 1 && (
            <nav aria-label={t('navegacionV2.productos.paginacionAria')} className="flex items-center justify-center gap-3">
              <button type="button" onClick={() => irA(filterViewPage - 1)} disabled={filterViewPage === 0} className="rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-4 py-2 text-[13px] font-semibold text-hc-n-900 disabled:opacity-30">
                {t('navegacionV2.productos.anterior')}
              </button>
              <span aria-live="polite" className="text-[13px] text-hc-n-600">{t('navegacionV2.productos.paginaDe', { actual: filterViewPage + 1, total: filteredPages })}</span>
              <button type="button" onClick={() => irA(filterViewPage + 1)} disabled={filterViewPage >= filteredPages - 1} className="rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-4 py-2 text-[13px] font-semibold text-hc-n-900 disabled:opacity-30">
                {t('navegacionV2.productos.siguiente')}
              </button>
            </nav>
          )}
        </div>
      )}

      <HojaFiltros abierta={filtrosAbiertos} onCerrar={() => setFiltrosAbiertos(false)} onLimpiar={clearFilters} cantidad={filtered.length}>
        <FiltrosPanel {...propsFiltros} variante="hoja" />
      </HojaFiltros>
    </div>
  )
}
