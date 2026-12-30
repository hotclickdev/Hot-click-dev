import { mensajeErrorApi } from '@/utils/mensajeErrorApi'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export type ValidacionCorreo = {
  limpio: string
  valido: boolean
}

/** Recorta espacios y valida el correo escrito. */
export function validarCorreo(correo: string): ValidacionCorreo {
  const limpio = correo.trim()
  return { limpio, valido: EMAIL_RE.test(limpio) }
}

/**
 * Mensaje de fallo del envío: si el error no trae respuesta del servidor
 * (por ejemplo sin conexión, con texto técnico de axios), usa el fallback.
 */
export function mensajeFalloEnvio(err: unknown, fallback: string): string {
  if (typeof err === 'object' && err !== null && (err as { response?: unknown }).response == null) return fallback
  return mensajeErrorApi(err, fallback)
}

/** ¿Hay un envío en curso para este producto? El de otro producto no bloquea el formulario. */
export function enviandoEnEsteProducto(
  productoId: number | null | undefined,
  productoEnviando: number | null,
): boolean {
  return productoEnviando != null && productoEnviando === productoId
}

/** ¿El aviso ya se envió para este producto? Descarta respuestas de otro producto. */
export function avisoYaEnviado(
  productoId: number | null | undefined,
  productoEnviado: number | null | undefined,
): boolean {
  return productoEnviado != null && productoId != null && productoEnviado === productoId
}
