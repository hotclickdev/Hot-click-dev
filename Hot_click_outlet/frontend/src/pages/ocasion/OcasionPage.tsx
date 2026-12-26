import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { IconoBuscarNada, IconoPaquete } from '@/components/comprador/estados/iconosEstado'
import { usePublicarMigas } from '@/components/comprador/header/migasContexto'
import Seo from '@/components/seo/Seo'
import { RetryBanner } from '@/components/ui/RetryBanner'
import MainLayout from '@/layouts/MainLayout'
import { paginaEnRango, parsePageFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import type { Ocasion } from '@/services/ocasionService'
import CabeceraOcasion from './CabeceraOcasion'
import NegociosDeOcasion from './NegociosDeOcasion'
import ProductosDeOcasion from './ProductosDeOcasion'
import { nombreOcasion, rutaOcasion } from './ocasionHelpers'
import { esNoEncontrada, useNegociosOcasion, useOcasiones, useProductosOcasion } from './useOcasion'

const SITIO = 'https://hotclick.lat'
const ID_OTRAS = 'otras-ocasiones'

function OtrasOcasiones({ ocasiones, actual }: { ocasiones: Ocasion[]; actual: string }) {
  const { t, i18n } = useTranslation()
  if (ocasiones.length === 0) return null
  return (
    <section id={ID_OTRAS} aria-labelledby="titulo-otras-ocasiones" className="flex scroll-mt-20 flex-col gap-[10px]">
      <h2 id="titulo-otras-ocasiones" className="font-display text-[17px] font-bold leading-[normal] text-hc-n-900">{t('ocasionPagina.otras')}</h2>
      <ul className="flex flex-wrap gap-2">
        {ocasiones.map((o) => (
          <li key={o.slug}>
            <Link
              to={rutaOcasion(o.slug)}
              aria-current={o.slug === actual ? 'page' : undefined}
              className={`inline-flex min-h-11 items-center rounded-full border px-4 text-[14px] font-semibold leading-[normal] ${o.slug === actual ? 'border-hc-blue-600 bg-hc-blue-50 text-hc-blue-600' : 'border-hc-n-200 bg-hc-n-0 text-hc-n-900 hover:border-hc-blue-600'}`}
            >
              {nombreOcasion(o, i18n.resolvedLanguage ?? 'es')}
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}

function NoExiste({ ocasiones }: { ocasiones: Ocasion[] }) {
  const { t } = useTranslation()
  const titulo = t('ocasionPagina.noExisteTitulo')
  usePublicarMigas({ actual: titulo })
  return (
    <>
      <Seo title={`${titulo} | HotClick`} description={t('ocasionPagina.noExisteTexto')} url={`${SITIO}/`} noindex />
      <EstadoVacio nivel="h1" icono={<IconoBuscarNada />} titulo={titulo} texto={t('ocasionPagina.noExisteTexto')} accion={{ texto: t('ocasionPagina.irInicio'), to: '/' }} />
      <OtrasOcasiones ocasiones={ocasiones} actual="" />
    </>
  )
}

function Esqueleto() {
  const { t } = useTranslation()
  return (
    <div role="status" className="flex flex-col gap-6">
      <span className="sr-only">{t('common.loading')}</span>
      <div className="h-[120px] animate-pulse rounded-[16px] bg-hc-n-100 lg:h-[160px]" />
      <div className="h-[68px] animate-pulse rounded-[14px] bg-hc-n-100" />
      <div className="h-96 animate-pulse rounded-[14px] bg-hc-n-100" />
    </div>
  )
}

function Contenido({ ocasion, ocasiones, slug }: { ocasion: Ocasion; ocasiones: Ocasion[]; slug: string }) {
  const { t, i18n } = useTranslation()
  const [params, setParams] = useSearchParams()
  // Se pide como mucho la página 200 (tope del servidor) y, al llegar los datos, se acota al total real.
  const solicitada = Math.min(parsePageFromSearchParams(params), 199)
  const nombre = nombreOcasion(ocasion, i18n.resolvedLanguage ?? 'es')
  const productos = useProductosOcasion(slug, solicitada)
  const pagina = paginaEnRango(solicitada, productos.data?.paginas ?? solicitada + 1)
  const negocios = useNegociosOcasion(slug)
  usePublicarMigas({ actual: nombre })
  // Una página fuera de rango se corrige en la URL (sin dejar historial).
  useEffect(() => {
    if (productos.data && pagina !== solicitada) {
      const siguiente = new URLSearchParams(params)
      if (pagina > 0) siguiente.set('page', String(pagina + 1)); else siguiente.delete('page')
      setParams(siguiente, { replace: true })
    }
  }, [productos.data, pagina, solicitada, params, setParams])

  if (productos.error && esNoEncontrada(productos.error)) return <NoExiste ocasiones={ocasiones} />

  const totalProductos = productos.data?.total ?? null
  const vacia = productos.data !== undefined && productos.data.total === 0
  const irAPagina = (n: number) => {
    const siguiente = new URLSearchParams(params)
    if (n > 0) siguiente.set('page', String(n + 1))
    else siguiente.delete('page')
    setParams(siguiente)
  }

  return (
    <>
      <Seo title={t('ocasionPagina.seoTitulo', { name: nombre })} description={t('ocasionPagina.seoDescripcion', { name: nombre })} url={`${SITIO}${rutaOcasion(slug)}`} noindex={vacia} />
      <CabeceraOcasion nombre={nombre} productos={totalProductos} negocios={negocios.data?.total ?? null} />
      {vacia ? (
        <EstadoVacio
          icono={<IconoPaquete />}
          titulo={t('ocasionPagina.vaciaTitulo')}
          texto={t('ocasionPagina.vaciaTexto')}
          accion={{ texto: t('ocasionPagina.todas'), href: `#${ID_OTRAS}` }}
        />
      ) : (
        <>
          <NegociosDeOcasion
            negocios={negocios.data?.items ?? []}
            total={negocios.data?.total ?? 0}
            cargando={negocios.isLoading}
            error={negocios.isError && !esNoEncontrada(negocios.error)}
            onReintentar={() => { void negocios.refetch() }}
          />
          <ProductosDeOcasion
            productos={productos.data?.items ?? []}
            pagina={pagina}
            paginas={productos.data?.paginas ?? 1}
            cargando={productos.isLoading}
            error={productos.isError}
            onReintentar={() => { void productos.refetch() }}
            onPagina={irAPagina}
          />
        </>
      )}
      <OtrasOcasiones ocasiones={ocasiones} actual={slug} />
    </>
  )
}

function Cuerpo({ slug }: { slug: string }) {
  const { t } = useTranslation()
  const lista = useOcasiones()
  if (lista.isLoading) return <Esqueleto />
  if (lista.isError) return <RetryBanner message={t('ocasionPagina.error')} onRetry={() => { void lista.refetch() }} />
  const ocasiones = lista.data ?? []
  const ocasion = ocasiones.find((o) => o.slug === slug)
  if (!ocasion) return <NoExiste ocasiones={ocasiones} />
  return <Contenido ocasion={ocasion} ocasiones={ocasiones} slug={slug} />
}

/** Página pública de una ocasión: sus negocios y sus productos. Detrás de `VITE_FF_OCASIONES`. */
export default function OcasionPage() {
  const { t } = useTranslation()
  const { slug = '' } = useParams()
  return (
    <MainLayout variante="propia">
      <div className="mx-auto flex w-full max-w-[1440px] flex-col gap-6 px-4 pb-6 pt-3 lg:px-8 lg:pb-14 lg:pt-4 xl:px-[120px]">
        <a
          href={`#${ID_OTRAS}`}
          className="-mb-3 inline-flex min-h-11 items-center gap-2 self-start rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 text-[14px] font-semibold leading-[normal] text-hc-n-900 hover:border-hc-blue-600"
        >
          <span aria-hidden="true" className="text-[18px] leading-none text-hc-blue-600">‹</span>
          {t('ocasionPagina.todas')}
        </a>
        <Cuerpo key={slug} slug={slug} />
      </div>
    </MainLayout>
  )
}
