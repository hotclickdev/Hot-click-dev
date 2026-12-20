import type { NegocioPublico, PlanPublico } from '@/services/negocioService'

export const ETIQUETA_PLAN: Record<PlanPublico, string> = {
  EMPRENDEDOR: 'negocios.planEmprendedor',
  PYME: 'negocios.planPyme',
  NEGOCIO_PLUS: 'negocios.planNegocioPlus',
}

export function rutaTienda(negocio: Pick<NegocioPublico, 'slug'>): string {
  return `/tienda/${encodeURIComponent(negocio.slug)}`
}

/** Mínimo de letras para consultar negocios desde el buscador (evita una petición por tecla). */
export const MIN_LETRAS_BUSQUEDA_NEGOCIOS = 2

export function normalizarListaNegocios(data: unknown): NegocioPublico[] {
  if (!Array.isArray(data)) return []
  return data.filter((n): n is NegocioPublico => Boolean(n && typeof n === 'object' && (n as NegocioPublico).slug && (n as NegocioPublico).nombre))
}
