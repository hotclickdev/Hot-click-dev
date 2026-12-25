import { RedirigirEmprendimientoATienda } from '@/app/RedirigirConQuery'
import IrALandingNegocios from '@/app/IrALandingNegocios'
import { lazy } from 'react'
import { encontrarV3Activa, navegacionV2Activa, paquetesInventarioActivo } from '@/config/featureFlags'
import { Routes, Route, Navigate } from 'react-router-dom'
import { ProtectedRoute, AdminHomeRoute } from '@/app/routeGuards'
import AdminRoleSwitch from '@/app/AdminRoleSwitch'
import PrototipoRedirect from '@/app/PrototipoRedirect'
import { CajaAcceso, hijosCaja } from '@/app/CajaShell'
import PlataformaAcceso from '@/app/PlataformaAcceso'
import SuspensionRedirect from '@/features/suspension/SuspensionRedirect'
import { RUTA_CUENTA_SUSPENDIDA } from '@/features/suspension/suspensionImpaga'
import { RequiereClerk } from '@/components/auth/ClerkDisponible'

// La clave de Clerk se resuelve en runtime dentro de ClerkShell (static/ va sin VITE_*).
const RUTAS_LANDING_RETIRADAS = ['/vender', '/planes', '/emprende', '/para-emprendedores', '/para-pymes', '/negocio-plus-plan']

const ClerkShell = lazy(() => import('@/components/auth/ClerkShell'))
const SSOCallback = lazy(() => import('@/pages/SSOCallback'))
const SSOComplete = lazy(() => import('@/pages/SSOComplete'))
const CuentaSuspendidaPage = lazy(() => import('@/features/suspension/CuentaSuspendidaPage'))

const InicioPlataforma = lazy(() => import('@/pages/plataforma/InicioPlataforma'))
const NegociosPlataforma = lazy(() => import('@/pages/plataforma/NegociosPlataforma'))
const PedidosPlataforma = lazy(() => import('@/pages/plataforma/PedidosPlataforma'))
const PedidoDetalle = lazy(() => import('@/pages/plataforma/PedidoDetalle'))
const CompradorPlataforma = lazy(() => import('@/pages/plataforma/CompradorPlataforma'))
const ModeracionPlataforma = lazy(() => import('@/pages/plataforma/ModeracionPlataforma'))
const DineroPlataforma = lazy(() => import('@/pages/plataforma/DineroPlataforma'))
const FacturasNegociosPlataforma = lazy(() => import('@/pages/plataforma/FacturasNegociosPlataforma'))
const OperacionPlataforma = lazy(() => import('@/pages/plataforma/OperacionPlataforma'))
const PaquetesInventarioPlataforma = lazy(() => import('@/pages/plataforma/paquetes/PaquetesInventarioPlataforma'))
const RutasReparto = lazy(() => import('@/pages/plataforma/RutasReparto'))
const SeguridadPlataforma = lazy(() => import('@/pages/plataforma/SeguridadPlataforma'))
const IaPlataforma = lazy(() => import('@/pages/plataforma/IaPlataforma'))
const ReglasPlataforma = lazy(() => import('@/pages/plataforma/ReglasPlataforma'))
const ContadorPlataforma = lazy(() => import('@/pages/plataforma/ContadorPlataforma'))
const CrmPlataforma = lazy(() => import('@/pages/plataforma/CrmPlataforma'))
// CRM fase 0–1: chunk propio (Refine + piezas shadcn/Tremor) que solo baja al entrar.
const CrmLayout = lazy(() => import('@/features/crm/CrmLayout'))
const CrmCompras = lazy(() => import('@/features/crm/CrmCompras'))
const CrmComprador = lazy(() => import('@/features/crm/CrmComprador'))
const CrmNegocio = lazy(() => import('@/features/crm/CrmNegocio'))
const ControlPlataforma = lazy(() => import('@/pages/plataforma/ControlPlataforma'))
const CuentaPlataforma = lazy(() => import('@/pages/plataforma/CuentaPlataforma'))
const TiendaRapidaPage = lazy(() => import('@/pages/plataforma/TiendaRapidaPage'))
const HomePage = lazy(() => import('@/pages/HomePage'))
const VisitanteDeprecatedRedirect = lazy(() => import('@/prototipo/visitante/visitanteDeprecado'))
const EmprendedorArea = lazy(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.EmprendedorArea })))
const PymeArea = lazy(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.PymeArea })))
const NegocioPlusArea = lazy(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.NegocioPlusArea })))
const ProductsPage = lazy(() => import('@/pages/ProductsPage'))
const DescubriPage = lazy(() => import('@/pages/DescubriPage'))
const CategoriasPage = lazy(() => import('@/pages/buscar/CategoriasPage'))
const CategoriaPage = lazy(() => import('@/pages/categoria/CategoriaPage'))
const MarcaPage = lazy(() => import('@/pages/marca/MarcaPage'))
const BusquedaFotoPage = lazy(() => import('@/pages/buscar/BusquedaFotoPage'))
const ProductDetailPage = lazy(() => import('@/pages/ProductDetailPage'))
const CartPage = lazy(() => import('@/pages/CartPage'))
const ProfilePage = lazy(() => import('@/pages/ProfilePage'))
const LogoutPage = lazy(() => import('@/pages/LogoutPage'))
const MisPedidosPage = lazy(() => import('@/pages/MisPedidosPage'))
const DetallePedidoPage = lazy(() => import('@/pages/DetallePedidoPage'))
const WishlistPage = lazy(() => import('@/pages/WishlistPage'))

