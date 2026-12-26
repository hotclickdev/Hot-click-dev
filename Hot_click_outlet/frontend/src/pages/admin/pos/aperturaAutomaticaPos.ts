import type { JsonBody } from '@/types/api'
import { turnoDeRespuesta, type PosTurno } from './posHelpers'

/** Lo mínimo que la apertura automática necesita del servicio de caja (se inyecta para poder probarla). */
export type ServicioCajaPos = {
  getCajaActiva: () => Promise<unknown>
  abrirCaja: (dto: JsonBody) => Promise<unknown>
}

/** La caja no pregunta con cuánto abre: el servidor exige el campo y se manda 0. */
export const MONTO_APERTURA_AUTOMATICA = 0

/**
 * Devuelve el turno abierto. Si no hay, lo abre una sola vez y sin diálogo.
 * Si abrir falla, el error sube para que quien llama decida (límite de plan, reintento).
 */
export async function asegurarTurnoPos(servicio: ServicioCajaPos): Promise<PosTurno | null> {
  const activo = turnoDeRespuesta(await servicio.getCajaActiva())
  if (activo) return activo
  return abrirTurnoAutomaticoPos(servicio)
}

export async function abrirTurnoAutomaticoPos(servicio: Pick<ServicioCajaPos, 'abrirCaja'>): Promise<PosTurno | null> {
  return turnoDeRespuesta(await servicio.abrirCaja({ montoInicial: MONTO_APERTURA_AUTOMATICA } as JsonBody))
}
