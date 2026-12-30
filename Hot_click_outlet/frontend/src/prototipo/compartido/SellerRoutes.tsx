import { lazy, Suspense, type ComponentType, type ReactNode } from 'react'
import { Navigate, Route, Routes, useParams } from 'react-router-dom'
import SellerShell from './SellerShell'
import { useSellerRuta } from './SellerPlanContext'
import { rutasCajaRelativas } from '@/app/CajaShell'
import { contenidoActivo, etiquetasActivo, importarProductosActivo } from '@/config/featureFlags'
import { rutaTiendaConPestana } from '@/features/aparienciaTienda/tiendaPestanas'
import RedirigirCuentaPlan from '@/features/cuentaPlan/RedirigirCuentaPlan'

const MenuPage = lazy(() => import('./MenuPage'))
const ProductosPage = lazy(() => import('./ProductosPage'))
const ProductoFormPage = lazy(() => import('./ProductoFormPage'))
const ElegirTipoProductoPage = lazy(() => import('./ElegirTipoProductoPage'))
const EliminarProductoPage = lazy(() => import('./EliminarProductoPage'))
const ReportesPage = lazy(() => import('./ReportesPage'))
const TiendaPublicaPage = lazy(() => import('./TiendaPublicaPage'))
const OpcionesPage = lazy(() => import('./OpcionesPage'))
const NotificacionesPage = lazy(() => import('./NotificacionesPage'))
const TelegramVincularPage = lazy(() => import('./TelegramVincularPage'))
const AgregarMetodoCobroPage = lazy(() => import('./AgregarMetodoCobroPage'))
const AyudaPage = lazy(() => import('./AyudaPage'))
const ConsultasPage = lazy(() => import('./ConsultasPage'))
const ProximamentePage = lazy(() => import('./ProximamentePage'))
const CarritoPage = lazy(() => import('./CarritoPage'))
const CompraOkPage = lazy(() => import('./CompraOkPage'))
const BodegasPage = lazy(() => import('./BodegasPage'))
const NuevaBodegaPage = lazy(() => import('./NuevaBodegaPage'))
const CuentaPlanSeller = lazy(() => import('./CuentaPlanSeller'))
const PlanActualizadoPage = lazy(() => import('./PlanActualizadoPage'))
const PedidosPage = lazy(() => import('./PedidosPage'))
const PedidoDetallePage = lazy(() => import('./PedidoDetallePage'))
const RecoleccionSellerPage = lazy(() => import('./RecoleccionSellerPage'))
const EncargosSellerPage = lazy(() => import('./EncargosSellerPage'))
const EtiquetasPage = lazy(() => import('@/features/etiquetas/EtiquetasPage'))
const TiendaPage = lazy(() => import('@/features/aparienciaTienda/TiendaPage'))
const ContenidoListaPage = lazy(() => import('@/features/contenido/ContenidoListaPage'))
const ContenidoFormPage = lazy(() => import('@/features/contenido/ContenidoFormPage'))
const ImportarProductosPage = lazy(() => import('@/features/importarProductos/ImportarProductosPage'))
const RutaNoEncontradaPage = lazy(() => import('./RutaNoEncontradaPage'))

function SpinnerRuta() {
  return (
    <div className="flex min-h-[40vh] items-center justify-center">
      <div
        className="size-8 animate-spin rounded-full border-2"
        style={{ borderColor: 'var(--hc-border)', borderTopColor: 'var(--hc-accent)' }}
      />
    </div>
  )
}

function LazyPage({ children }: { children: ReactNode }) {
  return <Suspense fallback={<SpinnerRuta />}>{children}</Suspense>
}

function page(Comp: ComponentType) {
  return (
    <LazyPage>
      <Comp />
    </LazyPage>
  )
}

/**
 * `productos/:id` era un detalle de maqueta («No encontramos ese producto», datos de «Tienda QA2»). La pantalla real de un
 * producto del negocio es `productos/:id/editar`, la misma a la que llega la lista de Productos.
 */
function RedirigirAProductoReal() {
  const ruta = useSellerRuta()
  const { id = '' } = useParams()
  return <Navigate to={ruta(`productos/${encodeURIComponent(id)}/editar`)} replace />
}

/**
 * Árbol de rutas PYME / Negocio Plus. Va en función (como `rutasCajaRelativas`) para poder comprobar en pruebas qué
 * pantalla recibe cada ruta, sin montar el panel. `extra` cuelga Equipo o Sucursales.
 */
