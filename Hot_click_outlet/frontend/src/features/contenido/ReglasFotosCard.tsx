import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, TARJETA } from './estilos'

type Props = Readonly<{ aceptadas: boolean; onAceptar: () => void }>

const BIEN = ['bien1', 'bien2', 'bien3'] as const
const MAL = ['mal1', 'mal2'] as const

/** «Así deben ser tus fotos»: se ve antes de subir; la subida espera al «Entendí». */
export default function ReglasFotosCard({ aceptadas, onAceptar }: Props) {
  const { t } = useTranslation()
  return (
    <section className={TARJETA} aria-labelledby="reglas-fotos-titulo">
      <h3 id="reglas-fotos-titulo" className="font-display text-base font-bold text-hc-text">
        {t('contenido.reglas.titulo')}
      </h3>
      <ul className="mt-3 flex flex-col gap-2 text-sm text-hc-text">
        {BIEN.map((k) => (
          <li key={k} className="flex items-start gap-2">
            <span role="img" aria-label={t('contenido.reglas.okLabel')} className="font-bold text-hc-success-text">✓</span>
            <span>{t(`contenido.reglas.${k}`)}</span>
          </li>
        ))}
        {MAL.map((k) => (
          <li key={k} className="flex items-start gap-2">
            <span role="img" aria-label={t('contenido.reglas.noLabel')} className="font-bold text-hc-primary-text">✗</span>
            <span>{t(`contenido.reglas.${k}`)}</span>
          </li>
        ))}
      </ul>
      {aceptadas ? null : (
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <button type="button" className={BTN_CONTORNO} onClick={onAceptar}>
            {t('contenido.reglas.entendi')}
          </button>
          <p className="text-xs text-hc-muted">{t('contenido.reglas.pendiente')}</p>
        </div>
      )}
    </section>
  )
}