const LoginPage = lazy(() => import('@/pages/LoginPage'))
const RegisterPage = lazy(() => import('@/pages/RegisterPage'))
const RecuperarContrasenaPage = lazy(() => import('@/pages/auth/recuperar/RecuperarContrasenaPage'))
const AceptarInvitacionEquipoPage = lazy(() => import('@/pages/auth/AceptarInvitacionEquipoPage'))
const NosotrosPage = lazy(() => import('@/pages/NosotrosPage'))
const AyudaPage = lazy(() => import('@/pages/AyudaPage'))
const ContactoPage = lazy(() => import('@/pages/ContactoPage'))
const InformacionPage = lazy(() => import('@/pages/InformacionPage'))
const PrivacidadPage = lazy(() => import('@/pages/PrivacidadPage'))
const TerminosPage = lazy(() => import('@/pages/TerminosPage'))
const DevolucionesPage = lazy(() => import('@/pages/DevolucionesPage'))
const EnviosPage = lazy(() => import('@/pages/EnviosPage'))
const AcuerdoVendedoresPage = lazy(() => import('@/pages/AcuerdoVendedoresPage'))
const CookiesPage = lazy(() => import('@/pages/CookiesPage'))

const CheckoutPage = lazy(() => import('@/pages/CheckoutPage'))
const PaymentStatusPage = lazy(() => import('@/pages/PaymentStatusPage'))
const RecuperarCarritoPage = lazy(() => import('@/pages/RecuperarCarritoPage'))
const ServiciosHotPage = lazy(() => import('@/pages/ServiciosHotPage'))
const NotFoundPage = lazy(() => import('@/pages/NotFoundPage'))
const SinConexionPage = lazy(() => import('@/pages/SinConexionPage'))
const CotizacionPublicaPage = lazy(() => import('@/pages/CotizacionPublicaPage'))
const EncargoPublicPage = lazy(() => import('@/pages/EncargoPublicPage'))
const SeguimientoPedidoPage = lazy(() => import('@/pages/SeguimientoPedidoPage'))
const EmpresaSelectionPage = lazy(() => import('@/pages/EmpresaSelectionPage'))
const BlogPage = lazy(() => import('@/pages/BlogPage'))
const BlogPostPage = lazy(() => import('@/pages/BlogPostPage'))
const ContenidoPage = lazy(() => import('@/pages/ContenidoPage'))
const SectorLandingPage = lazy(() => import('@/pages/seo/SectorLandingPage'))
const ProvinciaLandingPage = lazy(() => import('@/pages/seo/ProvinciaLandingPage'))
const ModeSelector = lazy(() => import('@/pages/auth/ModeSelector'))
const POSPagoPage = lazy(() => import('@/pages/pos/POSPagoPage'))
const RetiroPedidoPage = lazy(() => import('@/pages/pos/RetiroPedidoPage'))
const RepartidorPage = lazy(() => import('@/pages/RepartidorPage'))
const SelfCheckoutPage = lazy(() => import('@/pages/SelfCheckoutPage'))
const RegistrarNegocioPage = lazy(() => import('@/pages/RegistrarNegocioPage'))
const RegistroEmpresaPage = lazy(() => import('@/pages/RegistroEmpresaPage'))
const ActivarPlanPage = lazy(() => import('@/pages/registro-empresa/ActivarPlanPage'))
const TiendaLayout = lazy(() => import('@/pages/tienda/TiendaLayout'))
const TiendaHomePage = lazy(() => import('@/pages/tienda/TiendaHomePage'))
const TiendaProductoPage = lazy(() => import('@/pages/tienda/TiendaProductoPage'))
const TiendaCarritoPage = lazy(() => import('@/pages/tienda/TiendaCarritoPage'))
const TiendaCheckoutPage = lazy(() => import('@/pages/tienda/TiendaCheckoutPage'))
const TiendaSuccessPage = lazy(() => import('@/pages/tienda/TiendaSuccessPage'))

