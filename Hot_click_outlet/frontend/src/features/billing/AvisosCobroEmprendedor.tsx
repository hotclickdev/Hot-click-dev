import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import AvisoMensualidadEmprendedor from '@/components/AvisoMensualidadEmprendedor'
import { esDuenoNegocio } from '@/utils/rolEquipo'
import AvisoMembresiaVender from './AvisoMembresiaVender'
import { membresiaSinPagar } from './membresiaVenta'

/**
 * Cobro del plan en el panel Emprendedor, que no usa AdminLayout: monto y fecha de la mensualidad y, si ya toca
 * pagar (`REQUIERE_MEMBRESIA`), el acceso a «Tu plan». Solo para el dueño: al empleado el servidor le responde 403.
 */
export default function AvisosCobroEmprendedor() {
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const debePagar = membresiaSinPagar(useTenantStore((s) => s.estadoPlan))
  if (!esDuenoNegocio(rolEquipo)) return null
  return (
    <>
      <AvisoMensualidadEmprendedor />
      {debePagar && <AvisoMembresiaVender className="mx-5 my-4" />}
    </>
  )
}
