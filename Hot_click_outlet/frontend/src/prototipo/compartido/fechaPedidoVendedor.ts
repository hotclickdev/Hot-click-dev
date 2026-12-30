import { formatDateTime } from '@/utils/format'

/**
 * Fecha del pedido para el detalle del vendedor. El backend manda `2026-12-08T15:26:30.645894` (sin zona, con
 * microsegundos); se recortan a milisegundos para que cualquier navegador la lea y se muestra con el formateo del
 * proyecto («8 dic 2026, 03:26 p. m.»). Sin fecha legible devuelve «—» en vez de la cadena cruda.
 */
export function fechaHoraPedido(valor: string | null | undefined): string {
  const texto = (valor ?? '').trim()
  if (!texto) return '—'
  const fecha = new Date(texto.replace(/(\.\d{3})\d+/, '$1'))
  return Number.isNaN(fecha.getTime()) ? '—' : formatDateTime(fecha)
}
