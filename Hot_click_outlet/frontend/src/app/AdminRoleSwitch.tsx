import { Suspense } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { lazyConTextos } from '@/app/lazyConTextos'
import useAuthStore, { ADMIN_ROLES } from '@/store/authStore'
import AdminErrorBoundary from '@/app/AdminErrorBoundary'
import { useSesionViva } from '@/app/useSesionViva'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import { ROLES_POS, esUsuarioSistema, esStaffPlataforma } from '@/utils/sistemaUser'
import { adminAVendedor, vendedorSeQuedaEnAdmin } from '@/app/rolPaths'
import { useTenantPlanListo } from '@/app/useTenantPlanListo'
import { rutaSinAccesoAlPanel } from '@/utils/adminDosPasos'
import { destinoPlataformaDesdeAdmin } from '@/pages/plataforma/normalizar'

// QA 30-nov, M4: el layout del panel no va en el JS inicial del marketplace.
const AdminLayout = lazyConTextos(() => import('@/layouts/AdminLayout'))

function SpinnerRuta() {
  return (
    <div className="flex min-h-dvh items-center justify-center bg-hc-bg">
      <div
        className="size-8 animate-spin rounded-full border-2"
        style={{ borderColor: 'var(--hc-border)', borderTopColor: 'var(--hc-accent)' }}
      />
    </div>
  )
}

/**
 * `/admin/*`: Super Admin (plataforma) en AdminLayout.
 * El vendedor va al prefijo de su plan. La caja vive en ese prefijo o en `/caja`.
 * ADMIN no opera rutas de tienda.
 */
export default function AdminRoleSwitch() {
  const sesion = useSesionViva()
  const userRole = useAuthStore((s) => s.userRole)
  const cuentaElevada = useAuthStore((s) => s.cuentaElevada)
  const { pathname, search } = useLocation()
  const { planNombre, esperando } = useTenantPlanListo()

  if (sesion === 'renovando') return <SpinnerRuta />
  if (sesion === 'sin-sesion') {
    return <Navigate to={rutaLoginConRetorno(`${pathname}${search}`)} replace />
  }
  const rol = userRole ?? ''
  const isAdmin = ADMIN_ROLES.has(rol)
  if (!isAdmin && !ROLES_POS.has(rol)) return <Navigate to={rutaSinAccesoAlPanel(cuentaElevada)} replace />

  if (ROLES_POS.has(rol) && !esUsuarioSistema(rol) && pathname.startsWith('/admin')) {
    const sub = pathname.startsWith('/admin/pos') ? pathname.slice('/admin/pos'.length) : ''
    return <Navigate to={`/caja${sub}${search}`} replace />
  }

  if (esStaffPlataforma(rol) && pathname.startsWith('/admin')) {
    return <Navigate to={`${destinoPlataformaDesdeAdmin(pathname)}${search}`} replace />
  }

  if (esUsuarioSistema(rol) && !vendedorSeQuedaEnAdmin(pathname)) {
    if (esperando) return <SpinnerRuta />
    const dest = adminAVendedor(pathname, search, planNombre)
    if (dest) return <Navigate to={dest} replace />
  }

  return (
    <AdminErrorBoundary>
      <Suspense fallback={<SpinnerRuta />}>
        <AdminLayout>
          <Outlet />
        </AdminLayout>
      </Suspense>
    </AdminErrorBoundary>
  )
}
