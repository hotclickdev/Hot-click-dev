import { useEffect, useId, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { XMarkIcon } from '@heroicons/react/24/outline'
import { HotClickMark } from '@/components/ui/BrandLogo'
import { VELO_HOJA } from '@/components/ui/sistema/estilosHoja'
import { useFocusTrap } from '@/hooks/useFocusTrap'
import type { PlanConfig } from '@/prototipo/compartido/plan'
import useAsesorStore from './asesorStore'
import AsesorConversacion from './AsesorConversacion'
import AsesorPregunta from './AsesorPregunta'
import { useEsMovil } from './useAsesor'

/**
 * Cajón del Asesor. PC: a la derecha y sin velo, para seguir trabajando en la pantalla (Tab da la vuelta dentro
 * mientras el foco está en el cajón). Móvil: hoja inferior modal con velo. Escape cierra en los dos.
 */
export default function AsesorCajon({ plan }: { plan: PlanConfig }) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const panelRef = useRef<HTMLDivElement>(null)
  const campoRef = useRef<HTMLTextAreaElement>(null)
  const esMovil = useEsMovil()
  const cerrar = useAsesorStore((s) => s.cerrar)
  const cargarInicio = useAsesorStore((s) => s.cargarInicio)

  useFocusTrap(panelRef, true, 'contenedor', !esMovil)

  useEffect(() => { void cargarInicio() }, [cargarInicio])

  // En PC se puede escribir de una vez; en móvil no se abre el teclado sin que la persona toque el campo.
  useEffect(() => {
    if (!esMovil) campoRef.current?.focus({ preventScroll: true })
  }, [esMovil])

  useEffect(() => {
    const alTeclear = (e: KeyboardEvent) => {
      if (e.key !== 'Escape' || e.defaultPrevented) return
      if (esMovil || panelRef.current?.contains(document.activeElement)) cerrar()
    }
    document.addEventListener('keydown', alTeclear)
    return () => document.removeEventListener('keydown', alTeclear)
  }, [cerrar, esMovil])

  return (
    <>
      <div aria-hidden="true" onClick={cerrar} className={`hc-hoja-velo fixed inset-0 z-40 md:hidden ${VELO_HOJA}`} />
      <div
        ref={panelRef}
        role="dialog"
        aria-modal={esMovil ? true : undefined}
        aria-labelledby={idTitulo}
        tabIndex={-1}
        className="hc-asesor-panel fixed inset-x-0 bottom-0 z-[45] flex h-[88dvh] flex-col rounded-t-2xl border border-hc-border bg-hc-surface text-hc-text outline-none md:inset-y-0 md:left-auto md:right-0 md:h-dvh md:w-[400px] md:rounded-none md:border-y-0 md:border-r-0"
      >
        <header className="flex items-center gap-3 border-b border-hc-border px-4 py-3">
          <span className="flex size-9 shrink-0 items-center justify-center rounded-full bg-hc-surface-2">
            <HotClickMark className="" size={22} />
          </span>
          <div className="min-w-0 flex-1">
            <h2 id={idTitulo} className="font-display text-[17px] font-bold leading-tight">{t('asesor.nombre')}</h2>
            <p className="truncate text-xs text-hc-muted">{t('asesor.subtitulo')}</p>
          </div>
          <button
            type="button"
            onClick={cerrar}
            aria-label={t('asesor.cerrar')}
            className="flex size-11 shrink-0 items-center justify-center rounded-xl text-hc-muted hover:bg-hc-surface-2 focus-visible:outline-2 focus-visible:outline-[var(--hc-focus-ring)]"
          >
            <XMarkIcon className="size-5" aria-hidden />
          </button>
        </header>
        <AsesorConversacion plan={plan} />
        <AsesorPregunta plan={plan} campoRef={campoRef} />
      </div>
    </>
  )
}
