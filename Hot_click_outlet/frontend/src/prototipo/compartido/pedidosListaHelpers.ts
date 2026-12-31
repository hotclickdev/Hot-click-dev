import type { TFunction } from 'i18next'
import type { EstadoPedido, PedidoMock } from './mock'

export const FILTROS_PEDIDOS = ['Todos', 'Pendientes', 'Enviados', 'Entregados', 'Cancelados'] as const

export type FiltroPedidos = (typeof FILTROS_PEDIDOS)[number]

const CLAVE_FILTRO: Record<FiltroPedidos, string> = {
  Todos: 'todos',
  Pendientes: 'pendientes',
  Enviados: 'enviados',
  Entregados: 'entregados',
  Cancelados: 'cancelados',
}

export function filtrarPedidos(pedidos: PedidoMock[], filtro: string): PedidoMock[] {
  if (filtro === 'Todos') return pedidos
  // Pendientes = sin despachar: con pago confirmado ('Pendiente') o esperando el pago.
  if (filtro === 'Pendientes') return pedidos.filter((p) => p.estado === 'Pendiente' || p.estado === 'Esperando pago')
  if (filtro === 'Enviados') return pedidos.filter((p) => p.estado === 'Enviado')
  if (filtro === 'Cancelados') return pedidos.filter((p) => p.estado === 'Cancelado')
  return pedidos.filter((p) => p.estado === 'Entregado')
}

/** Texto del chip de filtro en el idioma activo. */
export function etiquetaFiltroPedidos(filtro: FiltroPedidos, t: TFunction): string {
  return t(`pedidosVendedor.filtro.${CLAVE_FILTRO[filtro]}`, { defaultValue: filtro })
}

/** Estado crudo del backend (con pago confirmado y sin despachar) → clave del texto real. */
const CLAVE_ESTADO_BACKEND: Record<string, string> = {
  PAGADO: 'pagado',
  CONFIRMADO: 'pagado',
  EN_PREPARACION: 'enPreparacion',
  PREPARANDO: 'enPreparacion',
  LISTO_RETIRO: 'listoRetiro',
}

const CLAVE_ESTADO_VISIBLE: Record<EstadoPedido, string> = {
  'Esperando pago': 'esperandoPago',
  Pendiente: 'pendiente',
  Enviado: 'enviado',
  Entregado: 'entregado',
  Cancelado: 'cancelado',
}

/**
 * Texto del estado en la tarjeta (H-83): 'Pendiente' agrupa varios estados del backend, así que
 * se muestra el real (Pagado, En preparación, Listo para retirar…) o «Paga al retirar».
 */
export function etiquetaEstadoPedido(
  pedido: Pick<PedidoMock, 'estado' | 'estadoBackend' | 'pagaAlRetirar'>,
  t: TFunction,
): string {
  let clave = CLAVE_ESTADO_VISIBLE[pedido.estado]
  if (pedido.estado === 'Pendiente') {
    if (pedido.pagaAlRetirar) clave = 'pagaAlRetirar'
    else clave = CLAVE_ESTADO_BACKEND[pedido.estadoBackend ?? ''] ?? clave
  }
  return t(`pedidosVendedor.estado.${clave}`, { defaultValue: pedido.estado })
}

export function estiloEstadoPedido(estado: EstadoPedido): { background: string; color: string } {
  if (estado === 'Entregado') return { background: 'var(--hc-success-bg)', color: 'var(--hc-success-text)' }
  if (estado === 'Enviado') return { background: 'var(--hc-info-bg)', color: 'var(--hc-info)' }
  if (estado === 'Cancelado') return { background: 'var(--hc-danger-bg)', color: 'var(--hc-danger)' }
  return { background: 'var(--hc-warning-bg)', color: 'var(--hc-warning)' }
}

/**
 * Colores sobrios de la lista (fondo suave + texto oscuro; el estado siempre va escrito):
 * esperando pago = ámbar, por despachar = azul, enviado = gris, entregado = verde, cancelado = gris apagado.
 */
export function estiloEstadoPedidoLista(
  pedido: Pick<PedidoMock, 'estado'>,
): { background: string; color: string } {
  switch (pedido.estado) {
    case 'Esperando pago':
      return { background: 'var(--hc-warning-bg)', color: 'var(--hc-warning)' }
    case 'Pendiente':
      return { background: 'var(--hc-info-bg)', color: 'var(--hc-info)' }
    case 'Entregado':
      return { background: 'var(--hc-success-bg)', color: 'var(--hc-success-text)' }
    default:
      return { background: 'var(--hc-surface-2)', color: 'var(--hc-text)' }
  }
}

/** Pide acción del negocio: cobrar (esperando pago) o despachar/entregar (pago confirmado sin enviar). */
export function necesitaAccionPedido(pedido: Pick<PedidoMock, 'estado'>): boolean {
  return pedido.estado === 'Esperando pago' || pedido.estado === 'Pendiente'
}
