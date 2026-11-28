import { formatMiles } from '@/utils/format'
import type { TonoChip } from './piezas'

/* Textos de presentación de la consola: no cambian el dato, solo cómo se lee. */

export function cifra(valor: number | null | undefined): string {
  if (valor == null) return '—'
  return formatMiles(valor)
}

/** Texto y tono del chip para el estado de un negocio (solo presentación: el valor no cambia). */
export function estadoNegocio(estado: string): { texto: string; tono: TonoChip } {
  const clave = estado.trim().toUpperCase()
  if (clave === 'ACTIVO') return { texto: 'Activo', tono: 'ok' }
  if (clave === 'PENDIENTE_APROBACION' || clave === 'PENDIENTE') return { texto: 'Pendiente', tono: 'aviso' }
  if (clave === 'SUSPENDIDO') return { texto: 'Suspendido', tono: 'alerta' }
  if (clave === 'INACTIVO') return { texto: 'Inactivo', tono: 'alerta' }
  if (clave === 'RECHAZADO') return { texto: 'Rechazado', tono: 'alerta' }
  if (clave === 'TEMPORAL') return { texto: 'Temporal', tono: 'azul' }
  if (!clave) return { texto: '—', tono: 'neutro' }
  const legible = clave.split('_').join(' ').toLowerCase()
  return { texto: legible.charAt(0).toUpperCase() + legible.slice(1), tono: 'neutro' }
}

/** Nombre legible del plan (EMPRENDEDOR, PYME, NEGOCIO_PLUS); si no lo conoce, lo deja como viene. */
export function textoPlan(plan: string): string {
  const clave = plan.trim().toUpperCase()
  if (clave === 'EMPRENDEDOR') return 'Emprendedor'
  if (clave === 'PYME') return 'PyME'
  if (clave === 'NEGOCIO_PLUS' || clave === 'NEGOCIOPLUS') return 'Negocio Plus'
  return plan
}