// eslint-disable-next-line react-refresh/only-export-components -- función de rutas (no es un componente): la prueba la usa sin montar el panel
export function rutasVendedor(ruta: (segmento?: string) => string, extra?: ReactNode) {
  return (
    <>
      <Route element={<SellerShell />}>
        <Route index element={page(MenuPage)} />
        <Route path="productos" element={page(ProductosPage)} />
        <Route path="productos/nuevo" element={page(ElegirTipoProductoPage)} />
        <Route path="productos/nuevo/catalogo" element={page(ProductoFormPage)} />
        <Route path="productos/nuevo/personalizado" element={<LazyPage><ProductoFormPage personalizado /></LazyPage>} />
        <Route path="reportes" element={page(ReportesPage)} />
        <Route path="tienda" element={page(TiendaPublicaPage)} />
        <Route path="opciones" element={page(OpcionesPage)} />
        <Route path="recoleccion" element={page(RecoleccionSellerPage)} />
        <Route path="encargos" element={page(EncargosSellerPage)} />
        {contenidoActivo() && <Route path="contenido" element={page(ContenidoListaPage)} />}
        {etiquetasActivo() && <Route path="etiquetas" element={page(EtiquetasPage)} />}
        <Route path="apariencia" element={page(TiendaPage)} />
        {importarProductosActivo() && <Route path="productos/importar" element={page(ImportarProductosPage)} />}
        <Route path="*" element={<LazyPage><RutaNoEncontradaPage inicio={ruta()} ayuda={ruta('ayuda')} /></LazyPage>} />
      </Route>
      {/* Sin el interruptor, `productos/importar` no es una pantalla: vuelve a la lista (y no cae en `productos/:id`). */}
      {!importarProductosActivo() && <Route path="productos/importar" element={<Navigate to={ruta('productos')} replace />} />}
      {/* Rutas viejas «Mi dinero» y «Tu plan»: ahora son pestañas de «Mi dinero y plan» (correos y avisos siguen sirviendo). */}
      <Route path="cobro" element={<RedirigirCuentaPlan base={ruta()} origen="cobro" />} />
      <Route path="plan" element={<RedirigirCuentaPlan base={ruta()} origen="plan" />} />
      <Route path="login" element={<Navigate to="/login" replace />} />
      <Route path="registro" element={<Navigate to="/registro" replace />} />
      {rutasCajaRelativas()}
      <Route element={<SellerShell sinNav />}>
        <Route path="productos/:id" element={<RedirigirAProductoReal />} />
        <Route path="productos/:id/editar" element={page(ProductoFormPage)} />
        <Route path="productos/:id/eliminar" element={page(EliminarProductoPage)} />
        <Route path="carrito" element={page(CarritoPage)} />
        <Route path="compra-ok" element={page(CompraOkPage)} />
        <Route path="perfil" element={<Navigate to={rutaTiendaConPestana(ruta(), 'perfil')} replace />} />
        <Route path="notificaciones" element={page(NotificacionesPage)} />
        <Route path="telegram" element={page(TelegramVincularPage)} />
        <Route path="dinero-y-plan" element={page(CuentaPlanSeller)} />
        <Route path="cobro/nuevo" element={page(AgregarMetodoCobroPage)} />
        <Route path="ayuda" element={page(AyudaPage)} />
        <Route path="consultas" element={page(ConsultasPage)} />
        <Route path="proximamente" element={page(ProximamentePage)} />
        <Route path="bodegas" element={page(BodegasPage)} />
        <Route path="bodegas/nueva" element={page(NuevaBodegaPage)} />
        <Route path="negocio" element={<Navigate to={rutaTiendaConPestana(ruta(), 'negocio')} replace />} />
        <Route path="plan/actualizado" element={page(PlanActualizadoPage)} />
        <Route path="pedidos" element={page(PedidosPage)} />
        <Route path="pedidos/:id" element={page(PedidoDetallePage)} />
        {contenidoActivo() && <Route path="contenido/nuevo" element={page(ContenidoFormPage)} />}
        {contenidoActivo() && <Route path="contenido/:id/editar" element={page(ContenidoFormPage)} />}
        {extra}
      </Route>
    </>
  )
}

/**
 * Rutas compartidas PYME / Negocio Plus. `extra` cuelga Equipo o Sucursales.
 */
export default function SellerRoutes({ extra }: { extra?: ReactNode }) {
  const ruta = useSellerRuta()
  return <Routes>{rutasVendedor(ruta, extra)}</Routes>
}
