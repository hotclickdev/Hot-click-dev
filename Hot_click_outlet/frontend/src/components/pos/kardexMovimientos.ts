const NOMBRES_TIPO: Record<string, string> = {
  VENTA:              'Venta en caja',
  VENTA_POS:          'Venta en caja',
  COMPRA:             'Compra',
  AJUSTE_ENTRADA:     'Ajuste de entrada',
  AJUSTE_SALIDA:      'Ajuste de salida',
  RESERVA:            'Reserva',
  LIBERACION_RESERVA: 'Reserva liberada',
  DEVOLUCION:         'Devolución',
  TRANSFERENCIA:      'Transferencia',
}

/** Nombre legible del tipo de movimiento; un tipo desconocido se muestra como hoy (guiones por espacios). */
export function nombreTipo(tipo?: string): string {
  if (!tipo) return '—'
  return NOMBRES_TIPO[tipo] ?? tipo.replaceAll('_', ' ')
}

/** Diferencia de unidades con signo; si falta un número de stock muestra «—» en lugar de NaN. */
export function diferenciaUnidades(antes?: number, despues?: number): string {
  if (!Number.isFinite(antes) || !Number.isFinite(despues)) return '—'
  const dif = Number(despues) - Number(antes)
  return `${dif >= 0 ? '+' : ''}${dif}`
}

/** Suma una página sin repetir: un movimiento nuevo entre consultas corre la paginación. */
export function sumarMovimientos<T extends { id?: unknown }>(actuales: T[], nuevos: T[]): T[] {
  const vistos = new Set(actuales.map((m) => m.id))
  return [...actuales, ...nuevos.filter((m) => m.id === undefined || !vistos.has(m.id))]
}
