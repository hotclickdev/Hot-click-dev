import { Link } from 'react-router-dom'
import { fotoProducto } from '@/components/comprador/productCardHelpers'
import { textoPrecioProducto } from '@/utils/precioProducto'
import type { Producto } from '@/types/producto'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

interface Props {
  productos: Producto[]
  /** Clases de la cuadrícula (columnas y separación). */
  claseGrilla: string
}

/** Fila de productos (foto cuadrada + precio) compartida por las tarjetas de Marcas. */
export function FilaProductos({ productos, claseGrilla }: Props) {
  return (
    <ul className={claseGrilla}>
      {productos.map((p) => {
        const foto = fotoProducto(p)
        return (
          <li key={p.id} className="flex min-w-0 flex-col gap-[3px]">
            <Link to={`/productos/${p.id}`} aria-label={p.nombre} className="block overflow-hidden rounded-[8px] focus-visible:outline focus-visible:outline-2 focus-visible:outline-hc-blue-600">
              {foto ? (
                <ImagenLiviana src={foto} anchos={[160, 240, 320]} sizes="(min-width: 1024px) 130px, 30vw" alt="" className="aspect-square w-full object-cover" />
              ) : (
                <span className="line-clamp-3 flex aspect-square w-full items-center justify-center rounded-[8px] border border-hc-n-200 p-1 text-center text-[10px] leading-[12px] text-hc-n-900">{p.nombre}</span>
              )}
            </Link>
            <span className="truncate text-[11px] font-bold leading-[14px] text-hc-n-900">{textoPrecioProducto(p)}</span>
          </li>
        )
      })}
    </ul>
  )
}
