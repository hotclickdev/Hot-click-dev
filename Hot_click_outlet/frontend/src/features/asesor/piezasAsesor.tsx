import { useTranslation } from 'react-i18next'
import type { CifraAsesor } from './asesorSse'
import { cuotaAgotada } from './asesorApi'
import useAsesorStore from './asesorStore'

export const BOTON_SECUNDARIO = 'inline-flex min-h-11 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text hover:bg-hc-surface-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--hc-focus-ring)] disabled:opacity-50'
export const BOTON_PRIMARIO = 'inline-flex min-h-11 items-center justify-center rounded-xl bg-hc-primary-boton px-4 text-sm font-semibold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--hc-focus-ring)] disabled:opacity-50'

/** Tres puntos con latido suave (transform y opacidad; quietos con «reducir movimiento») y el paso actual. */
export function Pensando({ texto }: { texto: string }) {
  return (
    <div className="flex items-center gap-2.5 text-sm text-hc-muted" data-testid="asesor-pensando">
      <span className="flex gap-1" aria-hidden="true">
        {[0, 1, 2].map((i) => (
          <span key={i} className="hc-asesor-punto size-2 rounded-full bg-[var(--hc-link)]" style={{ animationDelay: `${i * 160}ms` }} />
        ))}
      </span>
      {texto}
    </div>
  )
}

const SUGERENCIAS = ['agota', 'ventas', 'promocion'] as const

/** Preguntas para arrancar; también salen después de un rechazo por tema. */
export function ChipsAsesor() {
  const { t } = useTranslation()
  const enviar = useAsesorStore((s) => s.enviar)
  const bloqueado = useAsesorStore((s) => s.enviando || cuotaAgotada(s.uso))
  return (
    <div className="flex flex-wrap gap-2">
      {SUGERENCIAS.map((s) => (
        <button
          key={s}
          type="button"
          disabled={bloqueado}
          onClick={() => void enviar(t(`asesor.chips.${s}.pregunta`))}
          className="min-h-11 rounded-full border border-hc-border bg-hc-surface px-4 text-[13px] font-semibold text-[var(--hc-link)] hover:bg-hc-surface-2 focus-visible:outline-2 focus-visible:outline-[var(--hc-focus-ring)] disabled:opacity-50"
        >
          {t(`asesor.chips.${s}.titulo`)}
        </button>
      ))}
    </div>
  )
}

export function CifrasAsesor({ cifras }: { cifras: readonly CifraAsesor[] }) {
  return (
    <dl className="grid grid-cols-[repeat(auto-fit,minmax(100px,1fr))] gap-2">
      {cifras.map((c) => (
        <div key={c.etiqueta} className="flex flex-col-reverse justify-end rounded-[14px] border border-hc-border bg-hc-surface p-3">
          <dt className="text-xs text-hc-muted">{c.etiqueta}</dt>
          <dd className="font-display text-[17px] font-bold text-hc-text">{c.valor}</dd>
        </div>
      ))}
    </dl>
  )
}
