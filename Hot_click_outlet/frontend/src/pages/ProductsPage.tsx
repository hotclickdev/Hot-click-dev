import { useState } from 'react'
import { Navigate, useSearchParams } from 'react-router-dom'
import { useCategoriasCatalogo } from '@/components/comprador/useCategoriasCatalogo'
import Spinner from '@/components/ui/Spinner'
import MainLayout from '@/layouts/MainLayout'
import useLazyLoad from '@/hooks/useLazyLoad'
import CatalogSeoHelmet from './catalogo/CatalogSeoHelmet'
import CatalogAllView from './catalogo/CatalogAllView'
import { parseCategoryFromSearchParams } from './catalogo/catalogoFiltros'
import { destinoCatalogo, esConsultaDeCatalogo } from './catalogo/destinoCatalogo'
import { useCatalogoPage } from './catalogo/useCatalogoPage'
import { encontrarV3Activa } from '@/config/featureFlags'
import ListadoProductosPage from './listado/ListadoProductosPage'
import { esBusquedaOAsistente } from './listado/listadoFiltros'

/** Sin búsqueda ni marca no hay catálogo mezclado: manda a la categoría del enlace viejo o a /categorias. */
function RedirigirCatalogo({ params }: { params: URLSearchParams }) {
  const { categorias, cargando } = useCategoriasCatalogo()
  if (cargando && parseCategoryFromSearchParams(params)) {
    return <MainLayout variante="propia"><div className="flex justify-center py-20"><Spinner size="lg" variante="figma" /></div></MainLayout>
  }
  return <Navigate to={destinoCatalogo(params, categorias)} replace />
}

/** Resultados de una búsqueda o de una marca. En móvil la pantalla dibuja su encabezado (Figma `26:722`): `variante="propia"`. */
function ResultadosCatalogo({ sinConsulta }: { sinConsulta: boolean }) {
  const catalogo = useCatalogoPage()
  const [productGridRef, shouldRenderGrid] = useLazyLoad({ threshold: 0.1, rootMargin: '200px' })
  const { marcas, category, marcasFilter, search, products } = catalogo

  return (
    <MainLayout variante="propia">
      <CatalogSeoHelmet marcas={marcas} marcasFilter={marcasFilter} search={search} category={category} products={products} />
      <CatalogAllView
        catalogo={catalogo}
        productGridRef={productGridRef}
        shouldRenderGrid={shouldRenderGrid}
        sinConsulta={sinConsulta}
      />
    </MainLayout>
  )
}

export default function ProductsPage() {
  const [params] = useSearchParams()
  const consulta = esConsultaDeCatalogo(params)
  // Si alguien borra lo que escribió no se le saca de la pantalla (perdería el foco del buscador): ve cómo seguir.
  const [llegoConConsulta] = useState(consulta)
  if (encontrarV3Activa() && !esBusquedaOAsistente(params)) return <ListadoProductosPage />
  if (!consulta && !llegoConConsulta) return <RedirigirCatalogo params={params} />
  return <ResultadosCatalogo sinConsulta={!consulta} />
}
