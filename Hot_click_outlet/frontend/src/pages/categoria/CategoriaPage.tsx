import type { CSSProperties } from 'react'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router-dom'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { IconoBuscarNada, IconoPaquete } from '@/components/comprador/estados/iconosEstado'
import { usePublicarMigas } from '@/components/comprador/header/migasContexto'
import Seo from '@/components/seo/Seo'
import { RetryBanner } from '@/components/ui/RetryBanner'
import MainLayout from '@/layouts/MainLayout'
import { RUTA_CATEGORIAS, rutaCategoria } from '@/pages/buscar/rutasBuscar'
import type { CategoriaPublica } from '@/services/categoriaCatalogoService'
import type { Producto } from '@/types/producto'
import { useNombreCategoria } from '@/utils/categoriaI18n'
import { generateBreadcrumbJsonLd, generateItemListJsonLd } from '@/utils/jsonLd'
import CabeceraCategoria from './CabeceraCategoria'
import { identidadDe } from './categoriaIdentidad'
import NegociosDeCategoria from './NegociosDeCategoria'
import ProductosDeCategoria from './ProductosDeCategoria'
import { useCategoriaPublica, useProductosDeCategoria } from './useCategoriaPublica'

const SITIO = 'https://hotclick.lat'
const PRODUCTOS_EN_JSON_LD = 10

function DatosEstructurados({ nombre, url, productos }: { nombre: string; url: string; productos: Producto[] }) {
  const { t } = useTranslation()
  return (
    <Helmet>
      <script type="application/ld+json">
        {JSON.stringify(generateBreadcrumbJsonLd([
          { name: t('comprador.migas.inicio'), url: `${SITIO}/` },
          { name: t('comprador.migas.categorias'), url: `${SITIO}${RUTA_CATEGORIAS}` },
          { name: nombre, url },
        ]))}
      </script>
      {productos.length > 0 && (
        <script type="application/ld+json">
          {JSON.stringify(generateItemListJsonLd(
            productos.slice(0, PRODUCTOS_EN_JSON_LD).map((p) => ({ id: p.id as number, nombre: p.nombre })), SITIO, nombre,
          ))}
        </script>
      )}
    </Helmet>
  )
}

function Contenido({ categoria }: { categoria: CategoriaPublica }) {
  const { t } = useTranslation()
  const nombre = useNombreCategoria()(categoria.nombre)
  const { productos = [], cargando, error, reintentar } = useProductosDeCategoria(categoria.slug)
  const url = `${SITIO}${rutaCategoria(categoria.slug)}`
  const vacia = categoria.productos === 0
  usePublicarMigas({ actual: nombre })

  return (
    <>
      <Seo
        title={t('products.seoTitleCat', { name: nombre })}
        description={t('products.seoDescCat', { name: nombre })}
        url={url}
        image={categoria.fotoUrl ?? undefined}
        noindex={vacia}
      />
      <DatosEstructurados nombre={nombre} url={url} productos={productos} />
      <CabeceraCategoria categoria={categoria} nombre={nombre} identidad={identidadDe(categoria.slug)} />
      {vacia ? (
        <EstadoVacio
          icono={<IconoPaquete />}
          titulo={t('categoriaPagina.vaciaTitulo')}
          texto={t('categoriaPagina.vaciaTexto')}
          accion={{ texto: t('categoriaPagina.verCategorias'), to: RUTA_CATEGORIAS }}
        />
      ) : (
        <>
          <NegociosDeCategoria negocios={categoria.negocios} total={categoria.totalNegocios} />
          <ProductosDeCategoria productos={productos} cargando={cargando} error={error} onReintentar={reintentar} />
        </>
      )}
    </>
  )
}

function NoExiste() {
  const { t } = useTranslation()
  const titulo = t('categoriaPagina.noExisteTitulo')
  usePublicarMigas({ actual: titulo })
  return (
    <>
      <Seo title={`${titulo} | HotClick`} description={t('categoriaPagina.noExisteTexto')} url={`${SITIO}${RUTA_CATEGORIAS}`} noindex />
      <EstadoVacio
        nivel="h1"
        icono={<IconoBuscarNada />}
        titulo={titulo}
        texto={t('categoriaPagina.noExisteTexto')}
        accion={{ texto: t('categoriaPagina.verCategorias'), to: RUTA_CATEGORIAS }}
        secundaria={{ texto: t('categoriaPagina.irInicio'), to: '/' }}
      />
    </>
  )
}

function Esqueleto() {
  const { t } = useTranslation()
  return (
    <div role="status" className="flex flex-col gap-6">
      <span className="sr-only">{t('common.loading')}</span>
      <div className="h-[330px] animate-pulse rounded-[16px] bg-hc-n-100 md:h-[280px]" />
      <div className="h-[68px] animate-pulse rounded-[14px] bg-hc-n-100" />
      <div className="h-96 animate-pulse rounded-[14px] bg-hc-n-100" />
    </div>
  )
}

function Cuerpo({ slug }: { slug: string }) {
  const { t } = useTranslation()
  const { categoria, cargando, noExiste, error, reintentar } = useCategoriaPublica(slug)
  if (cargando) return <Esqueleto />
  if (noExiste) return <NoExiste />
  if (error || !categoria) return <RetryBanner message={t('categoriaPagina.error')} onRetry={reintentar} />
  return <Contenido categoria={categoria} />
}

/**
 * Página propia de una categoría: solo sus negocios y sus productos. Para ver otra se vuelve a /categorias.
 * El color de acento se elige por tema con dos variables, así el cambio claro/oscuro no necesita JS.
 */
export default function CategoriaPage() {
  const { t } = useTranslation()
  const { slug = '' } = useParams()
  const { acento } = identidadDe(slug)
  const estilo = { '--cat-claro': acento.claro, '--cat-oscuro': acento.oscuro } as CSSProperties

  return (
    <MainLayout variante="propia">
      <div
        style={estilo}
        className="mx-auto flex w-full max-w-[1440px] flex-col gap-6 px-4 pb-6 pt-3 [--cat:var(--cat-claro)] dark:[--cat:var(--cat-oscuro)] lg:px-8 lg:pb-14 lg:pt-4 xl:px-[120px]"
      >
        <Link
          to={RUTA_CATEGORIAS}
          className="-mb-3 inline-flex min-h-11 items-center gap-2 self-start rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 text-[14px] font-semibold leading-[normal] text-hc-n-900 hover:border-[color:var(--cat)]"
        >
          <span aria-hidden="true" className="text-[18px] leading-none text-[color:var(--cat)]">‹</span>
          {t('categoriaPagina.todas')}
        </Link>
        <Cuerpo key={slug} slug={slug} />
      </div>
    </MainLayout>
  )
}
