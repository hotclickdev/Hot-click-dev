import type { TFunction } from 'i18next'
import { formatMontoPos, type PayloadCobroPos, type PosVenta } from './posHelpers'

/**
 * Cifras del ticket de una venta de caja, para que la cuenta sume: líneas − descuento + IVA = total,
 * y en efectivo lo recibido y el vuelto (QA H-46).
 */
export type ResumenReciboPos = {
  descuento: number
  iva: number
  total: number
  /** Solo en efectivo, cuando se anotó cuánto entregó el cliente. */
  recibido: number | null
  vuelto: number
}

const entero = (n: number | null | undefined) => (typeof n === 'number' && Number.isFinite(n) ? n : 0)

/** El servidor no devuelve cuánto entregó el cliente: la caja lo agrega a la venta registrada para el ticket. */
export function reciboConMontoRecibido(venta: PosVenta, payload: PayloadCobroPos): PosVenta {
  return { ...venta, montoRecibido: payload.montoRecibido }
}

export function resumenReciboPos(venta: PosVenta | null | undefined): ResumenReciboPos {
  const total = entero(venta?.totalPedido)
  const efectivo = (venta?.metodoPago ?? '').toUpperCase() === 'EFECTIVO'
  const recibidoBruto = entero(venta?.montoRecibido)
  const recibido = efectivo && recibidoBruto > 0 ? recibidoBruto : null
  return {
    descuento: Math.max(0, entero(venta?.descuentoTotal)),
    iva: venta?.aplicaImpuesto ? Math.max(0, entero(venta?.montoImpuesto)) : 0,
    total,
    recibido,
    vuelto: recibido !== null && recibido > total ? recibido - total : 0,
  }
}

/** Texto del ticket para WhatsApp: mismas líneas que el ticket de pantalla e impreso. */
export function textoWhatsappRecibo(venta: PosVenta | null | undefined, t: TFunction): string {
  const items = (venta?.items ?? [])
    .map(i => t('pos.recibo.waItem', {
      nombre: i.producto?.nombreProducto ?? i.nombre ?? t('pos.recibo.producto'),
      cantidad: i.cantidad,
      subtotal: formatMontoPos(i.subtotalItem),
    }))
    .join('\n')
  const r = resumenReciboPos(venta)
  const lineas = [
    t('pos.recibo.waTitle'),
    t('pos.recibo.waTicket', { numero: venta?.numeroPedido ?? '—' }),
    '',
    items,
  ]
  if (r.descuento > 0) lineas.push(t('pos.recibo.waDescuento', { monto: formatMontoPos(r.descuento) }))
  if (r.iva > 0) lineas.push(t('pos.recibo.waIva', { monto: formatMontoPos(r.iva) }))
  lineas.push('', t('pos.recibo.waTotal', { total: formatMontoPos(r.total) }))
  if (r.recibido !== null) {
    lineas.push(t('pos.recibo.waRecibido', { monto: formatMontoPos(r.recibido) }))
    lineas.push(t('pos.recibo.waVuelto', { monto: formatMontoPos(r.vuelto) }))
  }
  lineas.push(t('pos.recibo.waThanks'))
  return lineas.join('\n')
}
