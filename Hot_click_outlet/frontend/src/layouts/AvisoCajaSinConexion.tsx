import { useTranslation } from 'react-i18next'
import { useConexionComprador } from '@/components/comprador/estados/useConexionComprador'

/** Aviso de caja sin internet: va arriba del contenido, en el flujo, sin tapar la pantalla. */
export default function AvisoCajaSinConexion() {
  const { t } = useTranslation()
  const { enLinea } = useConexionComprador()
  if (enLinea) return null
  return (
    <div
      role="status"
      aria-live="polite"
      className="w-full px-4 py-2 text-center text-[13px] font-semibold leading-[normal]"
      style={{
        backgroundColor: 'var(--hc-warning-bg)',
        color: 'var(--hc-warning)',
        borderBottom: '1px solid var(--hc-warning)',
      }}
    >
      {t('pos.avisoSinConexion')}
    </div>
  )
}
