import type { Producto } from '@/types/producto'
import { esProductoCotizable } from '@/utils/precioProducto'
import { estaAgotado, parseTallas } from './productoHelpers'

/**
 * Qué hace «Comprar ahora» (interruptor `VITE_FF_COMPRA_RAPIDA`) con el producto de la ficha:
 * - `no-aplica`: «A cotizar» y pedidos personalizados tienen su propio camino (encargo), el botón no se ofrece.
 * - `sin-stock`: agotado, no hay nada que comprar.
 * - `elegir-talla`: tiene varias tallas y la persona aún no eligió una (la primera viene marcada de fábrica).
 * - `comprar`: se agrega y se pasa directo al pago.
 */
export type DecisionComprarAhora = 'comprar' | 'elegir-talla' | 'sin-stock' | 'no-aplica'

export function decidirComprarAhora(producto: Producto, tallaElegida: boolean): DecisionComprarAhora {
  if (producto.esPersonalizado || esProductoCotizable(producto)) return 'no-aplica'
  if (estaAgotado(producto)) return 'sin-stock'
  if (parseTallas(producto.talla).length > 1 && !tallaElegida) return 'elegir-talla'
  return 'comprar'
}

/** El botón solo se ofrece cuando el flujo es el de un producto normal con existencias. */
export function ofreceComprarAhora(producto: Producto): boolean {
  return decidirComprarAhora(producto, true) === 'comprar'
}
