import { Navigate, Outlet, useLocation } from 'react-router-dom'
import useAuthStore from '@/store/authStore'
import { puedeSegmento, segmentoBajoBase } from '@/utils/capacidades'
import { useSellerPlan } from './SellerPlanContext'
import VendedorAvisos from '@/app/VendedorAvisos'
import ImpersonacionBanner from '@/components/ImpersonacionBanner'
import MentalModelCoach from '@/components/ui/mentalModel/MentalModelCoach'
import ThemeToggle from '@/components/ui/ThemeToggle'
import NegocioPertenenciaChip from './NegocioPertenenciaChip'
import SellerBottomNav from './SellerBottomNav'
import SellerSidebar from './SellerSidebar'

type Props = {
  sinNav?: boolean
}

/**
 * Shell PYME / Negocio Plus: móvil bottom nav; desktop sidebar.
 * `.hc-seller-theme` sigue html.dark (tokens semánticos).
 */
export default function SellerShell({ sinNav = false }: Props) {
  const { basePath } = useSellerPlan()
  const { pathname } = useLocation()
  const capacidades = useAuthStore((s) => s.capacidades)
  // Empleado que escribe a mano una URL del dueño (Tu plan, Mi dinero, Equipo…): vuelve al inicio del panel.
  if (!puedeSegmento(capacidades, segmentoBajoBase(pathname, basePath))) {
    return <Navigate to={basePath} replace />
  }
  return (
    <div
      className="hc-seller-theme min-h-dvh bg-hc-bg text-hc-text"
      style={{ backgroundColor: 'var(--hc-bg)' }}
    >
      <ImpersonacionBanner />
      <div className="md:flex md:min-h-dvh">
        <SellerSidebar />
        <div className={`min-w-0 flex-1 ${sinNav ? '' : 'pb-16 md:pb-0'}`}>
          <div className="mx-auto max-w-md md:mx-0 md:max-w-none">
            <div className="flex items-center gap-2 px-4 pt-3 md:hidden">
              <div className="min-w-0 flex-1">
                <NegocioPertenenciaChip variante="card" />
              </div>
              <ThemeToggle className="min-h-11 min-w-11 flex shrink-0 items-center justify-center" />
            </div>
            <VendedorAvisos />
            <Outlet />
          </div>
        </div>
      </div>
      {sinNav ? null : (
        <div className="md:hidden">
          <SellerBottomNav />
        </div>
      )}
      <MentalModelCoach />
    </div>
  )
}
