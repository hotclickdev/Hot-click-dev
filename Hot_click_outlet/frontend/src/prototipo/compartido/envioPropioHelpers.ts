/** Envío propio de una bodega: el negocio entrega él mismo y fija la tarifa por viaje en colones (0 = gratis). */
export type EnvioPropioForm = {
  activo: boolean
  /** Texto del campo; vacío = 0 (gratis). */
  tarifa: string
}

export const ENVIO_PROPIO_INICIAL: EnvioPropioForm = { activo: false, tarifa: '' }

/** Mismo tope que `EnvioPropio.TARIFA_MAXIMA_CRC` del backend. */
export const TARIFA_MAXIMA_CRC = 100_000

export const MENSAJE_TARIFA_INVALIDA = 'La tarifa tiene que ser un monto en colones entre ₡0 y ₡100.000, sin decimales.'

/** Quita puntos de miles y espacios: «3.500» y «3 500» son ₡3.500. */
export function tarifaNormalizada(texto: string): string {
  return texto.replace(/[.\s]/g, '')
}

/** null si la tarifa sirve (vacío = gratis); el mensaje si no. */
export function errorTarifaEnvioPropio(envio: EnvioPropioForm | undefined): string | null {
  if (!envio?.activo) return null
  const monto = tarifaNormalizada(envio.tarifa)
  if (monto === '') return null
  return /^\d+$/.test(monto) && Number(monto) <= TARIFA_MAXIMA_CRC ? null : MENSAJE_TARIFA_INVALIDA
}

/** Campos de `POST/PUT /api/bodegas`: solo si el negocio activó el envío propio (si no, nada cambia). */
export function payloadEnvioPropio(envio: EnvioPropioForm | undefined): Record<string, string> {
  if (!envio?.activo) return {}
  return { envioPropio: 'true', envioPropioTarifaCrc: tarifaNormalizada(envio.tarifa) || '0' }
}
