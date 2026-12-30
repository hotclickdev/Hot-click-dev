import { formatPrice } from '@/utils/format'
import { precioUnitarioEfectivo } from '@/utils/precioProducto'
import type { ItemCarrito } from '@/types/carrito'

/**
 * Productos de un paquete en el resumen del pago (VITE_FF_COMPRA_RAPIDA). «Comprar ahora» se salta el carrito, así que
 * aquí es donde se ve qué se está pagando, incluido lo que ya estaba en el pedido (QA Fase B, H-5).
 */
export default function LineasResumen({ items }: Readonly<{ items: ItemCarrito[] }>) {
  return (
    <ul className="flex flex-col gap-[2px] text-[12px] leading-4 text-hc-n-900">
      {items.map((item) => {
        const talla = item.tallaSeleccionada || item.personalizacion?.tallaSeleccionada
        return (
          <li key={item.cartLineId ?? `${item.id}-${talla ?? ''}`} className="flex items-start justify-between gap-2">
            <span className="min-w-0 break-words">{item.cantidad} × {item.nombre}{talla ? ` · ${talla}` : ''}</span>
            <span className="shrink-0">{formatPrice(precioUnitarioEfectivo(item) * item.cantidad)}</span>
          </li>
        )
      })}
    </ul>
  )
}
