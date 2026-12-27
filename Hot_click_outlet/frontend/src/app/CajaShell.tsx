import { Suspense, type ReactNode } from 'react'
import { Navigate, Outlet, Route, useLocation } from 'react-router-dom'
import { lazyConTextos } from '@/app/lazyConTextos'
import AdminErrorBoundary from '@/app/AdminErrorBoundary'
import useAuthStore from '@/store/authStore'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import { useBaseCaja } from '@/pages/admin/pos/baseCaja'
import { isTokenAlive } from '@/utils/authToken'
import { ROLES_POS, esStaffPlataforma, esUsuarioSistema } from '@/utils/sistemaUser'

// QA 30-nov, M4: la caja no va en el JS inicial del marketplace.
const POSShell = lazyConTextos(() => import('@/layouts/POSShell'))

const AdminPOS = lazyConTextos(() => import('@/pages/admin/pos/AdminPOS'))
const AdminPOSHistorial = lazyConTextos(() => import('@/pages/admin/pos/AdminPOSHistorial'))

function SpinnerCaja() {
  return (
    <div className="flex min-h-dvh items-center justify-center bg-hc-bg">
      <div
        className="size-8 animate-spin rounded-full border-2"
        style={{ borderColor: 'var(--hc-border)', borderTopColor: 'var(--hc-accent)' }}
      />
    </div>
  )
}

/** El cuadre ya no es una pantalla: el cierre de turno vive en el POS. Los enlaces viejos van al POS. */
function IrAlPos() {
  return <Navigate to={useBaseCaja()} replace />
}

function Pagina({ children }: { children: ReactNode }) {
  return <Suspense fallback={<SpinnerCaja />}>{children}</Suspense>
}

/** Caja fuera de `/admin`. Vendedores y roles de caja; la plataforma no entra. */
export function CajaAcceso() {
  const { pathname, search } = useLocation()
  const token = useAuthStore((s) => s.token)
  const rol = useAuthStore((s) => s.userRole) ?? ''

  if (!isTokenAlive(token)) {
    return <Navigate to={rutaLoginConRetorno(`${pathname}${search}`)} replace />
  }
  if (esStaffPlataforma(rol)) return <Navigate to="/admin" replace />
  if (!esUsuarioSistema(rol) && !ROLES_POS.has(rol)) return <Navigate to="/" replace />

  return (
    <AdminErrorBoundary>
      <Suspense fallback={<SpinnerCaja />}>
        <POSShell>
          <Suspense fallback={<SpinnerCaja />}>
            <Outlet />
          </Suspense>
        </POSShell>
      </Suspense>
    </AdminErrorBoundary>
  )
}

export function hijosCaja() {
  return [
    <Route key="venta" index element={<Pagina><AdminPOS /></Pagina>} />,
    <Route key="cuadre" path="caja" element={<IrAlPos />} />,
    <Route key="historial" path="historial" element={<Pagina><AdminPOSHistorial /></Pagina>} />,
  ]
}

/** `pos` y `pos/historial` bajo el prefijo del plan; `pos/caja` redirige al POS. */
export function rutasCajaRelativas() {
  return (
    <Route path="pos" element={<CajaAcceso />}>
      {hijosCaja()}
    </Route>
  )
}
