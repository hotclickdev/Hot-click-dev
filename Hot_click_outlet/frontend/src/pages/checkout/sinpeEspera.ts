/**
 * Pantalla «hacé tu SINPE» (intent ONVO): plazo interno y estado del pago.
 * Lógica pura, sin React, para poder probarla sola.
 */

/** Costa Rica no tiene horario de verano: siempre UTC-6. */
const OFFSET_CR = '-06:00'

/**
 * El backend manda el plazo como LocalDateTime de Costa Rica sin zona (p. ej. «2026-12-01T15:30:00.123»).
 * Se interpreta en hora de Costa Rica, no en la del navegador. Si ya trae zona (Z u offset), se respeta.
 * Devuelve epoch ms, o null si no hay plazo o no se puede leer.
 */
export function plazoSinpeMs(plazoInterno: string | null | undefined): number | null {
  const crudo = (plazoInterno ?? '').trim()
  if (!crudo) return null
  const conZona = /([zZ]|[+-]\d{2}:?\d{2})$/.test(crudo) ? crudo : `${crudo}${OFFSET_CR}`
  const ms = Date.parse(conZona)
  return Number.isFinite(ms) ? ms : null
}

/** Minutos que faltan, redondeados hacia arriba; 0 si ya venció. */
export function minutosRestantes(plazoMs: number, ahoraMs: number): number {
  const resto = plazoMs - ahoraMs
  return resto <= 0 ? 0 : Math.ceil(resto / 60_000)
}

/** Hora del plazo en Costa Rica (HH:mm), en el idioma de la interfaz. */
export function horaPlazo(plazoMs: number, idioma: string): string {
  return new Intl.DateTimeFormat(idioma || 'es-CR', {
    hour: '2-digit', minute: '2-digit', timeZone: 'America/Costa_Rica',
  }).format(new Date(plazoMs))
}

export type EstadoSinpe = 'pendiente' | 'rechazado' | 'pagado' | 'cerrado'

/** Respuesta de GET /payments/status/{n}: solo lo que usa esta pantalla. */
export type RespuestaEstadoSinpe = { estadoPago?: string | null; sinpeRechazado?: boolean | null }

/**
 * CAPTURADO = pagado. FALLIDO/CANCELADO = cerrado (venció el plazo o se canceló). Pendiente con
 * {@code sinpeRechazado} = ONVO ya rechazó el cobro (se avisa sin esperar el plazo). Lo demás, pendiente.
 */
export function estadoSinpeDesde(r: RespuestaEstadoSinpe | null | undefined): EstadoSinpe {
  const e = (r?.estadoPago ?? '').toUpperCase()
  if (e === 'CAPTURADO') return 'pagado'
  if (e === 'FALLIDO' || e === 'CANCELADO') return 'cerrado'
  if (r?.sinpeRechazado === true) return 'rechazado'
  return 'pendiente'
}

/** Estados en los que ya no hace falta seguir consultando. */
export function esEstadoFinal(e: EstadoSinpe): boolean {
  return e === 'pagado' || e === 'cerrado'
}

/** Intervalo de refresco. El backend limita además la consulta a ONVO a una cada 10 s por pago. */
export const INTERVALO_ESTADO_SINPE_MS = 15_000
