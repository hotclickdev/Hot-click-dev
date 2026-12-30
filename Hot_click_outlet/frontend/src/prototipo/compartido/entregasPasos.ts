import type { EstadoPedidoVendedor } from './estadoPedidoVendedor'

/**
 * Lógica pura de «Entregas»: en qué etapa está un pedido y cuál es su único siguiente paso. No toca la red; la
 * pantalla ejecuta el paso con `ejecutarPaso` (pedidosVendedorApi). Las transiciones son las que ya acepta el backend
 * (`PedidoEstadoMaquina`): PAGADO → PREPARANDO / LISTO_RETIRO / ENVIADO / ENTREGADO, LISTO_RETIRO → ENVIADO / ENTREGADO.
 */

/** Cómo se entrega el pedido. `correos` es todo lo que va con guía (domicilio y encomienda). */
export type ModoEntrega = 'retiro' | 'propia' | 'correos'

export type EtapaEntrega = 'porPreparar' | 'listo' | 'enCamino' | 'entregado' | 'cancelado'

export const ETAPAS_TABLERO = ['porPreparar', 'listo', 'enCamino', 'entregado'] as const

export type AccionPaso = 'preparar' | 'retirado' | 'salir' | 'entregadoNegocio' | 'correos'

export type PedidoParaPasos = Readonly<{
  estado: EstadoPedidoVendedor
  estadoBackend?: string
  pagaAlRetirar?: boolean
  retiroEnTienda?: boolean
  entregaPropia?: boolean
}>

export function modoEntrega(pedido: Pick<PedidoParaPasos, 'retiroEnTienda' | 'entregaPropia' | 'pagaAlRetirar'>): ModoEntrega {
  if (pedido.retiroEnTienda === true || pedido.pagaAlRetirar === true) return 'retiro'
  if (pedido.entregaPropia === true) return 'propia'
  return 'correos'
}

/** Estados del backend que ya cuentan como «Listo» (el negocio ya lo preparó). */
const ESTADOS_LISTO: ReadonlySet<string> = new Set(['PREPARANDO', 'EN_PREPARACION', 'LISTO_RETIRO'])

export function etapaEntrega(pedido: PedidoParaPasos): EtapaEntrega {
  switch (pedido.estado) {
    case 'Cancelado':
      return 'cancelado'
    case 'Entregado':
      return 'entregado'
    case 'Enviado':
      return 'enCamino'
    case 'Pendiente':
      return ESTADOS_LISTO.has((pedido.estadoBackend ?? '').toUpperCase()) ? 'listo' : 'porPreparar'
    default:
      // «Esperando pago»: todavía no hay nada que preparar; se ve en «Por preparar» con el aviso.
      return 'porPreparar'
  }
}

export type Paso = Readonly<{
  accion: AccionPaso
  /** Clave i18n del botón. */
  texto: string
  /** Pide el número de guía (opcional) en la misma tarjeta. */
  guia?: boolean
}>

const PASO = {
  preparar: { accion: 'preparar', texto: 'entregas.accion.preparar' },
  retirado: { accion: 'retirado', texto: 'entregas.accion.retirado' },
  salir: { accion: 'salir', texto: 'entregas.accion.salir' },
  entregado: { accion: 'entregadoNegocio', texto: 'entregas.accion.entregado' },
  correos: { accion: 'correos', texto: 'entregas.accion.correos', guia: true },
} as const satisfies Record<string, Paso>

/** El único botón lleno del pedido, o null si no hay nada que hacer (esperando pago, Correos en camino, cerrado). */
export function pasoPrincipal(pedido: PedidoParaPasos): Paso | null {
  if (pedido.estado === 'Esperando pago' || pedido.estado === 'Cancelado' || pedido.estado === 'Entregado') return null
  const modo = modoEntrega(pedido)
  const etapa = etapaEntrega(pedido)
  if (modo === 'retiro') {
    // Efectivo al retirar: el backend no deja prepararlo antes de cobrar; solo se cierra al retirar.
    if (pedido.pagaAlRetirar === true || etapa === 'listo' || etapa === 'enCamino') return PASO.retirado
    return PASO.preparar
  }
  if (modo === 'propia') {
    if (etapa === 'porPreparar') return PASO.preparar
    if (etapa === 'listo') return PASO.salir
    return PASO.entregado
  }
  if (etapa === 'porPreparar') return PASO.preparar
  if (etapa === 'listo') return PASO.correos
  return null
}

/**
 * Atajo opcional para negocios chicos: desde «Por preparar» se puede ir directo al final sin pasar por «Listo».
 * Preparar y avisar al cliente nunca es obligatorio.
 */
export function pasoSaltar(pedido: PedidoParaPasos): Paso | null {
  if (etapaEntrega(pedido) !== 'porPreparar' || pedido.estado !== 'Pendiente') return null
  if (pedido.pagaAlRetirar === true) return null
  const modo = modoEntrega(pedido)
  if (modo === 'retiro') return PASO.retirado
  if (modo === 'propia') return PASO.entregado
  return PASO.correos
}

/** Cerrar un retiro en efectivo también registra el cobro en el backend: ese paso se confirma antes de guardarlo. */
export function registraCobro(pedido: PedidoParaPasos, paso: Paso): boolean {
  return pedido.pagaAlRetirar === true && paso.accion === 'retirado'
}

/** El pedido va por Correos y ya salió: avanza solo con el rastreo, el negocio no hace nada. */
export function avanzaSolo(pedido: PedidoParaPasos): boolean {
  return modoEntrega(pedido) === 'correos' && etapaEntrega(pedido) === 'enCamino'
}

/** Estado del backend al que lleva «Ya lo preparé»: en retiro avisa al cliente («listo para retirar»). */
export function estadoAlPreparar(pedido: Pick<PedidoParaPasos, 'retiroEnTienda'>): 'LISTO_RETIRO' | 'PREPARANDO' {
  return pedido.retiroEnTienda === true ? 'LISTO_RETIRO' : 'PREPARANDO'
}

export type FiltroEtapa = 'Todos' | EtapaEntrega

export const FILTROS_ETAPA: readonly FiltroEtapa[] = ['Todos', 'porPreparar', 'listo', 'enCamino', 'entregado', 'cancelado']

export function filtrarPorEtapa<T extends PedidoParaPasos>(pedidos: readonly T[], filtro: FiltroEtapa): T[] {
  if (filtro === 'Todos') return [...pedidos]
  return pedidos.filter((p) => etapaEntrega(p) === filtro)
}

export function contarPorEtapa(pedidos: readonly PedidoParaPasos[]): Record<EtapaEntrega, number> {
  const cuenta: Record<EtapaEntrega, number> = { porPreparar: 0, listo: 0, enCamino: 0, entregado: 0, cancelado: 0 }
  for (const p of pedidos) cuenta[etapaEntrega(p)] += 1
  return cuenta
}

/** «HotClick lo lleva» se ofrece mientras el pedido sigue en el negocio y no es retiro (con retiro no hay nada que llevar). */
export function puedePedirHotclick(pedido: PedidoParaPasos): boolean {
  if (pedido.estado !== 'Pendiente' || modoEntrega(pedido) === 'retiro') return false
  const etapa = etapaEntrega(pedido)
  return etapa === 'porPreparar' || etapa === 'listo'
}
