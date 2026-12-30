import { useTranslation } from 'react-i18next'

/**
 * La caja se abre sola al entrar (sin preguntar el monto). Esta pantalla solo sale si esa apertura falló:
 * ofrece reintentar y no pide ningún dato.
 */
export default function StepApertura({ onAbrir, loading }: { onAbrir: () => void; loading: boolean }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-1 items-center justify-center p-6">
      <div className="w-full max-w-sm space-y-5 text-center" role="alert">
        <div className="space-y-1">
          <h1 className="text-xl font-black" style={{ color: 'var(--hc-text)' }}>{t('pos.apertura.title')}</h1>
          <p className="text-sm" style={{ color: 'var(--hc-muted)' }}>{t('pos.apertura.subtitle')}</p>
        </div>
        <button
          type="button"
          onClick={onAbrir}
          disabled={loading}
          className="min-h-11 w-full rounded-2xl py-4 text-base font-black transition-all hover:brightness-110 disabled:opacity-40"
          style={{ background: 'var(--hc-primary-boton)', color: '#fff' }}
        >
          {loading ? t('pos.apertura.abriendo') : t('pos.apertura.reintentar')}
        </button>
      </div>
    </div>
  )
}
