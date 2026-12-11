import { useTranslation } from 'react-i18next'

/**
 * Vista cuando el ingreso con Google/Clerk tarda más de la cuenta: sin esto el usuario se quedaba mirando un
 * spinner para siempre si Clerk no terminaba (CSP, red, CAPTCHA…). Enlace normal (no router) para recargar limpio.
 */
export default function SsoTardanza() {
  const { t } = useTranslation()
  return (
    <>
      <p role="alert" className="max-w-sm font-display text-[17px] font-bold text-hc-n-900">{t('login.googleTarda')}</p>
      <a
        href="/login"
        className="inline-flex h-12 items-center justify-center rounded-xl bg-hc-blue-600 px-6 text-[15px] font-semibold text-white"
      >
        {t('login.googleTardaVolver')}
      </a>
    </>
  )
}