/**
 * Home `/` = marketplace de producción (Compra · Vende · Emprende).
 * `/visitante/*` deprecado (P1-08 opción A): redirige al marketplace real.
 * `/prototipo/*` redirige a prefijos por rol.
 */
export default function AppRoutes() {
  return (
    <>
    <SuspensionRedirect />
    <Routes>
      <Route path={RUTA_CUENTA_SUSPENDIDA} element={<ProtectedRoute><CuentaSuspendidaPage /></ProtectedRoute>} />
      <Route path="/" element={<HomePage />} />
      <Route path="/visitante" element={<VisitanteDeprecatedRedirect />} />
      <Route path="/visitante/*" element={<VisitanteDeprecatedRedirect />} />
      <Route path="/emprendedor/*" element={<EmprendedorArea />} />
      <Route path="/pyme/*" element={<PymeArea />} />
      <Route path="/negocio-plus/*" element={<NegocioPlusArea />} />
      <Route path="/prototipo" element={<PrototipoRedirect />} />
      <Route path="/prototipo/*" element={<PrototipoRedirect />} />
      <Route path="/productos" element={<ProductsPage />} />
      <Route path="/descubri" element={<DescubriPage />} />
      <Route path="/categorias" element={<CategoriasPage />} />
      <Route path="/categoria/:slug" element={<CategoriaPage />} />
      {encontrarV3Activa() && <Route path="/marca/:id" element={<MarcaPage />} />}
      <Route path="/buscar/foto" element={<BusquedaFotoPage />} />
      <Route path="/productos/:id" element={<ProductDetailPage />} />
      <Route path="/carrito" element={<CartPage />} />
      {/* /logout por URL: antes caía en el 404. Fuera de ProtectedRoute: sin sesión solo redirige. */}
      <Route path="/logout" element={<LogoutPage />} />
      <Route path="/perfil" element={<ProtectedRoute><ProfilePage /></ProtectedRoute>} />
      <Route path="/mis-pedidos" element={<ProtectedRoute><MisPedidosPage /></ProtectedRoute>} />
      <Route path="/mis-pedidos/:id" element={<ProtectedRoute><DetallePedidoPage /></ProtectedRoute>} />
      <Route path="/checkout" element={<CheckoutPage />} />
      <Route path="/wishlist" element={<WishlistPage />} />
      <Route path="/pago/exito" element={<PaymentStatusPage />} />
      <Route path="/pago/cancelado" element={<PaymentStatusPage />} />

      <Route element={<ClerkShell />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/registro" element={<RegisterPage />} />
        <Route path="/sso-callback" element={<RequiereClerk><SSOCallback /></RequiereClerk>} />
        <Route path="/sso-complete" element={<RequiereClerk><SSOComplete /></RequiereClerk>} />
      </Route>
      <Route path="/recuperar-contrasena" element={<RecuperarContrasenaPage />} />
      <Route path="/equipo/invitacion" element={<AceptarInvitacionEquipoPage />} />
      {/* Enlaces viejos con el token en el path: la página lo descarta (capturarTokenDeUrl limpia la barra) */}
      <Route path="/equipo/invitacion/*" element={<AceptarInvitacionEquipoPage />} />
      <Route path="/registro-empresa" element={<RegistroEmpresaPage />} />
      <Route path="/registro-empresa/activar-plan" element={<ActivarPlanPage />} />
      <Route path="/registrar-negocio" element={<ProtectedRoute><RegistrarNegocioPage /></ProtectedRoute>} />
      <Route path="/mode-select" element={<ModeSelector />} />
      <Route path="/seleccionar-negocio" element={<EmpresaSelectionPage />} />
      <Route path="/nosotros" element={<NosotrosPage />} />
      <Route path="/ayuda" element={<AyudaPage />} />
      <Route path="/contacto" element={<ContactoPage />} />
      <Route path="/informacion" element={<InformacionPage />} />
      <Route path="/privacidad" element={<PrivacidadPage />} />
      <Route path="/terminos" element={<TerminosPage />} />
      <Route path="/devoluciones" element={<DevolucionesPage />} />
      <Route path="/envios" element={<EnviosPage />} />
      <Route path="/acuerdo-vendedores" element={<AcuerdoVendedoresPage />} />
      <Route path="/cookies" element={<CookiesPage />} />
      <Route path="/recuperar-carrito/:token" element={<RecuperarCarritoPage />} />
      <Route path="/cotizacion/:token" element={<CotizacionPublicaPage />} />
      <Route path="/encargo/:token" element={<EncargoPublicPage />} />
      <Route path="/seguimiento/:token" element={<SeguimientoPedidoPage />} />
      <Route path="/tienda-rapida/:token" element={<TiendaRapidaPage />} />
      <Route path="/servicios" element={<ServiciosHotPage />} />
      <Route path="/servicios/buscar-producto" element={<ServiciosHotPage />} />
      <Route path="/servicios/digitalizar-inventario" element={<ServiciosHotPage />} />
      <Route path="/comprar/:slug" element={<SectorLandingPage />} />
      <Route path="/tiendas/:provincia" element={<ProvinciaLandingPage />} />
      <Route path="/blog" element={<BlogPage />} />
      <Route path="/blog/:slug" element={<BlogPostPage />} />
      {navegacionV2Activa() && <Route path="/contenido/:id" element={<ContenidoPage />} />}
      {/* Páginas viejas de planes y /vender: todo va a la landing de negocios (el servidor también da 301). */}
      {RUTAS_LANDING_RETIRADAS.map((ruta) => <Route key={ruta} path={ruta} element={<IrALandingNegocios />} />)}
      {/* Directorio público desactivado: /negocios y /emprendimientos vuelven al inicio (las tiendas siguen en /tienda/:slug). */}
      <Route path="/negocios" element={<Navigate to="/" replace />} />
      <Route path="/emprendimientos" element={<Navigate to="/" replace />} />
      <Route path="/emprendimientos/:slug" element={<RedirigirEmprendimientoATienda />} />

      <Route path="/plataforma" element={<PlataformaAcceso />}>
        <Route index element={<InicioPlataforma />} />
        <Route path="negocios" element={<NegociosPlataforma />} />
        <Route path="negocios/:id" element={<NegociosPlataforma />} />
        <Route path="pedidos" element={<PedidosPlataforma />} />
        <Route path="pedidos/:id" element={<PedidoDetalle />} />
        <Route path="compradores/:id" element={<CompradorPlataforma />} />
        <Route path="moderacion" element={<ModeracionPlataforma />} />
        <Route path="moderacion/reportes" element={<ModeracionPlataforma />} />
        <Route path="moderacion/imagenes" element={<ModeracionPlataforma />} />
        <Route path="dinero" element={<DineroPlataforma />} />
        <Route path="dinero/:vista" element={<DineroPlataforma />} />
        <Route path="facturas-negocios" element={<FacturasNegociosPlataforma />} />
        <Route path="crm" element={<CrmLayout />}>
          <Route index element={<CrmPlataforma />} />
          <Route path="compras" element={<CrmCompras />} />
          <Route path="compradores/:id" element={<CrmComprador />} />
          <Route path="negocios/:id" element={<CrmNegocio />} />
        </Route>
        <Route path="control" element={<ControlPlataforma />} />
        <Route path="cuenta" element={<CuentaPlataforma />} />
        <Route path="operacion" element={<OperacionPlataforma />} />
        <Route path="operacion/:vista" element={<OperacionPlataforma />} />
        <Route path="rutas" element={<RutasReparto />} />
        {paquetesInventarioActivo() && <Route path="paquetes" element={<PaquetesInventarioPlataforma />} />}
        <Route path="seguridad" element={<SeguridadPlataforma />} />
        <Route path="ia" element={<IaPlataforma />} />
        <Route path="reglas" element={<ReglasPlataforma />} />
        <Route path="contador" element={<ContadorPlataforma />} />
      </Route>

      <Route path="/caja" element={<CajaAcceso />}>
        {hijosCaja()}
      </Route>

      <Route path="/admin/*" element={<AdminRoleSwitch />}>
        <Route index element={<AdminHomeRoute />} />
        <Route path="*" element={<Navigate to="/admin" replace />} />
      </Route>

      <Route path="/pos/pago/:token" element={<POSPagoPage />} />
      <Route path="/r/:token" element={<RetiroPedidoPage />} />
      <Route path="/repartidor/:token" element={<RepartidorPage />} />
      <Route path="/checkout/qr/:token" element={<SelfCheckoutPage />} />
      <Route path="/tienda/:slug" element={<TiendaLayout />}>
        <Route index element={<TiendaHomePage />} />
        <Route path="producto/:productoId" element={<TiendaProductoPage />} />
        <Route path="carrito" element={<TiendaCarritoPage />} />
        <Route path="checkout" element={<TiendaCheckoutPage />} />
        <Route path="checkout/exito" element={<TiendaSuccessPage />} />
      </Route>
      <Route path="/404" element={<NotFoundPage />} />
      <Route path="/sin-conexion" element={<SinConexionPage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
    </>
  )
}
