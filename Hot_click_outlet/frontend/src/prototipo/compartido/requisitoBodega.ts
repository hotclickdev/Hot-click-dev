/**
 * El servidor rechaza el alta de un producto si el negocio no tiene ninguna bodega
 * («Creá una bodega antes de publicar»). Estas reglas puras deciden cuándo avisarlo antes de que falle al guardar.
 */
export type EstadoRequisitoBodega = 'cargando' | 'falta' | 'ok'

/** `null` = todavía cargando o la consulta falló: nunca se bloquea por una duda (el servidor valida igual). */
export function estadoRequisitoBodega(cantidadBodegas: number | null): EstadoRequisitoBodega {
  if (cantidadBodegas === null) return 'cargando'
  return cantidadBodegas > 0 ? 'ok' : 'falta'
}
