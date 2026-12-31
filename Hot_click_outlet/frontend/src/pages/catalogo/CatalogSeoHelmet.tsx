import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import { generateItemListJsonLd } from '@/utils/jsonLd'
import { hrefCanonicalCatalogo } from '@/pages/seo/canonicalCatalogo'
import type { Producto } from '@/types/producto'
import type { CatalogMarca } from './catalogoTipos'

type SeoArgs = {
  activeMarcaName?: string | null
  productsLength: number
  t: (key: string, opts?: Record<string, string | number>) => string
}

function tituloSeo({ activeMarcaName, t }: SeoArgs) {
  if (activeMarcaName) return t('products.seoTitleBrand', { name: activeMarcaName })
  return t('products.seoTitleDefault')
}

function descripcionSeo({ activeMarcaName, productsLength, t }: SeoArgs) {
  if (activeMarcaName) return t('products.seoDescBrand', { name: activeMarcaName })
  if (productsLength > 0) return t('products.seoDescDefault', { count: productsLength })
  return t('products.seoDescDefaultEmpty')
}

/** Solo la página de una marca se indexa: las búsquedas y las combinaciones de filtros llevan noindex. */
export default function CatalogSeoHelmet({
  marcas, marcasFilter, search, category, products,
}: {
  marcas: CatalogMarca[]
  marcasFilter: Set<string>
  search: string
  category: string
  products: Producto[]
}) {
  const { t } = useTranslation()
  const marcaUnica = marcasFilter.size === 1 && !search.trim() && !category ? [...marcasFilter][0] : null
  const activeMarcaName = marcaUnica ? marcas.find(m => String(m.id) === marcaUnica)?.nombreMarca : null
  const seoArgs: SeoArgs = { activeMarcaName, productsLength: products.length, t }
  const seoTitle = tituloSeo(seoArgs)
  const seoDesc = descripcionSeo(seoArgs)
  const canonicalUrl = hrefCanonicalCatalogo(marcaUnica)
  const shouldNoIndex = marcaUnica === null

  return (
    <Helmet>
      <title>{seoTitle}</title>
      <meta name="description" content={seoDesc} />
      <link rel="canonical" href={canonicalUrl} />
      <link rel="alternate" hrefLang="es-CR" href={canonicalUrl} />
      <link rel="alternate" hrefLang="es"    href={canonicalUrl} />
      <link rel="alternate" hrefLang="x-default" href="https://hotclick.lat/" />
      {shouldNoIndex && <meta name="robots" content="noindex, follow" />}
      <meta property="og:title" content={seoTitle} />
      <meta property="og:description" content={seoDesc} />
      <meta property="og:type" content="website" />
      <meta property="og:url" content={canonicalUrl} />
      <meta property="og:image" content="https://hotclick.lat/og-image.png" />
      <meta name="twitter:card" content="summary_large_image" />
      <meta name="twitter:title" content={seoTitle} />
      <meta name="twitter:description" content={seoDesc} />
      {products.length > 0 && (
        <script type="application/ld+json">
          {JSON.stringify(generateItemListJsonLd(products.slice(0, 12) as { id: number; nombre: string }[], 'https://hotclick.lat'))}
        </script>
      )}
    </Helmet>
  )
}
