import { useEffect, useState, useCallback } from 'react'
import BarraLectura from '@/components/ui/BarraLectura'
import { Outlet, useLocation, useMatch, useParams } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import tiendaService from '@/services/tiendaService'
import useTiendaStore from '@/store/tiendaStore'
import Seo from '@/components/seo/Seo'
import { generateLocalBusinessJsonLd } from '@/utils/jsonLd'
import { estiloMarcaTienda } from './tiendaTheme'
import { contactoVisible } from './tiendaHelpers'
import TiendaHeader from './TiendaHeader'
import TiendaFooter from './TiendaFooter'
import TiendaBarraPedido from './TiendaBarraPedido'
import TiendaNoDisponible from './TiendaNoDisponible'
import TiendaInfoError from './TiendaInfoError'
import EsqueletoTiendaLayout from './EsqueletoTiendaLayout'
import type { EmpresaTiendaPublica } from '@/types/tienda'

type EmpresaTiendaLayout = EmpresaTiendaPublica & { footerTexto?: string | null; tagline?: string | null }

/**
 * Layout de /tienda/:slug. Theme del vendedor, carrito aislado, chrome que nombra HotClick.
 * Superficie Figma (`29:922`, `29:2308`, `51:2468`); las subpantallas son "derivado de Figma"
 * según docs/figma-migration/MANUAL_MARCA_FIGMA.
 */
export default function TiendaLayout() {
  const { t } = useTranslation()
  const { slug } = useParams()
  const { pathname } = useLocation()
  const empresa = useTiendaStore((s) => s.empresa)
  const setEmpresa = useTiendaStore((s) => s.setEmpresa)
  const cantidadCarrito = useTiendaStore((s) => s.totalItems())
  const totalCarrito = useTiendaStore((s) => s.totalImporte())
  const [infoEstado, setInfoEstado] = useState('cargando')
  const esPerfil = useMatch({ path: '/tienda/:slug', end: true }) !== null

  const cargarInfo = useCallback(() => {
    setInfoEstado('cargando')
    tiendaService.getInfo(slug as string)
      .then((data: unknown) => {
        setEmpresa(slug as string, data as EmpresaTiendaPublica)
        setInfoEstado('lista')
      })
      .catch((err: unknown) => {
        console.error('[TiendaLayout] getInfo', err)
        setInfoEstado(estadoTrasFalloInfo(err))
      })
  }, [slug, setEmpresa])

  useEffect(() => {
    cargarInfo()
  }, [cargarInfo])

  if (infoEstado === 'cargando') return <EsqueletoTiendaLayout />
  if (infoEstado === 'noDisponible') return <TiendaNoDisponible />
  if (infoEstado === 'error') return <TiendaInfoError onRetry={cargarInfo} />

  const empresaVista = empresa as EmpresaTiendaLayout | null
  const nombre = empresaVista?.nombreComercial ?? (slug as string)
  const descripcionSeo = empresaVista?.tagline || empresaVista?.descripcion
    || `Comprá en la tienda de ${nombre} dentro de HotClick, el marketplace de emprendedores de Costa Rica.`
  const productoEnRuta = pathname.match(/\/producto\/(\d+)/)
  const esTransaccional = pathname.includes('/carrito') || pathname.includes('/checkout')

  return (
    <div className="hc-tenant-theme flex flex-col min-h-screen" style={estiloMarcaTienda(empresa)}>
      {esTransaccional ? (
        <Helmet>
          <title>{`${t(pathname.includes('/checkout') ? 'checkout.title' : 'cart.tituloVacio')} | ${nombre} · HotClick`}</title>
          <meta name="robots" content="noindex, follow" />
        </Helmet>
      ) : !productoEnRuta && (
        // La ficha (/producto/:id) pinta su propio título con el nombre del producto (TiendaProductoPage).
        <Seo
          title={`${nombre} · HotClick`}
          description={descripcionSeo}
          image={empresaVista?.ogImagenUrl || empresaVista?.logoUrl || undefined}
          url={`https://hotclick.lat/tienda/${slug}`}
        />
      )}
      {empresa && !esTransaccional && !productoEnRuta && (
        <Helmet>
          <script type="application/ld+json">
            {JSON.stringify(generateLocalBusinessJsonLd({
              slug: slug as string,
              nombreComercial: nombre,
              descripcion: empresaVista?.descripcion,
              logoUrl: empresaVista?.logoUrl,
              categoriaNegocio: empresaVista?.categoriaNegocio,
              whatsapp: contactoVisible(empresaVista).whatsapp || null,
              retiro: empresaVista?.retiro,
            }))}
          </script>
        </Helmet>
      )}
      {/* Al pagar no se repite el bloque de la tienda: el nombre va junto a cada producto del resumen. */}
      {!pathname.includes('/checkout') && (
        <TiendaHeader
          slug={slug as string}
          nombre={nombre}
          logoUrl={empresaVista?.logoUrl}
          cantidadCarrito={cantidadCarrito}
        />
      )}
      <BarraLectura />
      <main className={`flex-1 ${esPerfil && cantidadCarrito > 0 ? 'pb-24 md:pb-0' : ''}`}>
        <Outlet />
      </main>
      <TiendaFooter nombre={nombre} footerTexto={empresaVista?.footerTexto} />
      {esPerfil && <TiendaBarraPedido slug={slug as string} cantidad={cantidadCarrito} total={totalCarrito} />}
    </div>
  )
}

function estadoTrasFalloInfo(err: unknown): string {
  if (!err || typeof err !== 'object' || !('response' in err)) return 'error'
  const status = (err as { response?: { status?: number } }).response?.status
  return status === 404 ? 'noDisponible' : 'error'
}
