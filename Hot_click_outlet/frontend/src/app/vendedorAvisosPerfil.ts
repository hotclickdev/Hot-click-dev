import { SOPORTE_WA } from '@/config/soporteTelefono'

export interface PerfilAviso {
  estadoEmpresa?: string
  visibilidadPublica: boolean
  /** S-984-1: la ocultó un administrador de HotClick. */
  ocultaPorPlataforma: boolean
  /** H-103: solo llega para el dueño de un negocio RECHAZADO; null si el admin no escribió motivo. */
  motivoRechazo: string | null
}

/**
 * Lee la respuesta de GET /empresa/perfil. El interceptor de api.ts puede dejar el ResponseDTO
 * ({ success, data: {...} }) o ya desenvuelto ({ id, ... }): se aceptan las dos formas.
 */
export function leerPerfilAviso(data: unknown): PerfilAviso | null {
  const root = data && typeof data === 'object' ? data as Record<string, unknown> : null
  const innerRaw: unknown = root?.id ? root : (root?.data ?? data)
  const e = innerRaw && typeof innerRaw === 'object' ? innerRaw as Record<string, unknown> : null
  if (!e?.id) return null
  const motivo = typeof e.motivoRechazo === 'string' ? e.motivoRechazo.trim() : ''
  return {
    estadoEmpresa: typeof e.estadoEmpresa === 'string' ? e.estadoEmpresa : undefined,
    visibilidadPublica: e.visibilidadPublica === true,
    ocultaPorPlataforma: e.ocultaPorPlataforma === true,
    motivoRechazo: motivo || null,
  }
}

/** Contacto de soporte que ya usa la app: WhatsApp si está configurado, si no la página de contacto. */
export const CONTACTO_SOPORTE_HREF = SOPORTE_WA ? `https://wa.me/${SOPORTE_WA}` : '/contacto'
