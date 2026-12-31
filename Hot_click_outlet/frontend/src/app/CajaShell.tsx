import { Suspense, type ReactNode } from 'react'
import { Navigate, Outlet, Route, useLocation } from 'react-router-dom'
import { lazyConTextos } from '@/app/lazyConTextos'
import AdminErrorBoundary from '@/app/AdminErrorBoundary'
import useAuthStore from '@/store/authStore'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import { useBaseCaja } from '@/pages/admin/pos/baseCaja'
import { useSesionViva } from '@/app/useSesionViva'
import { puede } from '@/utils/capacidades'
import { rutaPanelPorRol } from '@/utils/planPaths'
import { ROLES_POS, esStaffPlataforma, esUsuarioSistema } from '@/utils/sistemaUser'
import { useTenantPlanListo } from '@/app/useTenantPlanListo'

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

/**
 * Decisión de acceso a la caja, pura para probarla. Además del rol exige la capacidad `pos` del equipo
 * (las mismas `capacidades` que lee `usePuedeSegmento`). Devuelve null para entrar; otro valor es el
 * destino del `<Navigate replace>`. Con `capacidades` null (dueño antiguo) `puede` no recorta: entra como antes.
 */
export function destinoCajaAcceso(input: {
  rol: string
  capacidades: readonly string[] | null
  inicioPanel: string
}): string | null {
  if (esStaffPlataforma(input.rol)) return '/admin'
  if (!esUsuarioSistema(input.rol) && !ROLES_POS.has(input.rol)) return '/'
  if (!puede(input.capacidades, 'pos')) {
    // El inicio del panel no puede volver a la caja (ciclo): si su única entrada era esta pantalla,
    // sigue el destino que ya usa routeGuards para quien no pertenece aquí.
    return input.inicioPanel === '/caja' ? '/' : input.inicioPanel
  }
  return null
}

/** Caja fuera de `/admin`. Vendedores y roles de caja; la plataforma no entra. */
export function CajaAcceso() {
  const { pathname, search } = useLocation()
  const sesion = useSesionViva()
  const rol = useAuthStore((s) => s.userRole) ?? ''
  const capacidades = useAuthStore((s) => s.capacidades)
  const { planNombre, esperando } = useTenantPlanListo()

  if (sesion === 'renovando') return <SpinnerCaja />
  if (sesion === 'sin-sesion') {
    return <Navigate to={rutaLoginConRetorno(`${pathname}${search}`)} replace />
  }
  // Mientras la sesión (plan del negocio) carga, no redirijas: el inicio del panel aún no se sabe.
  if (esperando) return <SpinnerCaja />
  const destino = destinoCajaAcceso({ rol, capacidades, inicioPanel: rutaPanelPorRol(rol, planNombre) })
  if (destino) return <Navigate to={destino} replace />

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
