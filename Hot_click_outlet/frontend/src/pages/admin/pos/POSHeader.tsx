import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import TextoFlecha from '@/components/ui/TextoFlecha'
import { HotClickMark } from '@/components/ui/BrandLogo'
import ThemeToggle from '@/components/ui/ThemeToggle'
import useRutaPanel from '@/app/useRutaPanel'
import useAuthStore from '@/store/authStore'
import { useBaseCaja } from './baseCaja'
import type { PosStep, PosTurno } from './posHelpers'
import { posUi } from './posApariencia'
import PosReporteModal from './PosReporteModal'
import PosRetiroTelegramModal from './PosRetiroTelegramModal'

/**
 * Chrome utilitario de la caja. El título “Caja (POS)” vive en StepVenta (Figma 71:128).
 */
export default function POSHeader({ userName, turno, step, mostrarVolverSistema, onCerrarTurno }: {
  userName?: string | null
  turno: PosTurno | null
  step: PosStep | string
  mostrarVolverSistema?: boolean
  /** Abre el cierre de turno (conteo de efectivo y cuadre). */
  onCerrarTurno?: () => void
}) {
  const { t } = useTranslation()
  const rutaPanel = useRutaPanel()
  const baseCaja = useBaseCaja()
  const empresaNombre = useAuthStore((s) => s.empresaNombre)
  const [reporteAbierto, setReporteAbierto] = useState(false)
  const [retiroAbierto, setRetiroAbierto] = useState(false)
  const enVenta = step === 'venta'
  const labels: Record<string, string> = {
    apertura: t('pos.header.stepApertura'),
    cobro: t('pos.header.stepCobro'),
    qr: t('pos.header.stepQr'),
    recibo: t('pos.header.stepRecibo'),
  }
  const chipSec = { backgroundColor: posUi.panel, color: posUi.muted, border: `1px solid ${posUi.borde}` }

  return (
    <div
      className="flex shrink-0 flex-wrap items-center gap-x-2 gap-y-1 px-3 py-2 sm:gap-3 sm:px-4 sm:py-2.5"
      style={{ backgroundColor: posUi.barra, borderBottom: `1.5px solid ${posUi.borde}` }}
    >
      <div className="mr-1 flex items-center gap-2">
        <HotClickMark size={24} className="shrink-0" />
        {!enVenta && labels[step] ? (
          <span className="hidden text-sm font-bold sm:block" style={{ color: posUi.texto }}>
            {labels[step]}
          </span>
        ) : (
          <span className="hidden text-sm font-bold tracking-wider sm:block" style={{ color: posUi.texto }}>
            {t('pos.common.pos')}
          </span>
        )}
      </div>

      {mostrarVolverSistema ? (
        <Link
          to={rutaPanel}
          className="inline-flex min-h-11 items-center rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-all hover:bg-[var(--hc-surface-2)]"
          style={chipSec}
        >
          <TextoFlecha dir="atras">{t('pos.header.panel')}</TextoFlecha>
        </Link>
      ) : null}

      {turno ? (
        <div
          className="hidden items-center gap-1.5 rounded-lg px-2.5 py-1 sm:flex"
          style={{ backgroundColor: 'rgba(23,138,80,0.08)', border: '1px solid rgba(23,138,80,0.2)' }}
        >
          <span className="size-1.5 animate-pulse rounded-full bg-[var(--hc-success)]" />
          <span className="text-xs font-bold" style={{ color: 'var(--hc-success-text)' }}>{t('pos.common.turnoActivo')}</span>
        </div>
      ) : null}

      <div className="flex-1" />

      <ThemeToggle className="min-h-11 min-w-11 flex shrink-0 items-center justify-center" />

      {turno && onCerrarTurno ? (
        <button
          type="button"
          onClick={onCerrarTurno}
          className="inline-flex min-h-11 items-center rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-all hover:bg-[var(--hc-surface-2)]"
          style={chipSec}
        >
          {t('pos.caja.cerrarTurno')}
        </button>
      ) : null}

      <Link
        to={`${baseCaja}/historial`}
        className="inline-flex min-h-11 items-center rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-all hover:bg-[var(--hc-surface-2)]"
        style={chipSec}
      >
        {t('pos.header.historial')}
      </Link>

      <button
        type="button"
        onClick={() => setRetiroAbierto(true)}
        className="inline-flex min-h-11 items-center rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-all hover:bg-[var(--hc-surface-2)]"
        style={chipSec}
      >
        {t('pos.retiroTg.boton')}
      </button>

      <button
        type="button"
        onClick={() => setReporteAbierto(true)}
        className="inline-flex min-h-11 items-center rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-all hover:bg-[var(--hc-surface-2)]"
        style={chipSec}
        aria-label={t('pos.reporte.botonAria')}
      >
        {t('pos.header.reportar')}
      </button>

      <div className="flex items-center gap-2 pl-2" style={{ borderLeft: `1px solid ${posUi.borde}` }}>
        <div
          className="flex size-7 shrink-0 items-center justify-center rounded-full text-xs font-bold"
          style={{ backgroundColor: 'var(--hc-primary-boton)', color: '#fff' }}
        >
          {userName?.[0]?.toUpperCase() ?? 'C'}
        </div>
        <div className="hidden min-w-0 lg:block">
          <p className="truncate text-xs" style={{ color: posUi.muted }}>{userName}</p>
          {empresaNombre ? (
            <p className="truncate text-[10px]" style={{ color: posUi.muted }}>{empresaNombre}</p>
          ) : null}
        </div>
      </div>

      <PosRetiroTelegramModal open={retiroAbierto} onClose={() => setRetiroAbierto(false)} />

      <PosReporteModal
        open={reporteAbierto}
        onClose={() => setReporteAbierto(false)}
        pasoActual={String(step)}
      />
    </div>
  )
}
