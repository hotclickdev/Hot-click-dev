import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { MARCO_BARRA_COOKIES } from './marcoBarraCookies'

const BOTON = 'flex min-h-11 flex-1 items-center justify-center rounded-[12px] px-4 text-[14px] font-semibold leading-[18px] sm:flex-none'

export type BarraCookiesProps = Readonly<{ onConfigurar: () => void; onAceptarTodo: () => void }>

/** Contenido de la barra compacta: `cookies.title` + `cookies.moreInfo` y 2 botones de 44 px. Ninguno es rojo. */
export function ContenidoBarraCookies({ onConfigurar, onAceptarTodo }: BarraCookiesProps) {
  const { t } = useTranslation()
  return (
    <>
      <p className="text-[13px] leading-[18px] text-hc-n-900 sm:whitespace-nowrap">
        <span className="font-semibold">{t('cookies.title')}.</span>{' '}
        <Link to="/cookies" className="underline underline-offset-2">{t('cookies.moreInfo')}</Link>
      </p>
      <div className="flex gap-2">
        <button type="button" onClick={onConfigurar} className={`${BOTON} border border-hc-n-200 bg-hc-n-0 text-hc-n-900 hover:bg-hc-n-50`}>
          {t('cookies.configure')}
        </button>
        <button type="button" onClick={onAceptarTodo} className={`${BOTON} bg-hc-n-900 text-hc-n-0 hover:opacity-90`}>
          {t('cookies.acceptAll')}
        </button>
      </div>
    </>
  )
}

/** Barra sin animación: respaldo si no se pudo bajar la animada. */
export function BarraCookies(props: BarraCookiesProps) {
  const { t } = useTranslation()
  return <section aria-label={t('cookies.title')} {...MARCO_BARRA_COOKIES}><ContenidoBarraCookies {...props} /></section>
}
