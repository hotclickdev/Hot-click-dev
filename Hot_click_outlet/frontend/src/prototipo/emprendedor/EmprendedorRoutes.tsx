import { lazy, Suspense, type ComponentType, type ReactNode } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { rutasCajaRelativas } from '@/app/CajaShell'
import { contenidoActivo, etiquetasActivo, importarProductosActivo, temasTiendaActivo } from '@/config/featureFlags'
import EmprendedorShell from './EmprendedorShell'
import { RUTA_EMPRENDEDOR } from './constants'
import { ALIAS_EMPRENDEDOR } from './aliasEmprendedor'

const MenuPage = lazy(() => import('./pages/MenuPage'))
const ProductosPage = lazy(() => import('./pages/ProductosPage'))
const ProductosVacioPage = lazy(() => import('./pages/ProductosVacioPage'))
const AgregarProductoPage = lazy(() => import('./pages/AgregarProductoPage'))
const ElegirTipoProductoPage = lazy(() => import('./pages/ElegirTipoProductoPage'))
const EncargosPage = lazy(() => import('./pages/EncargosPage'))
const RecoleccionPage = lazy(() => import('./pages/RecoleccionPage'))
const EditarProductoPage = lazy(() => import('./pages/EditarProductoPage'))
const ConfirmarEliminacionPage = lazy(() => import('./pages/ConfirmarEliminacionPage'))
const ReportesPage = lazy(() => import('./pages/ReportesPage'))
const TiendaPublicaPage = lazy(() => import('./pages/TiendaPublicaPage'))
const DetalleProductoPage = lazy(() => import('./pages/DetalleProductoPage'))
const CarritoPage = lazy(() => import('./pages/CarritoPage'))
const CompraConfirmadaPage = lazy(() => import('./pages/CompraConfirmadaPage'))
const OpcionesPage = lazy(() => import('./pages/OpcionesPage'))
const PerfilPage = lazy(() => import('./pages/PerfilPage'))
const NotificacionesPage = lazy(() => import('./pages/NotificacionesPage'))
const TelegramPage = lazy(() => import('./pages/TelegramPage'))
const CobroPage = lazy(() => import('./pages/CobroPage'))
const AgregarMetodoCobroPage = lazy(() => import('./pages/AgregarMetodoCobroPage'))
const AyudaPage = lazy(() => import('./pages/AyudaPage'))
const ConsultasHotPage = lazy(() => import('./pages/ConsultasHotPage'))
const ProximamentePage = lazy(() => import('./pages/ProximamentePage'))
const BodegasPage = lazy(() => import('./pages/BodegasPage'))
const NuevaBodegaPage = lazy(() => import('./pages/NuevaBodegaPage'))
const PedidosPage = lazy(() => import('./pages/PedidosPage'))
const DetallePedidoPage = lazy(() => import('./pages/DetallePedidoPage'))
const DatosNegocioPage = lazy(() => import('./pages/DatosNegocioPage'))
const EquipoEmprendedorPage = lazy(() => import('./pages/EquipoEmprendedorPage'))
const PlanesPage = lazy(() => import('./pages/PlanesPage'))
const PlanActualizadoPage = lazy(() => import('./pages/PlanActualizadoPage'))
const NegocioRapidoOnboardingPage = lazy(() => import('./pages/NegocioRapidoOnboardingPage'))
const EtiquetasPage = lazy(() => import('@/features/etiquetas/EtiquetasPage'))
const AparienciaTiendaPage = lazy(() => import('@/features/aparienciaTienda/AparienciaTiendaPage'))
const ContenidoListaPage = lazy(() => import('@/features/contenido/ContenidoListaPage'))
const ContenidoFormPage = lazy(() => import('@/features/contenido/ContenidoFormPage'))
const ImportarProductosPage = lazy(() => import('@/features/importarProductos/ImportarProductosPage'))
const RutaNoEncontradaPage = lazy(() => import('../compartido/RutaNoEncontradaPage'))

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
 * Rutas del prototipo Emprendedor (Figma Page 1, iPhone 11).
 */
