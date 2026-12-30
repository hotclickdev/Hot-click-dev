import type { PosVenta } from './posHelpers'

/**
 * Filas del historial POS (`GET /api/pos/historial`) a partir de lo que devuelve `posService.historial()`.
 *
 * El servidor responde `{ success, message, data: [fila, …] }` y el interceptor de `services/api.ts` ya
 * entrega solo `data`, así que lo normal es recibir **la lista**. Antes cada pantalla leía `res.data` sobre esa
 * lista (no existe) y caía en `[]`: el «Historial POS» salía siempre vacío (QA H-23).
 * También se acepta el envoltorio sin desenvolver (`{ data: [...] }`) por si algún día el interceptor no lo quita.
 */
export function filasHistorialPos<T = PosVenta>(res: unknown): T[] {
  if (Array.isArray(res)) return res as T[]
  if (res && typeof res === 'object' && Array.isArray((res as { data?: unknown }).data)) {
    return (res as { data: T[] }).data
  }
  return []
}
