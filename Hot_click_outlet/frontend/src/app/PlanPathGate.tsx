import { Navigate, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import useAuthStore from '@/store/authStore'
import { ROLES_POS, esUsuarioSistema, esStaffPlataforma } from '@/utils/sistemaUser'
import { useSesionViva } from '@/app/useSesionViva'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import {
  prefijoVendedor,
  rutaConBase,
  segmentoTrasPrefijo,
} from '@/app/rolPaths'
import { useTenantPlanListo } from '@/app/useTenantPlanListo'
import VerificacionCorreoBanner from '@/components/ui/VerificacionCorreoBanner'
import PlanPendienteBanner from '@/components/ui/PlanPendienteBanner'
import CompletaTuNegocio from '@/components/vendedor/CompletaTuNegocio'
import { debeCompletarNegocio } from '@/app/negocioIncompleto'
import { esDuenoNegocio } from '@/utils/rolEquipo'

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
 * El prefijo de URL debe coincidir con el plan. Un PYME no se queda en `/emprendedor`.
 */
export default function PlanPathGate({
  prefijo,
  children,
}: {
  prefijo: string
  children: ReactNode
}) {
  const sesion = useSesionViva()
  const userRole = useAuthStore((s) => s.userRole)
  const empresaId = useAuthStore((s) => s.empresaId)
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const { pathname, search } = useLocation()
  const { planNombre, esperando } = useTenantPlanListo()

  if (sesion === 'renovando') return <SpinnerRuta />
  if (sesion === 'sin-sesion') {
    return <Navigate to={rutaLoginConRetorno(`${pathname}${search}`)} replace />
  }
  if (esStaffPlataforma(userRole)) return <Navigate to="/admin" replace />
  if (ROLES_POS.has(userRole ?? '') && !esUsuarioSistema(userRole)) {
    return <Navigate to="/caja" replace />
  }
  if (!esUsuarioSistema(userRole)) return <Navigate to="/" replace />
  // Vendedor sin negocio (registro a medias): nunca el panel ni un catálogo general.
  if (debeCompletarNegocio(userRole, empresaId)) return <CompletaTuNegocio />
  if (esperando) return <SpinnerRuta />

  const correcto = prefijoVendedor(planNombre)
  if (correcto !== prefijo) {
    const resto = segmentoTrasPrefijo(pathname, prefijo)
    return <Navigate to={`${rutaConBase(correcto, resto)}${search}`} replace />
  }
  return (
    <>
      <VerificacionCorreoBanner />
      {esDuenoNegocio(rolEquipo) && <PlanPendienteBanner rutaPlan={`${prefijo}/plan`} />}
      {children}
    </>
  )
}
