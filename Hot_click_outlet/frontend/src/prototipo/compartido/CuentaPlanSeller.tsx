import CuentaPlanPage from '@/features/cuentaPlan/CuentaPlanPage'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import { mapSellerPlanIdToApi } from './planesPageHelpers'

/** «Mi dinero y plan» del panel PyME / Negocio Plus. */
export default function CuentaPlanSeller() {
  const plan = useSellerPlan()
  const ruta = useSellerRuta()
  return (
    <CuentaPlanPage
      volverA={ruta('opciones')}
      agregarCobroTo={ruta('cobro/nuevo')}
      rutaExitoPlan={ruta('plan/actualizado')}
      planActualApi={mapSellerPlanIdToApi(plan.id)}
      variante="seller"
    />
  )
}
