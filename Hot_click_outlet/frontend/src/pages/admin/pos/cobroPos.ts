/**
 * Reglas del descuento y del botón «Confirmar cobro» de la caja (QA H-47).
 */

/** Descuento permitido: entero entre 0 y el subtotal (un descuento mayor dejaba el total en ₡0 sin avisar). */
export function limitarDescuentoPos(valor: number, subtotal: number): number {
  const tope = Math.max(0, Math.trunc(Number.isFinite(subtotal) ? subtotal : 0))
  const pedido = Number.isFinite(valor) ? Math.trunc(valor) : 0
  return Math.min(Math.max(0, pedido), tope)
}

export type RazonCobroBloqueado = 'totalCero' | 'ingresaRecibido' | 'recibidoInsuficiente' | null

/**
 * Por qué el botón «Confirmar cobro» está apagado (o null si se puede cobrar).
 * «Calculando IVA» ya tiene su propio aviso y no entra acá.
 */
export function razonCobroBloqueado(p: {
  metodo: string
  total: number
  recibidoNum: number
  cotizacionPendiente?: boolean
}): RazonCobroBloqueado {
  if (p.cotizacionPendiente) return null
  if (p.metodo !== 'EFECTIVO') return null
  // Mismo criterio que el botón: en efectivo hace falta recibir algo y que alcance para el total.
  if (p.recibidoNum <= 0) return p.total <= 0 ? 'totalCero' : 'ingresaRecibido'
  if (p.recibidoNum < p.total) return 'recibidoInsuficiente'
  return null
}
