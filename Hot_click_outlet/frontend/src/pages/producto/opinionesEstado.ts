import type { Id } from '@/types/api'
import type { OpinionProducto } from './productoHelpers'

/** Carga de opiniones, marcada con el producto al que pertenece: una respuesta de otro producto no se muestra. */
export type CargaOpiniones =
  | { estado: 'cargando'; productoId: Id | null }
  | { estado: 'listo'; productoId: Id; opiniones: OpinionProducto[] }
  | { estado: 'error'; productoId: Id }

export type VistaOpiniones = 'cargando' | 'vacio' | 'lista' | 'error'

/**
 * Qué pinta la sección de opiniones de la ficha (QA C-26 de «Mis pedidos», mismo criterio). Un fallo de red
 * nunca termina en «Todavía no tiene opiniones»: carga y error tienen su propio espacio. Sin `productoId` no
 * se pide nada ni se muestra error, y mientras llega la respuesta de otro producto no se ven las anteriores.
 */
export function vistaOpiniones(productoId: Id | undefined, carga: CargaOpiniones): VistaOpiniones {
  if (productoId == null) return 'vacio'
  if (carga.productoId !== productoId) return 'cargando'
  if (carga.estado === 'cargando') return 'cargando'
  if (carga.estado === 'error') return 'error'
  return carga.opiniones.length === 0 ? 'vacio' : 'lista'
}
