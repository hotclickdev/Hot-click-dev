import { productService } from '@/services/productService'
import type { Producto } from '@/types/producto'
import type { ProductoEtiquetable } from './etiquetasHelpers'

/** Tope por página que aplica el servidor en `/productos/admin/todos`. */
const POR_PAGINA = 100
/** Freno de seguridad: 5 000 productos. */
const MAX_PAGINAS = 50

/** Cotización y rango guardan un precio de relleno o el mínimo: no se imprime como si fuera el precio final. */
function precioImprimible(p: Producto): number | null {
  const sinPrecioFijo = p.esPersonalizado === true
    && (p.modoPrecioPersonalizado === 'COTIZACION' || p.modoPrecioPersonalizado === 'RANGO')
  return sinPrecioFijo ? null : Number(p.precio ?? 0)
}

/** Catálogo completo del negocio, página por página y sin repetidos (el listado del servidor no fija un orden). */
export async function cargarEtiquetables(): Promise<ProductoEtiquetable[]> {
  const porId = new Map<string, ProductoEtiquetable>()
  for (let pagina = 0; pagina < MAX_PAGINAS; pagina++) {
    const { data } = await productService.adminGetAll(pagina, POR_PAGINA)
    const lista = Array.isArray(data) ? data : data.content
    for (const p of lista) {
      const id = String(p.id ?? '')
      porId.set(id, { id, nombre: p.nombre ?? '', precio: precioImprimible(p), barcode: p.barcode, sku: p.sku })
    }
    if (Array.isArray(data) || lista.length < POR_PAGINA) break
  }
  return [...porId.values()]
}
