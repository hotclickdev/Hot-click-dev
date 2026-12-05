import type { PlanId } from './plan'

export type FuncionProximamente = 'ordenesCompra' | 'ia' | 'crm'

/**
 * Funciones aún sin pantalla para el vendedor (proyecto aparte), por plan.
 * Emprendedor no las incluye, así que no se le promueven.
 */
export function funcionesProximamente(plan: PlanId): readonly FuncionProximamente[] {
  if (plan === 'negocioPlus') return ['ordenesCompra', 'ia', 'crm']
  if (plan === 'pyme') return ['ordenesCompra', 'ia']
  return []
}
