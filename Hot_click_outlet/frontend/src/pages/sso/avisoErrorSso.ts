/**
 * H-112: si la sincronización con Google falla, `SSOComplete` cierra la sesión de Clerk y Clerk recarga la página.
 * Un aviso (toast) se perdería en esa recarga, así que el motivo se guarda aquí y la pantalla de login lo lee
 * y lo borra al montar (se muestra una sola vez).
 */
export const CLAVE_AVISO_SSO = 'hc.sso.error'

export function guardarAvisoErrorSso(mensaje: string, storage?: Pick<Storage, 'setItem'>): void {
  try {
    if (mensaje) (storage ?? sessionStorage).setItem(CLAVE_AVISO_SSO, mensaje)
  } catch {
    // modo privado / sin storage: se pierde solo el aviso
  }
}

/** Lee y borra el aviso. Devuelve '' si no hay. */
export function tomarAvisoErrorSso(storage?: Pick<Storage, 'getItem' | 'removeItem'>): string {
  try {
    const s = storage ?? sessionStorage
    const mensaje = s.getItem(CLAVE_AVISO_SSO) ?? ''
    if (mensaje) s.removeItem(CLAVE_AVISO_SSO)
    return mensaje
  } catch {
    return ''
  }
}
