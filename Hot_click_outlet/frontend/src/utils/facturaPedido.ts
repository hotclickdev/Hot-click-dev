/** Helpers de la factura electrónica por pedido (comprador, negocio y plataforma). */

export const ETIQUETA_ESTADO: Record<string, string> = {
  SOLICITADA: 'Falta subir el XML',
  CUMPLIDA: 'Factura recibida',
  VENCIDA_RECARGO_POR_PAGAR: 'Recargo por pagar',
  RECARGO_PAGADO: 'Recargo pagado',
  ANULADA: 'Anulada',
  SUSPENDIDA: 'Suspendido por pago pendiente',
  PENDIENTE_EMISION_HOTCLICK: 'La emite HotClick',
}

export function etiquetaEstadoPedido(estado: string): string {
  return ETIQUETA_ESTADO[estado] ?? estado
}

export type TonoEstado = 'ok' | 'aviso' | 'alerta' | 'neutro'

export function tonoEstadoPedido(estado: string): TonoEstado {
  if (estado === 'CUMPLIDA' || estado === 'RECARGO_PAGADO') return 'ok'
  if (estado === 'SOLICITADA') return 'aviso'
  if (estado === 'VENCIDA_RECARGO_POR_PAGAR' || estado === 'SUSPENDIDA') return 'alerta'
  return 'neutro'
}

/** Texto del plazo para el negocio; sin culpas ni multas. */
export function textoPlazo(diasRestantes: number): string {
  if (diasRestantes <= 0) return 'Hoy vence el plazo'
  if (diasRestantes === 1) return 'Queda 1 día'
  return `Quedan ${diasRestantes} días`
}

export function soloDigitos(v: string): string {
  return v.replace(/\D/g, '')
}

export type ErroresSolicitud = Partial<Record<'cedula' | 'nombre' | 'correo', true>>

/** Misma validación mínima que el servidor (que la repite): cédula 9-12 dígitos, nombre y correo. */
export function validarSolicitud(v: { cedula: string; nombre: string; correo: string }): ErroresSolicitud {
  const e: ErroresSolicitud = {}
  const ced = soloDigitos(v.cedula)
  if (ced.length < 9 || ced.length > 12) e.cedula = true
  if (v.nombre.trim().length < 2 || v.nombre.trim().length > 150) e.nombre = true
  if (!/^[^@\s]{1,64}@[^@\s]{1,120}\.[^@\s]{2,}$/.test(v.correo.trim())) e.correo = true
  return e
}

/** Aviso corto del panel del negocio: suspensión primero, luego lo que falta, o null si no hay nada. */
export function avisoPanel(r: { activo: boolean; suspendido: boolean; obligaciones: Array<{ estado: string; diasRestantes: number }> }): string | null {
  if (!r.activo && !r.suspendido) return null
  if (r.suspendido) return 'Tu tienda y tu caja están en pausa por un pago pendiente. Pagá el enlace y se reactivan solas.'
  const porPagar = r.obligaciones.filter((o) => o.estado === 'VENCIDA_RECARGO_POR_PAGAR').length
  if (porPagar > 0) return `Tenés ${porPagar} pago(s) pendiente(s) por facturas de pedidos sin subir. Pagalo en 5 días para que tu tienda siga activa.`
  const pendientes = r.obligaciones.filter((o) => o.estado === 'SOLICITADA')
  if (pendientes.length === 0) return null
  const minimo = Math.min(...pendientes.map((o) => o.diasRestantes))
  return `${pendientes.length} comprador(es) pidieron factura. ${textoPlazo(minimo)} para subir el XML.`
}