export default function EmprendedorRoutes() {
  return (
    <Routes>
      <Route path="login" element={<Navigate to="/login" replace />} />
      <Route path="registro" element={<Navigate to="/registro" replace />} />
      {rutasCajaRelativas()}
      {ALIAS_EMPRENDEDOR.map(({ path, destino }) => (
        <Route key={path} path={path} element={<Navigate to={destino} replace />} />
      ))}
      <Route element={<EmprendedorShell conNav />}>
        <Route index element={page(MenuPage)} />
        <Route path="productos" element={page(ProductosPage)} />
        <Route path="negocio-rapido" element={page(NegocioRapidoOnboardingPage)} />
        <Route path="encargos" element={page(EncargosPage)} />
        <Route path="recoleccion" element={page(RecoleccionPage)} />
        <Route path="productos/vacio" element={page(ProductosVacioPage)} />
        <Route path="productos/nuevo" element={page(ElegirTipoProductoPage)} />
        <Route path="productos/nuevo/catalogo" element={page(AgregarProductoPage)} />
        <Route path="productos/nuevo/personalizado" element={<LazyPage><AgregarProductoPage personalizado /></LazyPage>} />
        <Route path="tienda" element={page(TiendaPublicaPage)} />
        <Route path="reportes" element={page(ReportesPage)} />
        <Route path="opciones" element={page(OpcionesPage)} />
        {contenidoActivo() && <Route path="contenido" element={page(ContenidoListaPage)} />}
        {etiquetasActivo() && <Route path="etiquetas" element={page(EtiquetasPage)} />}
        {temasTiendaActivo() && <Route path="apariencia" element={page(AparienciaTiendaPage)} />}
        {importarProductosActivo() && <Route path="productos/importar" element={page(ImportarProductosPage)} />}
        <Route
          path="*"
          element={<LazyPage><RutaNoEncontradaPage inicio={RUTA_EMPRENDEDOR} ayuda={`${RUTA_EMPRENDEDOR}/opciones/ayuda`} /></LazyPage>}
        />
      </Route>
      <Route element={<EmprendedorShell />}>
        {contenidoActivo() && <Route path="contenido/nuevo" element={page(ContenidoFormPage)} />}
        {contenidoActivo() && <Route path="contenido/:id/editar" element={page(ContenidoFormPage)} />}
        <Route path="productos/:id/editar" element={page(EditarProductoPage)} />
        <Route path="productos/:id/eliminar" element={page(ConfirmarEliminacionPage)} />
        <Route path="tienda/carrito" element={page(CarritoPage)} />
        <Route path="tienda/compra-confirmada" element={page(CompraConfirmadaPage)} />
        <Route path="tienda/:id" element={page(DetalleProductoPage)} />
        <Route path="opciones/perfil" element={page(PerfilPage)} />
        <Route path="opciones/notificaciones" element={page(NotificacionesPage)} />
        <Route path="opciones/telegram" element={page(TelegramPage)} />
        <Route path="opciones/cobro" element={page(CobroPage)} />
        <Route path="opciones/cobro/nuevo" element={page(AgregarMetodoCobroPage)} />
        <Route path="opciones/ayuda" element={page(AyudaPage)} />
        <Route path="opciones/consultas" element={page(ConsultasHotPage)} />
        <Route path="opciones/bodegas" element={page(BodegasPage)} />
        <Route path="opciones/bodegas/nueva" element={page(NuevaBodegaPage)} />
        <Route path="opciones/negocio" element={page(DatosNegocioPage)} />
        <Route path="opciones/equipo" element={page(EquipoEmprendedorPage)} />
        <Route path="opciones/plan" element={page(PlanesPage)} />
        <Route path="opciones/plan/actualizado" element={page(PlanActualizadoPage)} />
        <Route path="proximamente/pedidos" element={<Navigate to={`${RUTA_EMPRENDEDOR}/pedidos`} replace />} />
        <Route path="proximamente/productos" element={<Navigate to={`${RUTA_EMPRENDEDOR}/productos`} replace />} />
        <Route path="proximamente/reportes" element={<Navigate to={`${RUTA_EMPRENDEDOR}/reportes`} replace />} />
        <Route path="proximamente" element={page(ProximamentePage)} />
        <Route path="pedidos" element={page(PedidosPage)} />
      </Route>
      <Route element={<EmprendedorShell sinCabecera />}>
        <Route path="pedidos/:id" element={page(DetallePedidoPage)} />
      </Route>
    </Routes>
  )
}
