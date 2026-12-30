/** Precio y CTA de productos en chats asesores (SSE + RAG). */
import i18n from '@/i18n'
import { formatMiles } from '@/utils/format'

export type ModoPrecioChat = 'FIJO' | 'RANGO' | 'COTIZACION' | string | null | undefined

export type ProductoPrecioChat = {
  precio?: number | null
  precioOferta?: number | null
  esPersonalizado?: boolean | null
  modoPrecioPersonalizado?: ModoPrecioChat
  precioPersonalizadoMin?: number | null
  precioPersonalizadoMax?: number | null
  precioEtiqueta?: string | null
}

const fmt = (n: number) => formatMiles(n)

/** Oferta usable: mayor que 0 y, con precio de venta válido, menor que él; si no hay precio válido, cualquier oferta > 0. */
export function ofertaUsable(p: ProductoPrecioChat): number | null {
  const oferta = p.precioOferta
  if (oferta == null || oferta <= 0) return null
  const venta = p.precio
  if (venta != null && venta > 0 && oferta >= venta) return null
  return oferta
}

/** Cotización/rango: ir a ficha, no al carrito. */
export function requiereFichaEncargo(p: ProductoPrecioChat): boolean {
  return p.esPersonalizado === true && p.modoPrecioPersonalizado !== 'FIJO'
}

export function etiquetaPrecioChat(p: ProductoPrecioChat): string {
  if (p.precioEtiqueta && p.precioEtiqueta.trim()) return p.precioEtiqueta.trim()
  if (p.esPersonalizado && p.modoPrecioPersonalizado === 'COTIZACION') return i18n.t('comprador.tarjeta.aCotizar')
  if (p.esPersonalizado && p.modoPrecioPersonalizado === 'RANGO') {
    const min = p.precioPersonalizadoMin
    const max = p.precioPersonalizadoMax
    if (min != null && min > 0 && max != null && max > 0) {
      return `Desde ₡${fmt(min)} hasta ₡${fmt(max)}`
    }
    if (min != null && min > 0) return `Desde ₡${fmt(min)}`
    return i18n.t('comprador.tarjeta.aCotizar')
  }
  const oferta = ofertaUsable(p)
  if (oferta != null) return `₡${fmt(oferta)}`
  const venta = p.precio
  if (venta != null && venta > 0) return `₡${fmt(venta)}`
  return i18n.t('comprador.tarjeta.aCotizar')
}
