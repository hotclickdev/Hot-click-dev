import i18n from '@/i18n'
import { mensajeErrorApi } from './mensajeErrorApi'

export const CODIGO_IMPERSONACION_SOLO_LECTURA = 'IMPERSONACION_SOLO_LECTURA'

/** 403 del backend cuando el admin está en «Ver como el negocio» en modo solo lectura. */
export function esErrorSoloLecturaImpersonacion(err: unknown): boolean {
  if (typeof err !== 'object' || err === null || !('response' in err)) return false
  const res = (err as { response?: { status?: number; data?: unknown } }).response
  if (res?.status !== 403 || !res.data || typeof res.data !== 'object') return false
  const d = res.data as { code?: unknown; data?: { code?: unknown } }
  return d.code === CODIGO_IMPERSONACION_SOLO_LECTURA || d.data?.code === CODIGO_IMPERSONACION_SOLO_LECTURA
}

/** Mensaje del servidor + cómo habilitar la escritura desde el banner de impersonación. */
export function mensajeAvisoSoloLecturaImpersonacion(err: unknown): string {
  const servidor = mensajeErrorApi(err, '').trim()
  const boton = i18n.t('impersonacion.habilitarEscritura')
  const ayuda = i18n.t('impersonacion.avisoSoloLecturaAyuda', { boton })
  return servidor ? `${servidor} ${ayuda}` : ayuda
}
