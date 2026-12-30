import { lazy } from 'react'
import { Route } from 'react-router-dom'
import { PLAN_NEGOCIO_PLUS } from '../compartido/plan'
import { SellerPlanProvider } from '../compartido/SellerPlanContext'
import SellerRoutes from '../compartido/SellerRoutes'

const SucursalesPage = lazy(() => import('./SucursalesPage'))
const EquipoPage = lazy(() => import('../pyme/EquipoPage'))

/**
 * Negocio Plus (Figma Planes — Negocio Plus / 305:636+).
 * Reusa SellerShell; diferencial: Sucursales. H-76: también Equipo, la misma pantalla que PyME.
 */
export default function NegocioPlusRoutes() {
  return (
    <SellerPlanProvider plan={PLAN_NEGOCIO_PLUS}>
      <SellerRoutes
        extra={(
          <>
            <Route path="equipo" element={<EquipoPage />} />
            <Route path="sucursales" element={<SucursalesPage />} />
          </>
        )}
      />
    </SellerPlanProvider>
  )
}
