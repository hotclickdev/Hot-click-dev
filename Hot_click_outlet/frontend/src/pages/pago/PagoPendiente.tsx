import PagoEnRevision from './PagoEnRevision'
import { useTranslation } from 'react-i18next'
import { tituloPendiente, subtituloPendiente } from './pagoHelpers'
import type { PagoResumen } from './pagoHelpers'

type PagoPendienteProps = {
  pagoData: PagoResumen | null
  pasarelaAprobada: boolean
  token: string | null
}

/**
 * Timeout: el pago sigue en revisión (webhook lento o pasarela ya aprobada). Figma `45:1640`.
 */
export default function PagoPendiente({ pagoData, pasarelaAprobada, token }: PagoPendienteProps) {
  const { t } = useTranslation()
  return (
    <PagoEnRevision
      titulo={tituloPendiente(pasarelaAprobada, t)}
      texto={subtituloPendiente(pasarelaAprobada, t)}
      numeroPedido={pagoData?.numeroPedido}
      token={token}
    />
  )
}
