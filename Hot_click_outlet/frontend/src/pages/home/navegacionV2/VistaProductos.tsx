import { useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ProductCard from '@/components/comprador/ProductCard'
import { fotoProducto } from '@/components/comprador/productCardHelpers'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import Spinner from '@/components/ui/Spinner'
import { RetryBanner } from '@/components/ui/RetryBanner'
import FiltrosPanel from '@/pages/catalogo/FiltrosPanel'
import HojaFiltros from '@/pages/catalogo/HojaFiltros'
import OrdenarResultados from '@/pages/catalogo/OrdenarResultados'
import { PAGE_SIZE } from '@/pages/catalogo/catalogoFiltros'
import { tiendasDelCatalogo, leerRangoPrecio, type ChipEntendi } from '@/pages/catalogo/buscarExplorar'
import { topeDeRango } from '@/pages/catalogo/rangoPrecioHelpers'
import { useCatalogoPage } from '@/pages/catalogo/useCatalogoPage'
import { encontrarV3Activa } from '@/config/featureFlags'
import { formatPrice } from '@/utils/format'
import { tieneOfertaActiva } from '@/utils/precioProducto'
import { BannerTienda, CategoriaParaDescubrir, FilaProductos, ListaCompacta, ProductoGrande } from './BloquesProductos'
import TarjetaContenido from './TarjetaContenido'
import { useContenidoLista } from './useContenidoLista'
import {
  categoriasConFoto, componerPagina, elegirCategoriaDestacada, elegirContenido, favoritas, filtrosActivos, fotoAltaEnMuro,
  modoPorPagina, ofertasDeLaSemana, quitarFiltro, topesPrecioSimples, type Pieza,
} from './navV2Helpers'

const MARGEN = 'px-4 lg:px-8 xl:px-[max(120px,calc((100%_-_1200px)/2))]'
/**
 * Muro de productos. Celular: dos columnas en cascada (CSS columns, tarjetas de alto distinto, D-04).
 * Desde 640 px: grilla de siempre; en PC, tarjetas de al menos 200 px.
 */
const MURO = 'columns-2 gap-3 sm:grid sm:grid-cols-[repeat(auto-fill,minmax(167px,1fr))] sm:gap-4 lg:grid-cols-[repeat(auto-fill,minmax(200px,1fr))]'
const CHIP = 'flex min-h-11 lg:min-h-0 shrink-0 items-center gap-2 whitespace-nowrap rounded-full border text-[13px] font-medium leading-[normal]'
const CHIP_ACTIVO = 'border-hc-n-900 bg-hc-n-900 text-hc-n-0'
const CHIP_INACTIVO = 'border-hc-n-200 bg-hc-n-0 text-hc-n-900'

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

/** Chip del filtro simple: un toque lo activa o lo quita. Con foto (categorías) si la hay; si no, solo texto (D-05). */
function ChipFiltro({ texto, foto, activo, onClick }: { texto: string; foto?: string | null; activo: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={activo}
      className={`${CHIP} ${foto ? 'py-1 pl-1 pr-[14px]' : 'px-[14px] py-2'} ${activo ? CHIP_ACTIVO : CHIP_INACTIVO}`}
    >
      {foto && (
        <span aria-hidden="true" className="size-7 shrink-0 overflow-hidden rounded-full bg-hc-n-100">
          <ImagenLiviana src={foto} anchos={[56, 84]} sizes="28px" alt="" className="size-full object-cover" />
        </span>
      )}
      {texto}
    </button>
  )
}

/** Una pieza de la fila de composición (A, B o C). */
function PiezaComposicion({ pieza, onCategoria }: { pieza: Pieza; onCategoria: (id: string) => void }) {
  const { t } = useTranslation()
  if (pieza.tipo === 'grande') return <ProductoGrande producto={pieza.producto} etiqueta={pieza.etiqueta} />
  if (pieza.tipo === 'tienda') return <BannerTienda tienda={pieza.tienda} />
  if (pieza.tipo === 'lista') return <ListaCompacta productos={pieza.productos} />
  if (pieza.tipo === 'categoria') return <CategoriaParaDescubrir categoria={pieza.categoria} onElegir={onCategoria} />
  return (
    <section aria-labelledby="vp-detras" className="flex h-full w-full flex-col gap-2">
      <h2 id="vp-detras" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900">{t('navegacionV2.productos.detrasNegocio')}</h2>
      <TarjetaContenido contenido={pieza.contenido} grande />
    </section>
  )
}

function Paginacion({ pagina, total, irA }: { pagina: number; total: number; irA: (p: number) => void }) {
  const { t } = useTranslation()
  if (total <= 1) return null
  const boton = 'rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-4 py-2 text-[13px] font-semibold text-hc-n-900 disabled:opacity-30'
  return (
    <nav aria-label={t('navegacionV2.productos.paginacionAria')} className="flex items-center justify-center gap-3">
      <button type="button" onClick={() => irA(pagina - 1)} disabled={pagina === 0} className={boton}>{t('navegacionV2.productos.anterior')}</button>
      <span aria-live="polite" className="text-[13px] text-hc-n-600">{t('navegacionV2.productos.paginaDe', { actual: pagina + 1, total })}</span>
      <button type="button" onClick={() => irA(pagina + 1)} disabled={pagina >= total - 1} className={boton}>{t('navegacionV2.productos.siguiente')}</button>
    </nav>
  )
}

/**
 * Pestaña Productos como el prototipo «Mixto 4»: filtro simple (categoría con foto, ofertas y precio, un toque cada uno)
 * con «Filtros» para lo demás; arriba de cada página una fila con dos piezas que se alternan (A, B, C = página % 3) y
 * debajo el muro de productos (en cascada en el celular). Reutiliza el catálogo de siempre (`useCatalogoPage`).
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
  const [soloOfertas, setSoloOfertas] = useState(false)

  // «Ofertas» es un filtro de esta vista: pagina en el navegador sobre lo ya filtrado.
  const conOfertas = useMemo(() => (soloOfertas ? filtered.filter((p) => tieneOfertaActiva(p)) : filtered), [soloOfertas, filtered])
  const paginas = soloOfertas ? Math.max(1, Math.ceil(conOfertas.length / PAGE_SIZE)) : filteredPages
  const pagina = Math.min(filterViewPage, paginas - 1)
  const slice = soloOfertas ? conOfertas.slice(pagina * PAGE_SIZE, (pagina + 1) * PAGE_SIZE) : filteredSlice

  const modo = modoPorPagina(pagina)
  const tiendas = useMemo(() => tiendasDelCatalogo(products), [products])
  const precioTope = useMemo(() => topeDeRango(products.map((p) => p.precio ?? 0)), [products])
  const topes = useMemo(() => topesPrecioSimples(products.map((p) => p.precio ?? 0)), [products])
  const hayRetiro = useMemo(() => products.some((p) => p.bodegaPermiteRetiro === true), [products])
  const hayOfertas = useMemo(() => products.some((p) => tieneOfertaActiva(p)), [products])
  const raices = useMemo(
    () => categories.filter((c) => (categoryTotalCount[String(c.id)] ?? 0) > 0 && !c.padreId),
    [categories, categoryTotalCount],
  )
  const raicesConFoto = useMemo(() => categoriasConFoto(raices, products, fotoProducto), [raices, products])
  const marcasActivas = useMemo(
    () => marcas.filter((m) => marcasFilter.has(String(m.id))).map((m) => ({ id: String(m.id), nombre: m.nombreMarca ?? String(m.id) })),
    [marcas, marcasFilter],
  )
  const chips = filtrosActivos({
    search: '', categoriaNombre: activeCatName ?? null, priceMin, priceMax, extras, marcas: marcasActivas,
  })

  const { items: contenidos } = useContenidoLista({ size: 6 }, modo === 'B')
  const categoriaDestacada = elegirCategoriaDestacada(raices, categoryTotalCount, category, pagina)
  const { piezas, productos: muro } = useMemo(
    () => componerPagina(slice, modo, {
      todos: conOfertas,
      contenido: elegirContenido(contenidos, pagina),
      categoria: categoriaDestacada,
    }),
    [slice, modo, conOfertas, contenidos, pagina, categoriaDestacada],
  )

  const mostrarFilas = pagina === 0 && chips.length === 0 && !soloOfertas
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
  const limpiar = () => { setSoloOfertas(false); clearFilters() }
  const alternarOfertas = () => { setSoloOfertas((v) => !v); setFilterViewPage(0) }
  const alternarTope = (tope: number) => {
    const activo = !priceMin && priceMax === String(tope)
    setPriceMin('')
    setPriceMax(activo ? '' : String(tope))
  }
  const elegirCategoria = (id: string) => { setCategory(id); globalThis.scrollTo({ top: 0, behavior: 'smooth' }) }

  const propsFiltros = {
    priceMin, priceMax, setPriceMin, setPriceMax, categories, categoryTotalCount, category, setCategory,
    tiendas, extras, setExtras, soloConStock: filterStock === 'ok', setSoloConStock: (v: boolean) => setFilterStock(v ? 'ok' : ''),
    hayRetiro, precioTope,
  }
  const irA = (p: number) => { setFilterViewPage(p); globalThis.scrollTo({ top: 0, behavior: 'smooth' }) }
  const activos = chips.length + (soloOfertas ? 1 : 0)

  let cuerpo: ReactNode
  if (error) {
    cuerpo = <div className={MARGEN}><RetryBanner message={t('navegacionV2.productos.errorCarga')} onRetry={retry} /></div>
  } else if (loading) {
    cuerpo = <div role="status" aria-label={t('navegacionV2.productos.cargando')} className="flex justify-center py-16"><Spinner variante="figma" /></div>
  } else {
    cuerpo = (
      <div className={`flex flex-col gap-6 lg:gap-8 ${MARGEN}`}>
        <FilaProductos id="vp-ofertas" titulo={t('navegacionV2.productos.ofertas')} productos={ofertas} />
        <FilaProductos id="vp-favoritas" titulo={t('navegacionV2.productos.favoritas')} productos={lasFavoritas} />

        {conOfertas.length === 0 ? (
          <div className="flex flex-col items-start gap-2 py-8">
            <p className="text-[14px] text-hc-n-600">{t('navegacionV2.productos.vacio')}</p>
            <button type="button" onClick={limpiar} className="text-[14px] font-semibold text-hc-blue-600">{t('navegacionV2.productos.limpiar')}</button>
          </div>
        ) : (
          <div data-modo={modo} className="flex flex-col gap-4 lg:gap-6">
            {piezas.length > 0 && (
              <div data-composicion className="grid gap-3 lg:grid-cols-2 lg:gap-5">
                {piezas.map((pieza, i) => (
                  <div key={`${pieza.tipo}-${i}`} className={`flex ${piezas.length === 1 ? 'lg:col-span-2' : ''}`}>
                    <PiezaComposicion pieza={pieza} onCategoria={elegirCategoria} />
                  </div>
                ))}
              </div>
            )}
            {muro.length > 0 && (
              <ul data-muro data-cascada="celular" className={MURO}>
                {muro.map((p, i) => (
                  <li key={p.id} className="mb-3 break-inside-avoid sm:mb-0">
                    <ProductCard product={p} className="h-full" fotoAlta={fotoAltaEnMuro(i)} />
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        <Paginacion pagina={pagina} total={paginas} irA={irA} />
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-4 bg-hc-n-50 py-4 lg:gap-5 lg:py-6">
      <h1 className="sr-only">{t('navegacionV2.productos.titulo')}</h1>

      <div className={`flex flex-col gap-3 ${MARGEN}`}>
        <div className="flex items-center gap-2">
          <div role="group" aria-label={t('navegacionV2.productos.filtroRapidoAria')} className="flex min-w-0 flex-1 items-center gap-2 overflow-x-auto [scrollbar-width:none]">
            <nav aria-label={t('navegacionV2.productos.categoriasAria')} className="flex shrink-0 items-center gap-2">
              <ChipFiltro texto={t('navegacionV2.productos.todas')} activo={!category} onClick={() => setCategory('')} />
              {raicesConFoto.map((c) => (
                <ChipFiltro
                  key={c.id}
                  texto={c.nombre}
                  foto={c.foto}
                  activo={c.id === category}
                  onClick={() => setCategory(c.id === category ? '' : c.id)}
                />
              ))}
            </nav>
            {(hayOfertas || topes.length > 0) && <span aria-hidden="true" className="h-5 w-px shrink-0 bg-hc-n-200" />}
            {hayOfertas && <ChipFiltro texto={t('navegacionV2.productos.soloOfertas')} activo={soloOfertas} onClick={alternarOfertas} />}
            {topes.map((tope) => (
              <ChipFiltro
                key={tope}
                texto={t('products.priceUpTo', { precio: formatPrice(tope) })}
                activo={!priceMin && priceMax === String(tope)}
                onClick={() => alternarTope(tope)}
              />
            ))}
          </div>
          <button
            type="button"
            onClick={() => setFiltrosAbiertos(true)}
            aria-haspopup="dialog"
            className="min-h-11 shrink-0 rounded-full border border-hc-n-900 bg-hc-n-0 px-4 py-2 lg:min-h-0 text-[13px] font-semibold leading-[normal] text-hc-n-900"
          >
            {t('navegacionV2.productos.filtros')}{activos > 0 ? ` (${activos})` : ''}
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
                    className="flex min-h-11 items-center gap-[6px] rounded-full border border-hc-n-200 bg-hc-n-0 px-[14px] py-2 lg:min-h-0 text-[13px] font-medium leading-[normal] text-hc-n-900"
                  >
                    {texto}<span aria-hidden="true" className="text-hc-n-600">×</span>
                  </button>
                </li>
              )
            })}
            <li><button type="button" onClick={limpiar} className="min-h-11 min-w-11 px-1 text-[13px] font-semibold text-hc-blue-600 lg:min-h-0">{t('navegacionV2.productos.limpiar')}</button></li>
          </ul>
        )}

        <div className="flex items-center justify-between gap-3">
          {/* Con error o cargando no se afirma "0 productos" (QA F1-013). */}
          <p className="text-[13px] leading-[normal] text-hc-n-600">
            {!error && !loading && `${t('navegacionV2.productos.cantidad', { count: conOfertas.length })} · `}
            {t('navegacionV2.productos.ivaIncluido')}
          </p>
          <OrdenarResultados sort={sort} setSort={setSort} variante="movil" />
          <OrdenarResultados sort={sort} setSort={setSort} variante="escritorio" />
        </div>
      </div>

      {cuerpo}

      {/* Con «Encontrar», entrada desde el inicio al listado único. */}
      {encontrarV3Activa() && (
        <div className={MARGEN}>
          <Link to="/productos" className="hc-press flex min-h-11 items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-[13px] text-[14px] font-semibold leading-[normal] text-hc-n-900 lg:mx-auto lg:w-fit lg:px-8">
            {t('home.compra.verCatalogo')}
          </Link>
        </div>
      )}

      <HojaFiltros abierta={filtrosAbiertos} onCerrar={() => setFiltrosAbiertos(false)} onLimpiar={limpiar} cantidad={conOfertas.length}>
        <FiltrosPanel {...propsFiltros} variante="hoja" />
      </HojaFiltros>
    </div>
  )
}
