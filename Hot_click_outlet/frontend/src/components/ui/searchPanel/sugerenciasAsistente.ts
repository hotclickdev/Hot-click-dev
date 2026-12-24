import type { TFunction } from 'i18next'
import { recortarConsulta } from '@/pages/catalogo/buscarExplorar'
import { CONSULTAS_ASISTENTE } from '@/pages/home/homeCompraHelpers'

/**
 * Textos que el buscador ofrece para preguntarle al asistente. Con algo escrito: eso mismo y dos ideas a partir de eso;
 * con la caja vacía, las consultas de ejemplo del inicio. Al elegir uno se abre el chat con el texto escrito, sin enviar.
 */
export function sugerenciasAsistente(consulta: string, t: TFunction): string[] {
  const q = recortarConsulta(consulta)
  if (!q) return CONSULTAS_ASISTENTE.map((clave) => t(clave))
  return [q, t('search.askIdeaGift', { q }), t('search.askIdeaPrice', { q })]
}
