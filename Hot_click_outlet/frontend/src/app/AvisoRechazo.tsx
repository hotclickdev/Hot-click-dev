import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { CONTACTO_SOPORTE_HREF } from './vendedorAvisosPerfil'

/** H-103: aviso al dueño de un negocio rechazado, con el motivo que escribió el admin y el contacto de soporte. */
export default function AvisoRechazo({ motivo }: Readonly<{ motivo: string | null }>) {
  const { t } = useTranslation()
  const externo = CONTACTO_SOPORTE_HREF.startsWith('http')
  const clase = 'mt-1 inline-flex min-h-11 items-center font-semibold underline'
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
      {externo ? (
        <a href={CONTACTO_SOPORTE_HREF} target="_blank" rel="noopener noreferrer" className={clase}>
          {t('admin.avisosRechazo.contacto')}
        </a>
      ) : (
        <Link to={CONTACTO_SOPORTE_HREF} className={clase}>{t('admin.avisosRechazo.contacto')}</Link>
      )}
    </div>
  )
}
