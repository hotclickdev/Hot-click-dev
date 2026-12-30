import type { PasoOnboarding } from '@/pages/plataforma/tiendaRapida'

const TERMINADO = new Set(['HECHO', 'OMITIDO'])

/** Porcentaje de pasos HECHO u OMITIDO; sin pasos vale 0. */
export function avanceDe(pasos: PasoOnboarding[]): number {
  if (!pasos.length) return 0
  return Math.round((pasos.filter((p) => TERMINADO.has(p.estado)).length / pasos.length) * 100)
}

/** Guía completa solo con pasos cargados y todos HECHO u OMITIDO; una lista vacía no es completa. */
export function guiaCompleta(pasos: PasoOnboarding[]): boolean {
  return pasos.length > 0 && pasos.every((p) => TERMINADO.has(p.estado))
}
