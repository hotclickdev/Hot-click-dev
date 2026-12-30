import { useMemo } from 'react'
import CuentaPlanPage from '@/features/cuentaPlan/CuentaPlanPage'
import useTenantStore from '@/store/tenantStore'
import { RUTA_EMPRENDEDOR } from '../constants'

/** «Mi dinero y plan» del panel Emprendedor. */
export default function CuentaPlanEmprendedor() {
  const planNombre = useTenantStore((s) => s.planNombre)
  const actual = useMemo(() => (planNombre || 'EMPRENDEDOR').toUpperCase(), [planNombre])
  return (
    <CuentaPlanPage
      volverA={`${RUTA_EMPRENDEDOR}/opciones`}
      agregarCobroTo={`${RUTA_EMPRENDEDOR}/opciones/cobro/nuevo`}
      rutaExitoPlan={`${RUTA_EMPRENDEDOR}/opciones/plan/actualizado`}
      planActualApi={actual}
      variante="emp"
    />
  )
}
