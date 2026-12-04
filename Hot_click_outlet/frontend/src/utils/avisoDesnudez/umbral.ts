/**
 * Regla del aviso de desnudez (nsfwjs). Solo `Porn` y `Hentai` cuentan; `Sexy` se ignora a propósito
 * (trajes de baño, ropa interior y lencería se venden). Es un aviso de cortesía: el servidor (#707) decide.
 */

export const UMBRAL_DESNUDEZ = 0.85
export const CLASES_AVISO = ['Porn', 'Hentai'] as const

export type Prediccion = { className: string; probability: number }
export type ResultadoRevision = 'ok' | 'dudosa'

export function evaluarPredicciones(predicciones: readonly Prediccion[]): ResultadoRevision {
  const dudosa = predicciones.some(
    (p) => (CLASES_AVISO as readonly string[]).includes(p.className)
      && Number.isFinite(p.probability)
      && p.probability >= UMBRAL_DESNUDEZ,
  )
  return dudosa ? 'dudosa' : 'ok'
}
