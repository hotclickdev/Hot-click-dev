import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import Seo from '@/components/seo/Seo'
import { generateBreadcrumbJsonLd } from '@/utils/jsonLd'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'
import { descripcionSeo, jsonSeguro, portadaDeContenido } from './contenidoHelpers'

const SITE_URL = 'https://hotclick.lat'

/** SEO de `/contenido/:id`: título, descripción, imagen y migas. Los textos del vendedor van como texto plano (Helmet los escapa). */
export default function ContenidoSeo({ contenido }: { contenido: ContenidoPublico }) {
  const { t } = useTranslation()
  const portada = portadaDeContenido(contenido)
  const url = `${SITE_URL}/contenido/${contenido.id}`
  return (
    <>
      <Seo
        title={t('navegacionV2.contenido.seoTitulo', { titulo: contenido.titulo, tienda: contenido.tienda.nombre, interpolation: { escapeValue: false } })}
        description={descripcionSeo(contenido)}
        image={portada ?? undefined}
        url={url}
        type="article"
      />
      <Helmet>
        <script type="application/ld+json">
          {jsonSeguro(generateBreadcrumbJsonLd([
            { name: 'HotClick', url: `${SITE_URL}/` },
            { name: t('navegacionV2.contenido.migas'), url: `${SITE_URL}/?vista=explorar` },
            { name: contenido.titulo, url },
          ]))}
        </script>
      </Helmet>
    </>
  )
}
