import { useMemo, useRef } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { usePublicarMigas } from '@/components/comprador/header/migasContexto'
import { useCategoriasCatalogo } from '@/components/comprador/useCategoriasCatalogo'
import Seo from '@/components/seo/Seo'
import { RetryBanner } from '@/components/ui/RetryBanner'
import MainLayout from '@/layouts/MainLayout'
import CatalogProductGrid from '@/pages/catalogo/CatalogProductGrid'
import { PAGE_SIZE, paginaEnRango, parsePageFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import { topesPrecioSimples } from '@/pages/home/navegacionV2/navV2Helpers'
import { formatPrice } from '@/utils/format'
import {
  FILTROS_LISTADO_VACIOS, ORDENES_LISTADO, aplicarFiltrosListado, chipTrasQuitar, filtrosDeUrl, hayFiltrosListado, opcionesDeListado,
  paramsConFiltro, textoDeChip,
  type FiltrosListado,
} from './listadoFiltros'
import { useMarcasPublicas, useProductosListado } from './useProductosListado'

const SITIO = 'https://hotclick.lat'
const CHIP = 'hc-press flex min-h-11 shrink-0 items-center gap-[6px] whitespace-nowrap rounded-full border px-4 text-[13px] font-medium leading-[normal]'
const CHIP_NORMAL = `${CHIP} border-hc-n-200 bg-hc-n-0 text-hc-n-900`
const CHIP_ACTIVO = `${CHIP} border-hc-blue-600 bg-hc-blue-600 text-hc-n-0`
const SELECTOR = 'min-h-11 w-full min-w-0 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-3 text-[13px] font-medium leading-[normal] text-hc-n-900 sm:w-auto'

type Activo = { clave: keyof FiltrosListado; texto: string }

/**
 * Listado único de productos (con `VITE_FF_ENCONTRAR_V3`): categorías, marcas, tiendas y precio son filtros del mismo
 * listado y viven en la URL. Reutiliza la grilla del catálogo y las categorías de `/categorias`.
 */
export default function ListadoProductosPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const { categorias, cargando: cargandoCategorias } = useCategoriasCatalogo()
  const { marcas } = useMarcasPublicas()
  const filtros = useMemo(() => filtrosDeUrl(params, categorias), [params, categorias])
  const { productos, cargando, error, reintentar } = useProductosListado({
    categoria: filtros.categoria,
    marcaId: filtros.marcaId,
    // Con `?categoria=` o `?cat=` no se pide el catálogo entero mientras no se sepa a qué slug corresponde.
    habilitado: !(cargandoCategorias && (params.has('categoria') || params.has('cat'))),
  })
  const grilla = useRef<HTMLDivElement>(null)
  const titulo = useRef<HTMLHeadingElement>(null)
  const chips = useRef(new Map<keyof FiltrosListado, HTMLButtonElement>())
  usePublicarMigas({ actual: t('encontrarV3.listado.titulo') })

  const visibles = useMemo(() => aplicarFiltrosListado(productos, filtros), [productos, filtros])
  const { tiendas, marcas: marcasListado } = useMemo(() => opcionesDeListado(productos), [productos])
  const topes = useMemo(() => topesPrecioSimples(productos.map((p) => p.precio ?? 0)), [productos])
  const paginas = Math.max(1, Math.ceil(visibles.length / PAGE_SIZE))
  const pagina = paginaEnRango(parsePageFromSearchParams(params), paginas)
  const filtrado = hayFiltrosListado(filtros)

  const cambiar = (cambio: Partial<FiltrosListado>) => setParams(paramsConFiltro(params, cambio, filtros), { replace: cambio.orden !== undefined })
  const irAPagina = (n: number) => {
    const siguiente = new URLSearchParams(params)
    if (n > 0) siguiente.set('page', String(n + 1)); else siguiente.delete('page')
    setParams(siguiente)
  }
  // El botón que se toca desaparece: el foco pasa antes a algo que sigue en pantalla (si no, cae en `body`).
  const enfocarTitulo = () => titulo.current?.focus({ preventScroll: true })
  const limpiar = () => { enfocarTitulo(); cambiar({ ...FILTROS_LISTADO_VACIOS, orden: filtros.orden }) }

  const nombreCategoria = categorias.find((c) => c.slug === filtros.categoria)?.nombre ?? filtros.categoria
  const nombreMarca = marcasListado.find((m) => m.valor === filtros.marcaId)?.nombre
    ?? marcas.find((m) => String(m.id) === filtros.marcaId)?.nombreMarca ?? filtros.marcaId
  const nombreTienda = tiendas.find((x) => x.valor === filtros.tienda)?.nombre ?? filtros.tienda
  const activos: Activo[] = [
    filtros.categoria && { clave: 'categoria', texto: nombreCategoria },
    filtros.marcaId && { clave: 'marcaId', texto: `${t('encontrarV3.listado.marca')}: ${nombreMarca}` },
    filtros.tienda && { clave: 'tienda', texto: `${t('encontrarV3.listado.tienda')}: ${textoDeChip(nombreTienda)}` },
    filtros.max !== null && { clave: 'max', texto: t('encontrarV3.listado.hasta', { precio: formatPrice(filtros.max) }) },
  ].filter(Boolean) as Activo[]
  const valorVacio = (clave: keyof FiltrosListado): Partial<FiltrosListado> => ({ [clave]: FILTROS_LISTADO_VACIOS[clave] })

  const quitar = (clave: keyof FiltrosListado) => {
    const destino = chipTrasQuitar(activos.map((a) => a.clave), clave)
    const chip = destino && chips.current.get(destino)
    if (chip) chip.focus({ preventScroll: true }); else enfocarTitulo()
    cambiar(valorVacio(clave))
  }

  // Tope activo que no está entre los sugeridos (viene de un enlace): se muestra igual para poder quitarlo.
  const topesVisibles = filtros.max !== null && !topes.includes(filtros.max) ? [...topes, filtros.max].sort((a, b) => a - b) : topes

  const alternarTope = (tope: number) => {
    const quitarlo = filtros.max === tope
    if (quitarlo && !topes.includes(tope)) enfocarTitulo()
    cambiar({ max: quitarlo ? null : tope })
  }

  return (
    <MainLayout>
      <Seo
        title={t('encontrarV3.listado.seoTitulo')}
        description={t('encontrarV3.listado.seoDescripcion')}
        url={`${SITIO}/productos`}
        noindex={filtrado}
      />
      <div className="mx-auto flex w-full max-w-[1440px] flex-col gap-4 px-4 pb-6 pt-4 lg:px-8 lg:pb-14 lg:pt-6 xl:px-[120px]">
        <div className="flex items-baseline justify-between gap-3">
          <h1 ref={titulo} tabIndex={-1} className="font-display text-[22px] font-bold leading-[28px] tracking-normal text-hc-n-900 lg:text-[28px] lg:leading-[34px]">
            {t('encontrarV3.listado.titulo')}
          </h1>
          <p role="status" className="text-[13px] leading-[normal] text-hc-n-600">
            {cargando || error ? '' : t('encontrarV3.listado.cantidad', { count: visibles.length })}
          </p>
        </div>

        <nav aria-label={t('encontrarV3.listado.categoriasAria')} className="-mx-4 -my-1 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:mx-0 lg:flex-wrap lg:overflow-visible lg:px-0">
          <button type="button" aria-pressed={filtros.categoria === ''} onClick={() => cambiar({ categoria: '' })} className={filtros.categoria === '' ? CHIP_ACTIVO : CHIP_NORMAL}>
            {t('encontrarV3.listado.todas')}
          </button>
          {categorias.map((c) => (
            <button key={c.id} type="button" aria-pressed={filtros.categoria === c.slug} onClick={() => cambiar({ categoria: c.slug })} className={filtros.categoria === c.slug ? CHIP_ACTIVO : CHIP_NORMAL}>
              {c.nombre}
            </button>
          ))}
        </nav>

        <div role="group" aria-label={t('encontrarV3.listado.filtrosAria')} className="grid grid-cols-2 gap-2 sm:flex sm:flex-wrap sm:items-center">
          {tiendas.length > 0 && (
            <select aria-label={t('encontrarV3.listado.tienda')} value={filtros.tienda} onChange={(e) => cambiar({ tienda: e.target.value })} className={SELECTOR}>
              <option value="">{t('encontrarV3.listado.todasTiendas')}</option>
              {tiendas.map((x) => <option key={x.valor} value={x.valor}>{x.nombre}</option>)}
            </select>
          )}
          {marcasListado.length > 0 && (
            <select aria-label={t('encontrarV3.listado.marca')} value={filtros.marcaId} onChange={(e) => cambiar({ marcaId: e.target.value })} className={SELECTOR}>
              <option value="">{t('encontrarV3.listado.todasMarcas')}</option>
              {marcasListado.map((x) => <option key={x.valor} value={x.valor}>{x.nombre}</option>)}
            </select>
          )}
          <select aria-label={t('products.sortBy')} value={filtros.orden} onChange={(e) => cambiar({ orden: e.target.value })} className={`${SELECTOR} col-span-2 sm:col-span-1`}>
            {ORDENES_LISTADO.map((o) => <option key={o.value} value={o.value}>{t(o.labelKey)}</option>)}
          </select>
        </div>

        {topesVisibles.length > 0 && (
          <div role="group" aria-label={t('encontrarV3.listado.precioAria')} className="-mx-4 -my-1 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:mx-0 lg:flex-wrap lg:overflow-visible lg:px-0">
            {topesVisibles.map((tope) => {
              const activo = filtros.max === tope
              return (
                <button key={tope} type="button" aria-pressed={activo} onClick={() => alternarTope(tope)} className={activo ? CHIP_ACTIVO : CHIP_NORMAL}>
                  {t('encontrarV3.listado.hasta', { precio: formatPrice(tope) })}
                </button>
              )
            })}
          </div>
        )}

        {activos.length > 0 && (
          <ul aria-label={t('encontrarV3.listado.activosAria')} className="flex flex-wrap items-center gap-2">
            {activos.map((a) => (
              <li key={a.clave} className="min-w-0 max-w-full">
                <button
                  ref={(el) => { if (el) chips.current.set(a.clave, el); else chips.current.delete(a.clave) }}
                  type="button"
                  onClick={() => quitar(a.clave)}
                  aria-label={t('encontrarV3.listado.quitar', { filtro: a.texto })}
                  className={`${CHIP} max-w-full border-hc-blue-100 bg-hc-blue-50 text-hc-blue-600`}
                >
                  <span className="truncate">{a.texto}</span>
                  <span aria-hidden="true" className="text-[16px] leading-none">×</span>
                </button>
              </li>
            ))}
            <li>
              <button type="button" onClick={limpiar} className="min-h-11 px-2 text-[13px] font-semibold leading-[normal] text-hc-n-900 underline underline-offset-2">
                {t('encontrarV3.listado.limpiar')}
              </button>
            </li>
          </ul>
        )}

        {error ? (
          <RetryBanner message={t('encontrarV3.listado.error')} onRetry={reintentar} />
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
            animKey={`${filtros.categoria}|${filtros.marcaId}|${filtros.tienda}|${filtros.max}|${filtros.orden}`}
            search=""
            products={productos}
            categories={[]}
            onVerMas={() => {}}
            page={pagina}
          />
        )}
      </div>
    </MainLayout>
  )
}
