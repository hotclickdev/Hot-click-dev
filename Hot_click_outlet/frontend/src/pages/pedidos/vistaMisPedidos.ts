import { esSinConexion } from '@/components/comprador/estados/conexionHelpers'

export type VistaMisPedidos = 'cargando' | 'sinConexion' | 'error' | 'detalle' | 'noEncontrado' | 'vacio' | 'lista'

type EstadoCarga = {
  cargando: boolean
  /** Error de la carga del historial (axios), o `null` si cargó. */
  error: unknown
  cantidad: number
  numeroDetalle: string | null
  hayDetalle: boolean
}

/**
 * Qué pinta «Mis pedidos» (QA C-26). Un error de carga nunca termina en «Todavía no tenés pedidos» ni en «No
 * encontramos este pedido»: sin red se muestra la pantalla de sin conexión y cualquier otro error, un aviso con
 * Reintentar.
 */
export function vistaMisPedidos(estado: EstadoCarga, nav?: Pick<Navigator, 'onLine'>): VistaMisPedidos {
  if (estado.cargando) return 'cargando'
  if (estado.error) return esSinConexion(estado.error, nav) ? 'sinConexion' : 'error'
  if (estado.numeroDetalle) return estado.hayDetalle ? 'detalle' : 'noEncontrado'
  return estado.cantidad === 0 ? 'vacio' : 'lista'
}
