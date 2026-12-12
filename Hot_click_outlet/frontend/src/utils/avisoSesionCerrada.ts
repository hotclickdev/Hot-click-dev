/**
 * H-41: el servidor permite 5 dispositivos con sesión a la vez y, al entrar en el 6.º, cierra el más viejo.
 * El refresh de ese dispositivo responde 401 con `data.codigo = SESION_OTRO_DISPOSITIVO`; se guarda un aviso
 * de un solo uso para que la pantalla de login explique por qué se cerró la sesión.
 */
export const CODIGO_OTRO_DISPOSITIVO = 'SESION_OTRO_DISPOSITIVO'
export const CLAVE_AVISO_SESION = 'hotclick-aviso-sesion'

export function esCierrePorOtroDispositivo(err: unknown): boolean {
  const body = (err as { response?: { data?: { data?: { codigo?: unknown } } } } | null)?.response?.data
  return body?.data?.codigo === CODIGO_OTRO_DISPOSITIVO
}

export function guardarAvisoOtroDispositivo(storage: Pick<Storage, 'setItem'> = sessionStorage): void {
  try {
    storage.setItem(CLAVE_AVISO_SESION, CODIGO_OTRO_DISPOSITIVO)
  } catch {
    // modo privado / sin storage: se pierde solo el aviso
  }
}

/** Aviso de un solo uso tras «Cerrar sesión en todos los dispositivos». */
export const CODIGO_TODAS = 'SESION_TODAS_CERRADAS'

export function guardarAvisoTodas(storage: Pick<Storage, 'setItem'> = sessionStorage): void {
  try {
    storage.setItem(CLAVE_AVISO_SESION, CODIGO_TODAS)
  } catch {
    // sin storage: se pierde solo el aviso
  }
}

export function tomarAvisoTodas(storage: Pick<Storage, 'getItem' | 'removeItem'> = sessionStorage): boolean {
  try {
    const hay = storage.getItem(CLAVE_AVISO_SESION) === CODIGO_TODAS
    if (hay) storage.removeItem(CLAVE_AVISO_SESION)
    return hay
  } catch {
    return false
  }
}

/** Lee y borra el aviso (se muestra una sola vez). */
export function tomarAvisoOtroDispositivo(
  storage: Pick<Storage, 'getItem' | 'removeItem'> = sessionStorage,
): boolean {
  try {
    const hay = storage.getItem(CLAVE_AVISO_SESION) === CODIGO_OTRO_DISPOSITIVO
    if (hay) storage.removeItem(CLAVE_AVISO_SESION)
    return hay
  } catch {
    return false
  }
}
