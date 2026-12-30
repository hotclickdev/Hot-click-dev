import type { Producto } from '@/types/producto'
import { estaAgotado, parseTallas } from '../producto/productoHelpers'
import { itemsDePedido } from './pedidoHelpers'
import type { PedidoComprador } from './pedidoVistaHelpers'

/** Un producto del pedido original, sumado entre sus paquetes. */
export type LineaRecompra = { id: number; nombre: string; cantidad: number }

export type PlanRecompra = {
  agregar: { producto: Producto; cantidad: number }[]
  /** Nombres de lo que no se puede volver a comprar en un toque (sin stock, retirado, con talla u opciones por elegir). */
  omitidos: string[]
}

/** Productos del pedido con su cantidad total (un mismo producto en dos paquetes cuenta una vez). */
export function lineasDeRecompra(pedido: PedidoComprador): LineaRecompra[] {
  const porId = new Map<number, LineaRecompra>()
  for (const paquete of pedido.paquetes) {
    for (const item of itemsDePedido(paquete)) {
      const id = item.producto?.id ?? item.productoId
      if (id == null) continue
      const previa = porId.get(id)
      const cantidad = item.cantidad ?? 1
      if (previa) previa.cantidad += cantidad
      else porId.set(id, { id, nombre: item.nombreProducto ?? item.producto?.nombreProducto ?? `#${id}`, cantidad })
    }
  }
  return [...porId.values()]
}

/**
 * Qué entra al carrito. `vigentes` trae el producto de hoy (precio y stock actuales) o `null` si ya no existe.
 * No se agrega lo agotado, lo personalizado/a cotizar ni lo que pide elegir talla (varias tallas): eso va a su ficha.
 * La cantidad se limita al stock actual y el precio es siempre el de hoy, nunca el del pedido viejo.
 */
export function planearRecompra(lineas: LineaRecompra[], vigentes: Map<number, Producto | null>): PlanRecompra {
  const plan: PlanRecompra = { agregar: [], omitidos: [] }
  for (const linea of lineas) {
    const producto = vigentes.get(linea.id)
    const tallas = producto ? parseTallas(producto.talla) : []
    if (!producto || estaAgotado(producto) || producto.esPersonalizado || tallas.length > 1) {
      plan.omitidos.push(linea.nombre)
      continue
    }
    const base = tallas.length === 1 ? ({ ...producto, tallaSeleccionada: tallas[0] } as Producto) : producto
    plan.agregar.push({ producto: base, cantidad: Math.max(1, Math.min(linea.cantidad, Number(producto.stock))) })
  }
  return plan
}
