import i18n from '@/i18n'
import api from '@/services/api'

/** Reembolso por ONVO (POST /api/admin/pedidos/{id}/reembolso-onvo). Solo ADMIN de plataforma. */
export const reembolsoOnvoService = {
  reembolsar: (pedidoId: string) => api.post(`/admin/pedidos/${pedidoId}/reembolso-onvo`),
  /** Fuera de la política de devoluciones: motivo obligatorio, queda en la auditoría. */
  forzar: (pedidoId: string, motivo: string) => api.post(`/admin/pedidos/${pedidoId}/reembolso-onvo/forzado`, { motivo: motivo.trim() }),
  /** Cierra a mano un reembolso pendiente tras revisarlo en ONVO. DEVUELTO exige confirmado=true. */
  resolver: (pedidoId: string, resultado: ResolucionReembolso) =>
    api.post(`/admin/pedidos/${pedidoId}/reembolso-onvo/resolucion`, { resultado, confirmado: resultado === 'DEVUELTO' }),
}

export type ResolucionReembolso = 'DEVUELTO' | 'NO_DEVUELTO'

/** Pedido en REEMBOLSO_PENDIENTE: el admin puede registrar lo que ONVO hizo. */
export function esReembolsoPendiente(estado: string | null | undefined): boolean {
  return (estado ?? '').trim().toUpperCase() === 'REEMBOLSO_PENDIENTE'
}

/** Textos de la hoja de confirmación de cada resolución, en el idioma activo. */
export function confirmacionResolucion(r: ResolucionReembolso): { titulo: string; texto: string; cta: string } {
  const k = r === 'DEVUELTO' ? 'devuelto' : 'noDevuelto'
  return {
    titulo: i18n.t(`reembolsoAdminUi.resolucion.${k}.titulo`),
    texto: i18n.t(`reembolsoAdminUi.resolucion.${k}.texto`),
    cta: i18n.t(`reembolsoAdminUi.resolucion.${k}.cta`),
  }
}

/** S-049: textos de la hoja de confirmación en el idioma activo (es, en, pt). */
export function confirmacionReembolso(): { titulo: string; texto: string; cta: string } {
  return {
    titulo: i18n.t('reembolsoAdminUi.confirmacion.titulo'),
    texto: i18n.t('reembolsoAdminUi.confirmacion.texto'),
    cta: i18n.t('reembolsoAdminUi.confirmacion.cta'),
  }
}

export function errorReembolso(): string {
  return i18n.t('reembolsoAdminUi.error')
}

export function puedeReembolsarOnvo(rol: string | null | undefined): boolean {
  return rol === 'ADMIN'
}

/** Pago SINPE por ONVO: la API de ONVO no lo devuelve; el admin lo pide a ONVO por correo. */
export const CODIGO_SINPE_MANUAL = 'REEMBOLSO_SINPE_MANUAL'

type RespuestaReembolso = { message?: unknown; data?: { codigo?: unknown } | null }

function cuerpoDe(r: unknown): RespuestaReembolso | undefined {
  const o = r as { data?: RespuestaReembolso; response?: { data?: RespuestaReembolso } } | null
  return o?.data ?? o?.response?.data
}

/** true cuando la respuesta (éxito o error) trae el código de reembolso SINPE manual. */
export function esSinpeManual(r: unknown): boolean {
  return cuerpoDe(r)?.data?.codigo === CODIGO_SINPE_MANUAL
}

/**
 * Mensaje del servidor (ya viene con voseo) o uno genérico; sirve para éxito y para error.
 * Con el código SINPE manual se muestra la instrucción traducida en lugar del texto del servidor.
 */
export function mensajeReembolso(r: unknown, fallback = errorReembolso()): string {
  if (esSinpeManual(r)) return i18n.t('reembolsoAdmin.sinpeManual')
  const m = cuerpoDe(r)?.message
  return typeof m === 'string' && m.trim() ? m : fallback
}

export type DatosPlantillaSinpe = { numero: string; monto: string; fecha: string; referencia: string }

/**
 * S-028: borrador de correo para pedir a soporte de ONVO la devolución de un pago SINPE.
 * Solo arma texto para copiar: no envía nada ni lleva direcciones de correo ni datos del comprador.
 */
export function plantillaSinpeManual(datos: DatosPlantillaSinpe): { asunto: string; cuerpo: string } {
  const referencia = datos.referencia.trim() || i18n.t('reembolsoAdminUi.plantilla.sinReferencia')
  const valores = { ...datos, referencia }
  return {
    asunto: i18n.t('reembolsoAdminUi.plantilla.asunto', valores),
    cuerpo: i18n.t('reembolsoAdminUi.plantilla.cuerpo', valores),
  }
}

/** Fecha del pedido en el idioma activo; si no se puede leer, se deja como vino. */
export function fechaPedido(valor: string, idioma = i18n.language): string {
  if (!valor) return ''
  const fecha = new Date(valor)
  if (Number.isNaN(fecha.getTime())) return valor
  return new Intl.DateTimeFormat(idioma || 'es', { dateStyle: 'long' }).format(fecha)
}
