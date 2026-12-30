import { formatPrice } from '@/utils/format'
import { urlWhatsapp } from './rutasReparto'

/*
 * «Avisar al negocio»: el admin abre un WhatsApp con el texto ya escrito para cada negocio de la ruta.
 * El servidor (GET /api/admin/rutas/{id}/avisos-negocio) entrega un aviso por negocio con solo sus productos;
 * acá solo se arma el texto de ese aviso. Nadie envía nada automáticamente.
 */

export type MetodoPagoAviso = 'EFECTIVO' | 'PAGADO'

export type ProductoAviso = { nombre: string; cantidad: number }

export type PedidoAviso = {
  pedidoId: number
  numeroPedido?: string | null
  direccion?: string | null
  metodoPago: MetodoPagoAviso
  /** Colones que el repartidor cobra por la parte de este negocio (0 si ya está pagado). */
  cobrar: number
  productos: ProductoAviso[]
}

export type AvisoNegocio = {
  negocioId: number
  nombre?: string | null
  /** null si el negocio no tiene teléfono guardado. */
  telefono?: string | null
  pedidos: PedidoAviso[]
}

function lineaPago(p: PedidoAviso): string {
  const monto = Number(p.cobrar)
  if (p.metodoPago === 'EFECTIVO' && Number.isFinite(monto) && monto > 0) {
    return `Pago: efectivo, el repartidor cobra al entregar ${formatPrice(monto)}`
  }
  return 'Pago: ya está pagado'
}

function bloquePedido(p: PedidoAviso): string[] {
  const numero = p.numeroPedido?.trim() || String(p.pedidoId)
  const lineas = [`Pedido #${numero}`]
  for (const prod of p.productos) {
    const cantidad = Number.isFinite(prod.cantidad) && prod.cantidad > 0 ? prod.cantidad : 1
    lineas.push(`- ${cantidad} x ${prod.nombre}`)
  }
  lineas.push(`Entrega: ${p.direccion?.trim() || 'dirección por confirmar'}`, lineaPago(p))
  return lineas
}

/** Texto del aviso para UN negocio: solo sus pedidos, sus productos y su forma de pago. */
export function mensajeAvisoNegocio(aviso: AvisoNegocio): string {
  const saludo = aviso.nombre?.trim() ? `Hola ${aviso.nombre.trim()}` : 'Hola'
  const partes = [`${saludo}, de HotClick: un repartidor pasa a recoger este pedido.`]
  for (const p of aviso.pedidos) partes.push(bloquePedido(p).join('\n'))
  partes.push('Por favor tenelo listo. ¡Gracias!')
  return partes.join('\n\n')
}

/** Enlace wa.me con el mensaje codificado, o null si el negocio no tiene un teléfono válido. */
export function urlAvisoNegocio(aviso: AvisoNegocio): string | null {
  return urlWhatsapp(aviso.telefono, mensajeAvisoNegocio(aviso))
}
