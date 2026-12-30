import type { CarritoRecuperable } from './CartModal'

/**
 * Lee la respuesta de `GET /cart/abandoned/session/{id}` tal como sale del interceptor de `api.ts` (QA C-12).
 * - Con carrito el servidor manda `ResponseDTO.success("ok", { id, items })` y el interceptor deja `{ id, items }`.
 * - Sin carrito manda `data: null` (200, ya no 404) y el interceptor deja el sobre `{ success, message, data: null }`.
 * Devuelve el carrito solo si trae productos; si no, `null`.
 */
export function carritoDeSesion(res: unknown): CarritoRecuperable | null {
  if (!res || typeof res !== 'object') return null
  const r = res as CarritoRecuperable & { success?: unknown }
  if ('success' in r) return null
  return Array.isArray(r.items) && r.items.length > 0 ? r : null
}
