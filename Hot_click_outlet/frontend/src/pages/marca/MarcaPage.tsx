import { useMemo, useRef } from 'react'
import { Link, Navigate, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { IconoBuscarNada, IconoPaquete } from '@/components/comprador/estados/iconosEstado'
import { usePublicarMigas } from '@/components/comprador/header/migasContexto'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import Seo from '@/components/seo/Seo'
import { RetryBanner } from '@/components/ui/RetryBanner'
import Spinner from '@/components/ui/Spinner'
import MainLayout from '@/layouts/MainLayout'
import CatalogProductGrid from '@/pages/catalogo/CatalogProductGrid'
import { PAGE_SIZE, paginaEnRango, parsePageFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import { ORDENES_LISTADO, aplicarFiltrosListado, FILTROS_LISTADO_VACIOS } from '@/pages/listado/listadoFiltros'
import { useMarcasPublicas, useProductosListado } from '@/pages/listado/useProductosListado'
import { idMarcaCanonico, inicialesMarca, marcaPorId, tiendasDeMarca } from './marcaHelpers'

const SITIO = 'https://hotclick.lat'
const CHIP_TIENDA = 'hc-press flex min-h-11 items-center rounded-full border border-hc-n-200 bg-hc-n-0 px-4 text-[13px] font-medium leading-[normal] text-hc-n-900'

/**
 * Página de una marca (con `VITE_FF_ENCONTRAR_V3`): nombre, logo, tiendas donde se vende y sus productos.
 * Usa lo que ya devuelve la API pública (`/marcas/publicas` y `/productos/marca/:id`); no inventa descripción ni cifras.
 */
export default function MarcaPage() {
  const { t } = useTranslation()
  const { id = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const { marcas, cargando: cargandoMarcas, error: errorMarcas, reintentar: reintentarMarcas } = useMarcasPublicas()
  const idCanonico = idMarcaCanonico(id)
  const idValido = idCanonico ?? ''
  const { productos, cargando: cargandoProductos, error: errorProductos, reintentar } = useProductosListado({ marcaId: idValido })
  const marca = idValido ? marcaPorId(marcas, idValido) : null
  const nombre = marca?.nombreMarca?.trim() || productos.find((p) => p.marcaNombre)?.marcaNombre || ''
  const grilla = useRef<HTMLDivElement>(null)

  const orden = ORDENES_LISTADO.some((o) => o.value === params.get('sort')) ? params.get('sort') as string : 'default'
  const visibles = useMemo(() => aplicarFiltrosListado(productos, { ...FILTROS_LISTADO_VACIOS, orden }), [productos, orden])
  const tiendas = useMemo(() => tiendasDeMarca(productos), [productos])
  const paginas = Math.max(1, Math.ceil(visibles.length / PAGE_SIZE))
  const pagina = paginaEnRango(parsePageFromSearchParams(params), paginas)

  const irAPagina = (n: number) => {
    const siguiente = new URLSearchParams(params)
    if (n > 0) siguiente.set('page', String(n + 1)); else siguiente.delete('page')
    setParams(siguiente)
  }
  const ordenar = (valor: string) => {
    const siguiente = new URLSearchParams(params)
    siguiente.delete('page')
    if (valor === 'default') siguiente.delete('sort'); else siguiente.set('sort', valor)
    setParams(siguiente, { replace: true })
  }

  const cargando = cargandoMarcas || (Boolean(idValido) && cargandoProductos && !marca)
  const noExiste = !cargando && !errorMarcas && !marca && (!idValido || (!cargandoProductos && !errorProductos && productos.length === 0))
  // Mientras carga (o si falla) no se afirma que la marca no existe.
  usePublicarMigas({ actual: nombre || (noExiste ? t('encontrarV3.marca.noExisteTitulo') : undefined) })

  let cuerpo
  if (cargando) {
    cuerpo = <div role="status" className="flex justify-center py-24"><span className="sr-only">{t('common.loading')}</span><Spinner size="lg" variante="figma" /></div>
  } else if (errorMarcas && !marca) {
    cuerpo = <RetryBanner message={t('encontrarV3.marca.error')} onRetry={reintentarMarcas} />
  } else if (noExiste) {
    cuerpo = (
      <EstadoVacio
        nivel="h1"
        icono={<IconoBuscarNada />}
        titulo={t('encontrarV3.marca.noExisteTitulo')}
        texto={t('encontrarV3.marca.noExisteTexto')}
        accion={{ texto: t('encontrarV3.marca.verProductos'), to: '/productos' }}
      />
    )
  } else {
    cuerpo = (
      <>
        <div className="flex items-center gap-4">
          <span className="flex size-16 shrink-0 items-center justify-center overflow-hidden rounded-[16px] border border-hc-n-200 bg-hc-n-100 font-display text-[22px] font-bold text-hc-n-600 lg:size-20">
            {marca?.logoUrl
              ? <ImagenLiviana src={marca.logoUrl} anchos={[160, 240]} sizes="80px" conTransparencia alt="" className="size-full object-contain" />
              : <span aria-hidden="true">{inicialesMarca(nombre)}</span>}
          </span>
          <div className="min-w-0">
            <h1 className="font-display text-[24px] font-bold leading-[30px] tracking-normal text-hc-n-900 wrap-anywhere lg:text-[32px] lg:leading-[38px]">{nombre}</h1>
            {!cargandoProductos && !errorProductos && (
              <p className="text-[13px] leading-[normal] text-hc-n-600">{t('encontrarV3.marca.productos', { count: productos.length })}</p>
            )}
          </div>
        </div>

        {tiendas.length > 0 && (
          <section aria-labelledby="marca-tiendas" className="flex flex-col gap-2">
            <h2 id="marca-tiendas" className="font-display text-[15px] font-bold leading-[normal] text-hc-n-900">{t('encontrarV3.marca.seVendeEn')}</h2>
            <ul className="-mx-4 -my-1 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:mx-0 lg:flex-wrap lg:overflow-visible lg:px-0">
              {tiendas.map((x) => (
                <li key={x.slug} className="shrink-0">
                  <Link to={`/tienda/${encodeURIComponent(x.slug)}`} className={CHIP_TIENDA}>{x.nombre}</Link>
                </li>
              ))}
            </ul>
          </section>
        )}

        <section aria-labelledby="marca-productos" className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 id="marca-productos" className="font-display text-[17px] font-bold leading-[normal] text-hc-n-900">{t('encontrarV3.marca.productosTitulo', { marca: nombre })}</h2>
            <select aria-label={t('products.sortBy')} value={orden} onChange={(e) => ordenar(e.target.value)} className="min-h-11 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-3 text-[13px] font-medium leading-[normal] text-hc-n-900">
              {ORDENES_LISTADO.map((o) => <option key={o.value} value={o.value}>{t(o.labelKey)}</option>)}
            </select>
          </div>
          {errorProductos ? (
            <RetryBanner message={t('encontrarV3.marca.errorProductos')} onRetry={reintentar} />
          ) : !cargandoProductos && productos.length === 0 ? (
            <EstadoVacio
              icono={<IconoPaquete />}
              titulo={t('encontrarV3.marca.vaciaTitulo')}
              texto={t('encontrarV3.marca.vaciaTexto')}
              accion={{ texto: t('encontrarV3.marca.verProductos'), to: '/productos' }}
            />
          ) : (
            <CatalogProductGrid
              gridRef={grilla}
              shouldRender
              loading={cargandoProductos}
              filtered={visibles}
              filteredSlice={visibles.slice(pagina * PAGE_SIZE, (pagina + 1) * PAGE_SIZE)}
              filteredPages={paginas}
              filterViewPage={pagina}
              onPageChange={irAPagina}
              hasFilters={false}
              onClearFilters={() => {}}
              flatGrid
              animKey={orden}
              search=""
              products={productos}
              categories={[]}
              onVerMas={() => {}}
              page={pagina}
            />
          )}
        </section>
      </>
    )
  }

  // `/marca/0012` y `/marca/12` son la misma marca: una sola URL canónica.
  if (idCanonico && idCanonico !== id) return <Navigate to={`/marca/${idCanonico}${params.toString() ? `?${params.toString()}` : ''}`} replace />

  const marcaVacia = !cargando && !errorProductos && !cargandoProductos && productos.length === 0

  return (
    <MainLayout>
      {nombre && !noExiste && (
        <Seo
          title={t('encontrarV3.marca.seoTitulo', { marca: nombre })}
          description={t('encontrarV3.marca.seoDescripcion', { marca: nombre })}
          url={`${SITIO}/marca/${idValido}`}
          image={marca?.logoUrl ?? undefined}
          noindex={marcaVacia}
        />
      )}
      {noExiste && <Seo title={`${t('encontrarV3.marca.noExisteTitulo')} | HotClick`} description={t('encontrarV3.marca.noExisteTexto')} url={`${SITIO}/productos`} noindex />}
      <div className="mx-auto flex w-full max-w-[1440px] flex-col gap-5 px-4 pb-6 pt-4 lg:gap-6 lg:px-8 lg:pb-14 lg:pt-6 xl:px-[120px]">
        {cuerpo}
      </div>
    </MainLayout>
  )
}
