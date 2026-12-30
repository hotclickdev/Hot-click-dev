import { statusErrorAuth } from '../authHelpers'
import type { Paso } from './recuperarHelpers'

const HTTP_DEMASIADAS = 429

export type ErrorRecuperar = { clave: string; borrarCodigo: boolean }

/**
 * Clasifica el fallo de un paso del flujo de recuperación: clave de texto a mostrar
 * y si se pierde el código ya escrito. Sin respuesta del servidor (o un error que
 * no es objeto) se conserva el código y se pide revisar la conexión; solo un
 * rechazo 4xx del servidor en la verificación borra el código como incorrecto.
 */
export function errorRecuperar(err: unknown, paso: Paso): ErrorRecuperar {
  const status = statusErrorAuth(err)
  if (status === undefined) return { clave: 'comprador.seguimiento.errorTexto', borrarCodigo: false }
  if (status === HTTP_DEMASIADAS) return { clave: 'forgot.tooMany', borrarCodigo: false }
  if (status >= 400 && status < 500) {
    if (paso === 'codigo') return { clave: 'forgot.badCode', borrarCodigo: true }
    if (paso === 'nueva') return { clave: 'forgot.errorChange', borrarCodigo: false }
  }
  return { clave: 'forgot.errorGeneric', borrarCodigo: false }
}
