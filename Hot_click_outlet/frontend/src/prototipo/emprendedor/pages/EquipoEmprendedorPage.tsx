import { PLAN_EMPRENDEDOR } from '@/prototipo/compartido/plan'
import { SellerPlanProvider } from '@/prototipo/compartido/SellerPlanContext'
import EquipoPage from '@/prototipo/pyme/EquipoPage'

/** Mi Equipo en el plan Emprendedor: la misma pantalla que PyME, con las rutas de `/emprendedor`. */
export default function EquipoEmprendedorPage() {
  return (
    <SellerPlanProvider plan={PLAN_EMPRENDEDOR}>
      <EquipoPage />
    </SellerPlanProvider>
  )
}
