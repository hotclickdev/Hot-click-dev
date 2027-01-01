import { type ReactNode } from 'react'
import { Navigate, Outlet, useLocation, useParams } from 'react-router-dom'
import { lazyConTextos } from '@/app/lazyConTextos'
import useAuthStore, { ADMIN_ROLES } from '@/store/authStore'
import { PageLoader } from '@/components/ui/Spinner'
import useTenantStore from '@/store/tenantStore'
import { esUsuarioSistema, esStaffPlataforma } from '@/utils/sistemaUser'
import { rutaNuevoProductoSeller } from '@/prototipo/compartido/rutaNuevoProductoSeller'
import { useSesionViva } from '@/app/useSesionViva'
import { rutaLoginConRetorno } from '@/utils/authRedirect'

const AdminDashboard = lazyConTextos(() => import('@/pages/admin/AdminDashboard'))
const SistemaInicio = lazyConTextos(() => import('@/pages/admin/SistemaInicio'))
const AdminOrders = lazyConTextos(() => import('@/pages/admin/AdminOrders'))
const SistemaVentasPedidos = lazyConTextos(() => import('@/pages/admin/SistemaVentasPedidos'))
const AdminReportes = lazyConTextos(() => import('@/pages/admin/AdminReportes'))
const SistemaReportes = lazyConTextos(() => import('@/pages/admin/SistemaReportes'))
const AdminOfertas = lazyConTextos(() => import('@/pages/admin/AdminOfertas'))
const SistemaPromociones = lazyConTextos(() => import('@/pages/admin/SistemaPromociones'))
const AdminProducts = lazyConTextos(() => import('@/pages/admin/AdminProducts'))
const SistemaProductos = lazyConTextos(() => import('@/pages/admin/SistemaProductos'))
const SistemaProductoForm = lazyConTextos(() => import('@/pages/admin/sistema-productos/SistemaProductoForm'))
const AdminClientes = lazyConTextos(() => import('@/pages/admin/AdminClientes'))
const SistemaClientes = lazyConTextos(() => import('@/pages/admin/SistemaClientes'))
const AdminBlog = lazyConTextos(() => import('@/pages/admin/AdminBlog'))
const SistemaPosts = lazyConTextos(() => import('@/pages/admin/SistemaPosts'))

type ConHijos = { children: ReactNode }

/**
 * Exige sesión viva; si no, redirige a `/login` con retorno a esta ruta.
 */
export function ProtectedRoute({ children }: ConHijos) {
  const sesion = useSesionViva()
  const location = useLocation()
  if (sesion === 'viva') return children
  if (sesion === 'renovando') return <PageLoader />
  const from = `${location.pathname}${location.search}`
  return <Navigate to={rutaLoginConRetorno(from)} replace state={{ from }} />
}

/**
 * Exige rol admin. Con `itOnly`, además exige operador de plataforma (ADMIN + staff).
 */
export function AdminRoute({ children, itOnly = false }: ConHijos & { itOnly?: boolean }) {
  const userRole = useAuthStore((s) => s.userRole)
  const sesion = useSesionViva()
  const location = useLocation()
  if (sesion === 'renovando') return <PageLoader />
  if (sesion === 'sin-sesion') {
    return <Navigate to={rutaLoginConRetorno(`${location.pathname}${location.search}`)} replace />
  }
  const isAdmin = ADMIN_ROLES.has(userRole ?? '')
  if (!isAdmin) return <Navigate to="/" replace />
  if (itOnly && !esStaffPlataforma(userRole)) return <Navigate to="/admin" replace />
  return children
}

/**
 * Outlet para operadores de plataforma (ADMIN + staff con global.*).
 * El resto vuelve a `/admin`.
 */
export function ITOnlyGuard() {
  const userRole = useAuthStore((s) => s.userRole)
  if (!esStaffPlataforma(userRole)) return <Navigate to="/admin" replace />
  return <Outlet />
}

/**
 * Rutas IT gated por un permiso global.*. ADMIN pasa siempre.
 */
export function PermisoGuard({ permiso }: { permiso: string }) {
  const userRole = useAuthStore((s) => s.userRole)
  const permissions = useAuthStore((s) => s.permissions)
  if (userRole === 'ADMIN' || permissions.includes(permiso)) return <Outlet />
  return <Navigate to="/admin" replace />
}

/** Rutas IT exclusivas de superadmin (security, flags, usuarios…). */
export function SuperAdminGuard() {
  const userRole = useAuthStore((s) => s.userRole)
  if (userRole !== 'ADMIN') return <Navigate to="/admin" replace />
  return <Outlet />
}

/** Inicio: dashboard IT, Sistema para el dueño. */
export function AdminHomeRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaInicio /> : <AdminDashboard />
}

export function AdminPedidosRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaVentasPedidos /> : <AdminOrders />
}

export function AdminReportesRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaReportes /> : <AdminReportes />
}

export function AdminPromocionesRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaPromociones /> : <AdminOfertas />
}

export function AdminProductosRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaProductos /> : <AdminProducts />
}

export function SistemaProductoFormRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  const { pathname } = useLocation()
  const planNombre = useTenantStore((s) => s.planNombre)
  if (!esUsuarioSistema(userRole)) return <Navigate to="/admin/productos" replace />
  if (pathname.endsWith('/productos/nuevo')) {
    return <Navigate to={rutaNuevoProductoSeller(planNombre)} replace />
  }
  return <SistemaProductoForm />
}

export function AdminClientesRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaClientes /> : <AdminClientes />
}

export function AdminBlogRoute() {
  const userRole = useAuthStore((s) => s.userRole)
  return esUsuarioSistema(userRole) ? <SistemaPosts /> : <AdminBlog />
}

export function RedirectSiSistema({ to, children }: { to: string; children: ReactNode }) {
  const userRole = useAuthStore((s) => s.userRole)
  if (esUsuarioSistema(userRole)) return <Navigate to={to} replace />
  return children
}

export function RedirectTiendaAEmpresa() {
  const { id } = useParams()
  return <Navigate to={id ? `/admin/empresas/${id}` : '/admin/empresas'} replace />
}
