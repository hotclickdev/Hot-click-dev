import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { CONTACTO_SOPORTE_HREF } from './vendedorAvisosPerfil'

/** «Escribir a soporte» de los avisos del vendedor: WhatsApp si está configurado, si no la página de contacto. */
export default function EnlaceSoporte() {
  const { t } = useTranslation()
  const clase = 'mt-1 inline-flex min-h-11 items-center font-semibold underline'
  if (CONTACTO_SOPORTE_HREF.startsWith('http')) {
    return (
      <a href={CONTACTO_SOPORTE_HREF} target="_blank" rel="noopener noreferrer" className={clase}>
        {t('admin.avisosRechazo.contacto')}
      </a>
    )
  }
  return <Link to={CONTACTO_SOPORTE_HREF} className={clase}>{t('admin.avisosRechazo.contacto')}</Link>
}
