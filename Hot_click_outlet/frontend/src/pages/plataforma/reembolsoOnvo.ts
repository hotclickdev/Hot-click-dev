import i18n from '@/i18n'
import api from '@/services/api'

/** Reembolso por ONVO (POST /api/admin/pedidos/{id}/reembolso-onvo). Solo ADMIN de plataforma. */
export const reembolsoOnvoService = {
  reembolsar: (pedidoId: string) => api.post(`/admin/pedidos/${pedidoId}/reembolso-onvo`),
}

export const REEMBOLSO_CONFIRMACION = {
  titulo: '¿Devolvés el pago por ONVO?',
  texto: 'Se le devuelve el total al cliente por ONVO, el pedido queda cancelado y el stock vuelve al inventario. No se puede deshacer.',
  cta: 'Sí, reembolsar',
}

export const REEMBOLSO_ERROR = 'No se pudo pedir el reembolso. Revisá en ONVO antes de reintentar.'

export function puedeReembolsarOnvo(rol: string | null | undefined): boolean {
  return rol === 'ADMIN'
}

/** Pago SINPE por ONVO: la API de ONVO no lo devuelve; el admin lo pide a ONVO por correo. */
export const CODIGO_SINPE_MANUAL = 'REEMBOLSO_SINPE_MANUAL'

type RespuestaReembolso = { message?: unknown; data?: { codigo?: unknown } | null }

/**
 * Mensaje del servidor (ya viene con voseo) o uno genérico; sirve para éxito y para error.
 * Con el código SINPE manual se muestra la instrucción traducida en lugar del texto del servidor.
 */
export function mensajeReembolso(r: unknown, fallback = REEMBOLSO_ERROR): string {
  const o = r as { data?: RespuestaReembolso; response?: { data?: RespuestaReembolso } } | null
  const cuerpo = o?.data ?? o?.response?.data
  if (cuerpo?.data?.codigo === CODIGO_SINPE_MANUAL) return i18n.t('reembolsoAdmin.sinpeManual')
  const m = cuerpo?.message
  return typeof m === 'string' && m.trim() ? m : fallback
}
