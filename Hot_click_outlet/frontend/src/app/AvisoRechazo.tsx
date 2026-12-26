import { useTranslation } from 'react-i18next'
import EnlaceSoporte from './EnlaceSoporte'

/** H-103: aviso al dueño de un negocio rechazado, con el motivo que escribió el admin y el contacto de soporte. */
export default function AvisoRechazo({ motivo }: Readonly<{ motivo: string | null }>) {
  const { t } = useTranslation()
  return (
    <div
      role="alert"
      data-testid="aviso-rechazo"
      className="mx-5 mb-4 rounded-xl px-4 py-3 text-sm"
      style={{ background: 'var(--hc-danger-bg)', color: 'var(--hc-danger)', border: '1px solid var(--hc-border)' }}
    >
      <p className="font-semibold">
        {motivo ? t('admin.avisosRechazo.conMotivo', { motivo }) : t('admin.avisosRechazo.sinMotivo')}
      </p>
      <p className="mt-1 text-xs opacity-90">{t('admin.avisosRechazo.accion')}</p>
      <EnlaceSoporte />
    </div>
  )
}
