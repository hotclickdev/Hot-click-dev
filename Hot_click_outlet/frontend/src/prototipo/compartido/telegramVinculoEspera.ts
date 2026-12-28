import type { TelegramLinkUi } from './telegramVinculoHelpers'

export type EsperaVinculo = {
  link: TelegramLinkUi
  generadaEn: number
}

export type DecisionEspera = 'consultar' | 'vencido' | 'detener'

export function decidirConsultaEspera({ espera, vinculado, visible, ahora }: {
  espera: EsperaVinculo | null
  vinculado: boolean
  visible: boolean
  ahora: number
}): DecisionEspera {
  if (!espera || vinculado) return 'detener'
  if (ahora - espera.generadaEn >= espera.link.expiraEnMin * 60_000) return 'vencido'
  if (!visible) return 'detener'
  return 'consultar'
}
