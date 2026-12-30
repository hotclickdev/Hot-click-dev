import { useTranslation } from 'react-i18next'
import TrustGlyph from '../TrustGlyph'
import CloseIcon from '../CloseIcon'
import type { ToastItem, ToastType } from './marcoToast'

function tipoGlifoToast(type: ToastType) {
  if (type === 'success') return 'check'
  if (type === 'error') return 'error'
  if (type === 'warning') return 'alerta'
  return 'info'
}

const ICON_BG: Record<ToastType, string> = {
  success: 'var(--hc-success)',
  error: 'var(--hc-red-500)',
  warning: 'var(--hc-warning)',
  info: 'var(--hc-blue-500)',
}

const ICONO_FIGMA: Record<ToastType, string> = {
  success: 'bg-hc-success-bg text-hc-success-text',
  error: 'bg-hc-red-50 text-hc-red-600',
  warning: 'bg-hc-warning-bg text-hc-warning',
  info: 'bg-hc-blue-50 text-hc-blue-600',
}

type ContenidoProps = { t: ToastItem; onCerrar: (id: number) => void }

export function ContenidoToast({ t, onCerrar }: ContenidoProps) {
  return t.variante === 'figma' ? <ContenidoFigma t={t} onCerrar={onCerrar} /> : <ContenidoClasico t={t} onCerrar={onCerrar} />
}

function ContenidoClasico({ t, onCerrar }: ContenidoProps) {
  const { t: traducir } = useTranslation()
  return (
    <>
      <span
        className="flex items-center justify-center shrink-0 rounded-full text-[11px] font-extrabold"
        style={{ width: 20, height: 20, marginTop: 1, background: ICON_BG[t.type] || ICON_BG.info, color: '#FFFFFF' }}
        aria-hidden="true"
      >
        <TrustGlyph tipo={tipoGlifoToast(t.type)} className="w-3 h-3" />
      </span>
      <p className="text-sm leading-snug flex-1 min-w-0 wrap-anywhere">{t.message}</p>
      {t.accion && (
        <button type="button"
          onClick={() => { t.accion?.onClick(); onCerrar(t.id) }}
          className="shrink-0 text-sm font-semibold underline hover:no-underline"
          style={{ marginTop: 1 }}
        >
          {t.accion.label}
        </button>
      )}
      <button type="button"
        onClick={() => onCerrar(t.id)}
        aria-label={traducir('comprador.app.toastCerrar')}
        className="relative shrink-0 flex items-center justify-center rounded opacity-60 hover:opacity-100 transition-opacity after:absolute after:-inset-y-[13px] after:-left-[10px] after:-right-4"
        style={{ width: 18, height: 18, marginTop: 1 }}
      >
        <CloseIcon className="w-3 h-3" />
      </button>
    </>
  )
}

function ContenidoFigma({ t, onCerrar }: ContenidoProps) {
  const { t: traducir } = useTranslation()
  return (
    <>
      <span aria-hidden="true" className={`flex size-7 shrink-0 items-center justify-center rounded-full ${ICONO_FIGMA[t.type] || ICONO_FIGMA.info}`}>
        <TrustGlyph tipo={tipoGlifoToast(t.type)} className="size-4" />
      </span>
      <p className="min-w-0 flex-1 text-[14px] font-semibold leading-[18px] text-hc-n-900 wrap-anywhere">{t.message}</p>
      {t.accion && (
        <button
          type="button"
          onClick={() => { t.accion?.onClick(); onCerrar(t.id) }}
          className="shrink-0 text-[14px] font-semibold text-hc-blue-600"
        >
          {t.accion.label}
        </button>
      )}
      <button
        type="button"
        onClick={() => onCerrar(t.id)}
        aria-label={traducir('comprador.app.toastCerrar')}
        className="relative flex size-7 shrink-0 items-center justify-center rounded-full text-hc-n-600 hover:bg-hc-n-100 hover:text-hc-n-900 after:absolute after:left-1/2 after:top-1/2 after:size-11 after:-translate-x-1/2 after:-translate-y-1/2"
      >
        <CloseIcon className="size-4" />
      </button>
    </>
  )
}
