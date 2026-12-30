import { texto, type Fila } from './normalizar'
import { estadoPedido, fechaHora } from './textos'

export type EstadoFicha = 'carga' | 'listo' | 'error'
export type Cargado = { id: string; estado: EstadoFicha; filas: Fila[] }

export type VistaFicha =
  | { vista: 'carga' }
  | { vista: 'error' }
  | { vista: 'vacio' }
  | { vista: 'lista'; filas: Fila[] }

/**
 * Qué mostrar en la ficha según el comprador de la ruta (QA: al pasar del comprador A al B nunca
 * se ven los pedidos de A ni una respuesta lenta de A encima de la de B).
 */
export function vistaFicha(idActual: string, cargado: Cargado | null): VistaFicha {
  if (!idActual) return { vista: 'error' }
  if (!cargado || cargado.id !== idActual) return { vista: 'carga' }
  if (cargado.estado === 'carga') return { vista: 'carga' }
  if (cargado.estado === 'error') return { vista: 'error' }
  return cargado.filas.length === 0 ? { vista: 'vacio' } : { vista: 'lista', filas: cargado.filas }
}

/** Línea de detalle de un pedido: fecha es-CR, negocio y estado en español (no cambia el dato). */
export function lineaPedido(fila: Fila): string {
  const fecha = fechaHora(texto(fila.fecha)) || 'Sin hora'
  const negocio = texto(fila.empresaNombre, 'Negocio')
  return `${fecha} · ${negocio} · ${estadoPedido(texto(fila.estado))}`
}
