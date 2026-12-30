/**
 * H-37 (opción B): un negocio aprobado que no pagó la membresía (`REQUIERE_MEMBRESIA`) prepara la tienda
 * pero no vende. El servidor responde 403 `MEMBRESIA_INACTIVA` en caja, POS y pedidos manuales.
 */
const ESTADO_REQUIERE_MEMBRESIA = 'REQUIERE_MEMBRESIA'

export function membresiaSinPagar(estadoPlan: string | null | undefined): boolean {
  return estadoPlan === ESTADO_REQUIERE_MEMBRESIA
}

const PANELES_CON_PLAN = new Set(['/emprendedor', '/pyme', '/negocio-plus'])

/** «Tu plan» del panel del negocio; sin enlace para quien no administra el plan (cajero, plataforma). */
export function rutaTuPlan(rutaPanel: string): string | null {
  return PANELES_CON_PLAN.has(rutaPanel) ? `${rutaPanel}/plan` : null
}
