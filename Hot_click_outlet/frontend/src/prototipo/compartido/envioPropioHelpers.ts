/** Envío propio de una bodega: el negocio entrega él mismo y fija la tarifa por viaje en colones (0 = gratis). */
export type EnvioPropioForm = {
  activo: boolean
  /** Texto del campo; vacío = 0 (gratis). */
  tarifa: string
}

export const ENVIO_PROPIO_INICIAL: EnvioPropioForm = { activo: false, tarifa: '' }

/** Mismo tope que `EnvioPropio.TARIFA_MAXIMA_CRC` del backend. */
export const TARIFA_MAXIMA_CRC = 100_000

export const MENSAJE_TARIFA_INVALIDA = 'La tarifa tiene que ser un monto entero en colones, sin decimales, entre ₡0 y ₡100.000. Ejemplo: 3500 o 3.500.'

const ENTERO = /^\d+$/
const CON_MILES = /^\d{1,3}(\.\d{3})+$/

/** «3500», «3.500» (miles) o «3 500». Cualquier otra cosa (decimales, comas, letras) devuelve null. */
export function tarifaNormalizada(texto: string): string | null {
  const limpio = texto.replace(/\s/g, '')
  if (limpio === '') return ''
  if (ENTERO.test(limpio)) return limpio
  return CON_MILES.test(limpio) ? limpio.replace(/\./g, '') : null
}

/** null si la tarifa sirve (vacío = gratis); el mensaje si no. */
export function errorTarifaEnvioPropio(envio: EnvioPropioForm | undefined): string | null {
  if (!envio?.activo) return null
  const monto = tarifaNormalizada(envio.tarifa)
  if (monto === null) return MENSAJE_TARIFA_INVALIDA
  return monto === '' || Number(monto) <= TARIFA_MAXIMA_CRC ? null : MENSAJE_TARIFA_INVALIDA
}

/** Campos de `POST/PUT /api/bodegas`. Apagado en una bodega existente manda `false` para que se pueda desactivar. */
export function payloadEnvioPropio(envio: EnvioPropioForm | undefined, incluirApagado = false): Record<string, string> {
  if (!envio?.activo) return incluirApagado && envio ? { envioPropio: 'false' } : {}
  return { envioPropio: 'true', envioPropioTarifaCrc: tarifaNormalizada(envio.tarifa) || '0' }
}
