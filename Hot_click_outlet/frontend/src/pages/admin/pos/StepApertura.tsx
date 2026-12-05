import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { formatMontoPos } from './posHelpers'

const MONTOS_RAPIDOS = [0, 10000, 20000, 50000, 100000]
const MAX_MONTO = 10_000_000

/** Paso obligatorio antes de vender: el cajero abre el turno declarando el efectivo inicial de la caja. */
export default function StepApertura({ onAbrir, loading }: { onAbrir: (monto: number) => void; loading: boolean }) {
  const { t } = useTranslation()
  const [monto, setMonto] = useState(0)

  const cambiarMonto = (valor: string) => {
    const n = Number.parseInt(valor.replaceAll(/\D/g, ''), 10)
    setMonto(Number.isNaN(n) ? 0 : Math.min(n, MAX_MONTO))
  }

  return (
    <div className="flex flex-1 items-center justify-center p-6">
      <form
        className="w-full max-w-sm space-y-5 text-center"
        onSubmit={(e) => { e.preventDefault(); if (!loading) onAbrir(monto) }}
      >
        <div className="space-y-1">
          <h1 className="text-xl font-black" style={{ color: 'var(--hc-text)' }}>{t('pos.apertura.title')}</h1>
          <p className="text-sm" style={{ color: 'var(--hc-muted)' }}>{t('pos.apertura.subtitle')}</p>
        </div>

        <div className="space-y-2 text-left">
          <label htmlFor="pos-monto-inicial" className="text-xs font-semibold" style={{ color: 'var(--hc-muted)' }}>
            {t('pos.apertura.conteoLabel')}
          </label>
          <div
            className="flex items-center gap-2 rounded-xl px-4 py-3"
            style={{ backgroundColor: 'var(--hc-surface-2)', border: '1px solid var(--hc-border)' }}
          >
            <span className="font-bold" style={{ color: 'var(--hc-muted)' }}>₡</span>
            <input
              id="pos-monto-inicial"
              data-pos-monto-inicial
              inputMode="numeric"
              autoComplete="off"
              value={monto === 0 ? '' : formatMontoPos(monto)}
              placeholder="0"
              onChange={(e) => cambiarMonto(e.target.value)}
              className="w-full bg-transparent text-lg font-bold tabular-nums outline-none"
              style={{ color: 'var(--hc-text)' }}
            />
          </div>
          <div className="flex flex-wrap gap-2" role="group" aria-label={t('pos.apertura.montosRapidos')}>
            {MONTOS_RAPIDOS.map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => setMonto(m)}
                aria-pressed={monto === m}
                className="min-h-11 rounded-full px-4 text-sm font-semibold"
                style={monto === m
                  ? { background: 'var(--hc-primary-boton)', color: '#fff', border: '1px solid transparent' }
                  : { background: 'var(--hc-surface-2)', color: 'var(--hc-text)', border: '1px solid var(--hc-border)' }}
              >
                ₡{formatMontoPos(m)}
              </button>
            ))}
          </div>
        </div>

        <button
          type="submit"
          disabled={loading}
          className="w-full rounded-2xl py-4 text-base font-black transition-all hover:brightness-110 disabled:opacity-40"
          style={{ background: 'var(--hc-primary-boton)', color: '#fff' }}
        >
          {loading ? t('pos.apertura.abriendo') : t('pos.apertura.abrirTurnoMonto', { amount: formatMontoPos(monto) })}
        </button>
        <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.apertura.nota')}</p>
      </form>
    </div>
  )
}
