import { useTranslation } from 'react-i18next'

/**
 * Badge y titular del registro de emprendimiento.
 */
export default function EmprendimientoHeader() {
  const { t } = useTranslation()
  return (
    <>
      {/* Badge */}
      <div className="flex items-center gap-3 mb-5">
        <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full text-xs font-bold"
          style={{ background: 'rgba(231,59,51,0.08)', border: '1px solid rgba(231,59,51,0.22)', color: 'var(--hc-primary-text)', letterSpacing: '0.06em' }}>
          <span className="w-1.5 h-1.5 rounded-full bg-hc-primary animate-pulse"></span>
          <span>{t('register.negocio.badge')}</span>
        </div>
      </div>

      {/* Headline */}
      <div className="mb-7">
        <h1 className="font-black leading-[1.0] tracking-tight"
          style={{ fontSize: 'clamp(2rem, 6vw, 2.8rem)', color: 'var(--hc-text)' }}>{t('register.negocio.tituloRegistra')}</h1>
        <h1 className="font-black leading-[1.0] tracking-tight"
          style={{ fontSize: 'clamp(2rem, 6vw, 2.8rem)', color: 'var(--hc-primary-text)' }}>{t('register.negocio.tituloNegocio')}</h1>
        <div className="flex items-center gap-2 mt-3">
          <div className="w-5 h-[2px] rounded-full bg-hc-primary" />
          <p className="text-sm font-medium" style={{ color: 'var(--hc-muted)' }}>{t('register.negocio.subtitulo')}</p>
        </div>
      </div>
    </>
  )
}
