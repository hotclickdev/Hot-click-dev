const HTTP_NO_ENCONTRADO = 404
const MAX_REINTENTOS = 2

function statusDe(error: unknown): number | undefined {
  if (!error || typeof error !== 'object' || !('response' in error)) return undefined
  const status = (error as { response?: { status?: unknown } }).response?.status
  return typeof status === 'number' ? status : undefined
}

/**
 * 404 = la provincia no tiene tiendas publicadas (estado vacío real). Cualquier otro error
 * (429, 5xx, sin red) es un fallo de carga: no se le dice al comprador "sin tiendas" (QA F1-003).
 */
export function esProvinciaVacia(error: unknown): boolean {
  return statusDe(error) === HTTP_NO_ENCONTRADO
}

/** Reintenta fallos pasajeros (429, 5xx, red) pero no un 404. */
export function reintentarProvincia(intentos: number, error: unknown): boolean {
  return !esProvinciaVacia(error) && intentos < MAX_REINTENTOS
}
