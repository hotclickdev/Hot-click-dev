import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'

/**
 * Entrada a «Vincular Telegram» desde Notificaciones: antes era una fila aparte en Opciones (misma función: dónde
 * recibir avisos). La pantalla de destino y su capacidad (solo el dueño) no cambian.
 */
export default function TelegramEnNotificaciones({ to }: { to: string }) {
  const { t } = useTranslation()
  const p = 'admin.vendedor.notificaciones.telegram.'
  return (
    <section aria-labelledby="notif-telegram" className="mt-6 rounded-xl border border-hc-border bg-hc-surface p-4">
      <h2 id="notif-telegram" className="text-sm font-bold text-hc-text">{t(`${p}titulo`)}</h2>
      <p className="mt-1 text-xs text-hc-muted">{t(`${p}desc`)}</p>
      <Link
        to={to}
        className="mt-3 inline-flex min-h-11 items-center rounded-full bg-hc-primary-boton px-5 text-sm font-semibold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
      >
        {t(`${p}boton`)}
      </Link>
    </section>
  )
}
