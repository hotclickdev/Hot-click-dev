import { RedirigirEmprendimientoATienda } from '@/app/RedirigirConQuery'
import IrALandingNegocios from '@/app/IrALandingNegocios'
import { lazy } from 'react'
import { encontrarV3Activa, navegacionV2Activa, ocasionesActivas, paquetesInventarioActivo } from '@/config/featureFlags'
import { lazyConTextos } from '@/app/lazyConTextos'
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

const ClerkShell = lazyConTextos(() => import('@/components/auth/ClerkShell'))
const SSOCallback = lazyConTextos(() => import('@/pages/SSOCallback'))
const SSOComplete = lazyConTextos(() => import('@/pages/SSOComplete'))
const CuentaSuspendidaPage = lazyConTextos(() => import('@/features/suspension/CuentaSuspendidaPage'))

const InicioPlataforma = lazyConTextos(() => import('@/pages/plataforma/InicioPlataforma'))
const NegociosPlataforma = lazyConTextos(() => import('@/pages/plataforma/NegociosPlataforma'))
const PedidosPlataforma = lazyConTextos(() => import('@/pages/plataforma/PedidosPlataforma'))
const PedidoDetalle = lazyConTextos(() => import('@/pages/plataforma/PedidoDetalle'))
const CompradorPlataforma = lazyConTextos(() => import('@/pages/plataforma/CompradorPlataforma'))
const ModeracionPlataforma = lazyConTextos(() => import('@/pages/plataforma/ModeracionPlataforma'))
const DineroPlataforma = lazyConTextos(() => import('@/pages/plataforma/DineroPlataforma'))
const FacturasNegociosPlataforma = lazyConTextos(() => import('@/pages/plataforma/FacturasNegociosPlataforma'))
const OperacionPlataforma = lazyConTextos(() => import('@/pages/plataforma/OperacionPlataforma'))
const PaquetesInventarioPlataforma = lazyConTextos(() => import('@/pages/plataforma/paquetes/PaquetesInventarioPlataforma'))
const RutasReparto = lazyConTextos(() => import('@/pages/plataforma/RutasReparto'))
const SeguridadPlataforma = lazyConTextos(() => import('@/pages/plataforma/SeguridadPlataforma'))
const IaPlataforma = lazyConTextos(() => import('@/pages/plataforma/IaPlataforma'))
const ReglasPlataforma = lazyConTextos(() => import('@/pages/plataforma/ReglasPlataforma'))
const ContadorPlataforma = lazyConTextos(() => import('@/pages/plataforma/ContadorPlataforma'))
const CrmPlataforma = lazyConTextos(() => import('@/pages/plataforma/CrmPlataforma'))
// CRM fase 0–1: chunk propio (Refine + piezas shadcn/Tremor) que solo baja al entrar.
const CrmLayout = lazyConTextos(() => import('@/features/crm/CrmLayout'))
const CrmCompras = lazyConTextos(() => import('@/features/crm/CrmCompras'))
const CrmComprador = lazyConTextos(() => import('@/features/crm/CrmComprador'))
const CrmNegocio = lazyConTextos(() => import('@/features/crm/CrmNegocio'))
const ControlPlataforma = lazyConTextos(() => import('@/pages/plataforma/ControlPlataforma'))
const CuentaPlataforma = lazyConTextos(() => import('@/pages/plataforma/CuentaPlataforma'))
const TiendaRapidaPage = lazyConTextos(() => import('@/pages/plataforma/TiendaRapidaPage'))
// `lazy` directo solo en páginas cuyos textos van en el JS inicial (`textosEsInicio`); las demás, `lazyConTextos`.
const HomePage = lazy(() => import('@/pages/HomePage'))
const VisitanteDeprecatedRedirect = lazyConTextos(() => import('@/prototipo/visitante/visitanteDeprecado'))
const EmprendedorArea = lazyConTextos(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.EmprendedorArea })))
const PymeArea = lazyConTextos(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.PymeArea })))
const NegocioPlusArea = lazyConTextos(() => import('@/app/FigmaSellerGate').then((m) => ({ default: m.NegocioPlusArea })))
const ProductsPage = lazy(() => import('@/pages/ProductsPage'))
const DescubriPage = lazyConTextos(() => import('@/pages/DescubriPage'))
const OcasionPage = lazyConTextos(() => import('@/pages/ocasion/OcasionPage'))
const OcasionesProductoPlataforma = lazyConTextos(() => import('@/pages/plataforma/OcasionesProductoPlataforma'))
const CategoriasPage = lazyConTextos(() => import('@/pages/buscar/CategoriasPage'))
const CategoriaPage = lazyConTextos(() => import('@/pages/categoria/CategoriaPage'))
const MarcaPage = lazyConTextos(() => import('@/pages/marca/MarcaPage'))
const BusquedaFotoPage = lazyConTextos(() => import('@/pages/buscar/BusquedaFotoPage'))
const ProductDetailPage = lazy(() => import('@/pages/ProductDetailPage'))
const CartPage = lazyConTextos(() => import('@/pages/CartPage'))
const ProfilePage = lazyConTextos(() => import('@/pages/ProfilePage'))
const LogoutPage = lazyConTextos(() => import('@/pages/LogoutPage'))
const MisPedidosPage = lazyConTextos(() => import('@/pages/MisPedidosPage'))
const DetallePedidoPage = lazyConTextos(() => import('@/pages/DetallePedidoPage'))
const WishlistPage = lazyConTextos(() => import('@/pages/WishlistPage'))

