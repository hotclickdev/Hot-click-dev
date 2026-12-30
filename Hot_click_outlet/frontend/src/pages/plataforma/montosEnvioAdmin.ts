import api from '@/services/api'
import type { MontosEnvio } from '@/config/montosEnvio'

function esMonto(v: unknown): v is number {
  return Number.isInteger(v) && (v as number) >= 0
}

/**
 * Montos de `GET /admin/configuracion/envio` tal como los entrega `api.ts`: el interceptor ya quitó el envoltorio
 * `ResponseDTO`, así que los montos están en `respuesta.data`. Se leía `respuesta.data.data` (`undefined`) y
 * Reglas → Envíos siempre decía «No se pudieron cargar los montos de envío» (QA C-20, mismo patrón que H-23).
 * `null` si la respuesta no trae los tres montos.
 */
export function montosDeRespuesta(respuesta: { data?: unknown } | null | undefined): MontosEnvio | null {
  let m = respuesta?.data as Partial<MontosEnvio> & { success?: unknown; data?: unknown } | null | undefined
  if (m && 'success' in m && 'data' in m) m = m.data as Partial<MontosEnvio> | null
  if (!m || !esMonto(m.montoGamCrc) || !esMonto(m.montoFueraGamCrc) || !esMonto(m.montoRapidoCrc)) return null
  return { montoGamCrc: m.montoGamCrc, montoFueraGamCrc: m.montoFueraGamCrc, montoRapidoCrc: m.montoRapidoCrc }
}

export function cargarMontosEnvioAdmin(): Promise<MontosEnvio | null> {
  return api.get('/admin/configuracion/envio').then(montosDeRespuesta)
}
