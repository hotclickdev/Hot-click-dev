import { MOTIVOS_REPORTE } from '@/services/moderacionService'
import type { Id } from '@/types/api'

/** Límite que acepta el servidor para el detalle (@Size(max = 2000) en ReporteProductoCreateRequest). */
export const LIMITE_DETALLE = 2000

/** Motivo con el que arranca el formulario: el primero de la lista. */
export function motivoInicial(): string {
  return MOTIVOS_REPORTE[0].id
}

/** Estado inicial del formulario: motivo primero y detalle vacío. */
export function estadoInicial(): { motivo: string; detalle: string } {
  return { motivo: motivoInicial(), detalle: '' }
}

/** Datos que se envían: sin espacios de sobra y sin detalle si quedó vacío. */
export function datosReporte(
  productoId: Id,
  motivo: string,
  detalle: string,
): { productoId: Id; motivo: string; detalle?: string } {
  const limpio = detalle.trim().slice(0, LIMITE_DETALLE)
  return { productoId, motivo, detalle: limpio || undefined }
}