const LoginPage = lazyConTextos(() => import('@/pages/LoginPage'))
const RegisterPage = lazyConTextos(() => import('@/pages/RegisterPage'))
const RecuperarContrasenaPage = lazyConTextos(() => import('@/pages/auth/recuperar/RecuperarContrasenaPage'))
const AceptarInvitacionEquipoPage = lazyConTextos(() => import('@/pages/auth/AceptarInvitacionEquipoPage'))
const NosotrosPage = lazyConTextos(() => import('@/pages/NosotrosPage'))
const AyudaPage = lazyConTextos(() => import('@/pages/AyudaPage'))
const ContactoPage = lazyConTextos(() => import('@/pages/ContactoPage'))
const InformacionPage = lazyConTextos(() => import('@/pages/InformacionPage'))
const PrivacidadPage = lazyConTextos(() => import('@/pages/PrivacidadPage'))
const TerminosPage = lazyConTextos(() => import('@/pages/TerminosPage'))
const DevolucionesPage = lazyConTextos(() => import('@/pages/DevolucionesPage'))
const EnviosPage = lazyConTextos(() => import('@/pages/EnviosPage'))
const AcuerdoVendedoresPage = lazyConTextos(() => import('@/pages/AcuerdoVendedoresPage'))
const CookiesPage = lazyConTextos(() => import('@/pages/CookiesPage'))

const CheckoutPage = lazyConTextos(() => import('@/pages/CheckoutPage'))
const PaymentStatusPage = lazyConTextos(() => import('@/pages/PaymentStatusPage'))
const RecuperarCarritoPage = lazyConTextos(() => import('@/pages/RecuperarCarritoPage'))
const ServiciosHotPage = lazyConTextos(() => import('@/pages/ServiciosHotPage'))
const NotFoundPage = lazyConTextos(() => import('@/pages/NotFoundPage'))
const SinConexionPage = lazyConTextos(() => import('@/pages/SinConexionPage'))
const CotizacionPublicaPage = lazyConTextos(() => import('@/pages/CotizacionPublicaPage'))
const EncargoPublicPage = lazyConTextos(() => import('@/pages/EncargoPublicPage'))
const SeguimientoPedidoPage = lazyConTextos(() => import('@/pages/SeguimientoPedidoPage'))
const EmpresaSelectionPage = lazyConTextos(() => import('@/pages/EmpresaSelectionPage'))
const BlogPage = lazyConTextos(() => import('@/pages/BlogPage'))
const BlogPostPage = lazyConTextos(() => import('@/pages/BlogPostPage'))
const ContenidoPage = lazyConTextos(() => import('@/pages/ContenidoPage'))
const SectorLandingPage = lazyConTextos(() => import('@/pages/seo/SectorLandingPage'))
const ProvinciaLandingPage = lazyConTextos(() => import('@/pages/seo/ProvinciaLandingPage'))
const ModeSelector = lazyConTextos(() => import('@/pages/auth/ModeSelector'))
const POSPagoPage = lazyConTextos(() => import('@/pages/pos/POSPagoPage'))
const RetiroPedidoPage = lazyConTextos(() => import('@/pages/pos/RetiroPedidoPage'))
const RepartidorPage = lazyConTextos(() => import('@/pages/RepartidorPage'))
const SelfCheckoutPage = lazyConTextos(() => import('@/pages/SelfCheckoutPage'))
const RegistrarNegocioPage = lazyConTextos(() => import('@/pages/RegistrarNegocioPage'))
const RegistroEmpresaPage = lazyConTextos(() => import('@/pages/RegistroEmpresaPage'))
const ActivarPlanPage = lazyConTextos(() => import('@/pages/registro-empresa/ActivarPlanPage'))
const TiendaLayout = lazyConTextos(() => import('@/pages/tienda/TiendaLayout'))
const TiendaHomePage = lazyConTextos(() => import('@/pages/tienda/TiendaHomePage'))
const TiendaProductoPage = lazyConTextos(() => import('@/pages/tienda/TiendaProductoPage'))
const TiendaCarritoPage = lazyConTextos(() => import('@/pages/tienda/TiendaCarritoPage'))
const TiendaCheckoutPage = lazyConTextos(() => import('@/pages/tienda/TiendaCheckoutPage'))
const TiendaSuccessPage = lazyConTextos(() => import('@/pages/tienda/TiendaSuccessPage'))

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
      {ocasionesActivas() && <Route path="/ocasion/:slug" element={<OcasionPage />} />}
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
        {ocasionesActivas() && <Route path="ocasiones" element={<OcasionesProductoPlataforma />} />}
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
