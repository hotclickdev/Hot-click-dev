import { mensajeFaltaContrasena } from '@/utils/politicaContrasena'

/**
 * Revisión del formulario de cambiar contraseña antes de enviar: primero qué le falta a la nueva
 * (misma política que el servidor, como en el registro) y después que las dos coincidan.
 * La igualdad con la actual la decide el servidor, como hoy.
 */
export function revisarCambioContrasena(
  nueva: string, confirm: string, t: (k: string, o?: Record<string, string>) => string,
): string | null {
  const falta = mensajeFaltaContrasena(nueva, t)
  if (falta) return falta
  if (nueva !== confirm) return t('profile.passwordMismatch')
  return null
}
