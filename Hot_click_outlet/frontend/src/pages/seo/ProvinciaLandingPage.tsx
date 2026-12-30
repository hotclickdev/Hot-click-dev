import { Link, useParams } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import MainLayout from '@/layouts/MainLayout'
import { seoService } from '@/services/seoService'
import { esProvinciaVacia, reintentarProvincia } from './provinciaLanding'

const SITE = 'https://hotclick.lat'

export default function ProvinciaLandingPage() {
  const { t } = useTranslation()
  const { provincia = '' } = useParams()
  const { data, isLoading, isError, error, refetch, isFetching } = useQuery({
    queryKey: ['seo-provincia', provincia],
    queryFn: () => seoService.provincia(provincia),
    enabled: provincia.length > 0,
    retry: reintentarProvincia,
  })
  const vacia = isError && esProvinciaVacia(error)
  const fallo = isError && !vacia

  const title = data ? `Tiendas en ${data.nombre}, Costa Rica | HotClick` : 'Provincia | HotClick'
  const descripcion = data
    ? `Tiendas en línea de emprendedores, pymes y negocios en ${data.nombre}, Costa Rica. Comprá en HotClick con envío a todo el país.`
    : 'No hay tiendas publicadas en esta provincia.'
  const url = `${SITE}/tiendas/${provincia}`

  return (
    <MainLayout>
      <Helmet>
        <title>{title}</title>
        <meta name="description" content={descripcion} />
        <link rel="canonical" href={url} />
        {vacia && <meta name="robots" content="noindex, follow" />}
        <meta property="og:title" content={title} />
        <meta property="og:description" content={descripcion} />
        <meta property="og:url" content={url} />
        {data && (
          <script type="application/ld+json">
            {JSON.stringify({
              '@context': 'https://schema.org',
              '@type': 'CollectionPage',
              name: title,
              description: descripcion,
              areaServed: {
                '@type': 'AdministrativeArea',
                name: data.nombre,
                containedInPlace: { '@type': 'Country', name: 'Costa Rica' },
              },
            })}
          </script>
        )}
      </Helmet>
      <article className="max-w-4xl mx-auto px-4 py-10">
        {isLoading && <p role="status" style={{ color: 'var(--hc-muted)' }}>{t('seoProvincia.cargando')}</p>}
        {vacia && (
          <>
            <h1 className="text-3xl font-black" style={{ color: 'var(--hc-text)' }}>{t('seoProvincia.vaciaTitulo')}</h1>
            <p className="mt-3" style={{ color: 'var(--hc-muted)' }}>{t('seoProvincia.vaciaTexto')}</p>
            <Link to="/categorias" className="inline-block mt-6 underline">{t('seoProvincia.verProductos')}</Link>
          </>
        )}
        {fallo && (
          <div role="alert">
            <h1 className="text-3xl font-black" style={{ color: 'var(--hc-text)' }}>{t('seoProvincia.falloTitulo')}</h1>
            <p className="mt-3" style={{ color: 'var(--hc-muted)' }}>{t('seoProvincia.falloTexto')}</p>
            <button
              type="button"
              onClick={() => { void refetch() }}
              disabled={isFetching}
              className="mt-6 min-h-11 rounded-[12px] bg-hc-primary-boton px-5 text-[15px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover disabled:opacity-60"
            >
              {t('seoProvincia.reintentar')}
            </button>
          </div>
        )}
        {data && (
          <>
            <h1 className="text-3xl sm:text-4xl font-black" style={{ color: 'var(--hc-text)' }}>
              Tiendas en {data.nombre}, Costa Rica
            </h1>
            <p className="mt-3 text-base leading-relaxed" style={{ color: 'var(--hc-muted)' }}>{descripcion}</p>
            <ul className="mt-8 space-y-3">
              {data.tiendas.map(tienda => (
                <li key={tienda.slug}>
                  <Link to={`/tienda/${tienda.slug}`} className="block rounded-2xl border p-4" style={{ borderColor: 'var(--hc-border)', background: 'var(--hc-surface)' }}>
                    <span className="font-bold" style={{ color: 'var(--hc-text)' }}>{tienda.nombre}</span>
                    {tienda.tagline && (
                      <span className="block text-sm mt-1" style={{ color: 'var(--hc-muted)' }}>{tienda.tagline}</span>
                    )}
                  </Link>
                </li>
              ))}
            </ul>
          </>
        )}
      </article>
    </MainLayout>
  )
}
