import type { TelegramLinkUi } from './telegramVinculoHelpers'

export type EsperaVinculo = {
  link: TelegramLinkUi
  generadaEn: number
}

export type DecisionEspera = 'consultar' | 'vencido' | 'detener'

export function decidirConsultaEspera({ espera, vinculado, visible, ahora, minEsperaMs = 0 }: {
  espera: EsperaVinculo | null
  vinculado: boolean
  visible: boolean
  ahora: number
  minEsperaMs?: number
}): DecisionEspera {
  if (!espera || vinculado) return 'detener'
  if (!Number.isFinite(espera.link.expiraEnMin) || espera.link.expiraEnMin <= 0) return 'vencido'
  if (ahora - espera.generadaEn >= espera.link.expiraEnMin * 60_000) return 'vencido'
  if (!visible) return 'detener'
  if (minEsperaMs > 0 && ahora - espera.generadaEn < minEsperaMs) return 'detener'
  return 'consultar'
}
