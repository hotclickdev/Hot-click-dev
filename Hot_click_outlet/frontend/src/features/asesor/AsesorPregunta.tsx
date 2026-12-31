import type { FormEvent, KeyboardEvent, RefObject } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ArrowUpIcon, StopIcon } from '@heroicons/react/24/solid'
import { useConexionComprador } from '@/components/comprador/estados/useConexionComprador'
import { rutaSeller, type PlanConfig } from '@/prototipo/compartido/plan'
import { cuotaAgotada, type UsoAsesor } from './asesorApi'
import useAsesorStore from './asesorStore'
import { MAX_PREGUNTA } from './asesorTexto'
import { BOTON_SECUNDARIO } from './piezasAsesor'
import { useAlNavegar } from './useAsesor'

type Props = { plan: PlanConfig; campoRef: RefObject<HTMLTextAreaElement | null> }

/** Pie del cajón: campo para escribir, o el aviso de que no quedan consultas. */
export default function AsesorPregunta({ plan, campoRef }: Props) {
  const uso = useAsesorStore((s) => s.uso)
  return (
    <div className="border-t border-hc-border px-4 pb-[calc(12px+env(safe-area-inset-bottom,0px))] pt-3">
      {cuotaAgotada(uso) ? <SinCupo uso={uso} plan={plan} /> : <Formulario campoRef={campoRef} />}
    </div>
  )
}

function SinCupo({ uso, plan }: { uso: UsoAsesor | null; plan: PlanConfig }) {
  const { t } = useTranslation()
  const alNavegar = useAlNavegar()
  return (
    <div className="flex flex-col items-start gap-3">
      <p className="text-sm text-hc-text" role="status">
        {t(uso?.habilitado === false ? 'asesor.cuota.sinPlan' : 'asesor.cuota.agotada')}
      </p>
      <Link to={rutaSeller(plan.basePath, 'plan')} onClick={alNavegar} className={BOTON_SECUNDARIO}>{t('asesor.cuota.mejorar')}</Link>
    </div>
  )
}

function Formulario({ campoRef }: { campoRef: Props['campoRef'] }) {
  const { t } = useTranslation()
  const { enLinea } = useConexionComprador()
  const borrador = useAsesorStore((s) => s.borrador)
  const setBorrador = useAsesorStore((s) => s.setBorrador)
  const enviando = useAsesorStore((s) => s.enviando)
  const enviar = useAsesorStore((s) => s.enviar)
  const parar = useAsesorStore((s) => s.parar)
  const puedeEnviar = enLinea && !enviando && borrador.trim() !== ''

  const mandar = () => { if (puedeEnviar) void enviar(borrador) }
  const alEnviar = (e: FormEvent) => { e.preventDefault(); mandar() }
  const alTeclear = (e: KeyboardEvent) => {
    if (e.key !== 'Enter' || e.shiftKey || e.nativeEvent.isComposing) return
    e.preventDefault()
    mandar()
  }

  return (
    <form onSubmit={alEnviar} className="flex flex-col gap-2">
      {enLinea ? null : <p role="status" className="text-[13px] font-medium text-hc-text">{t('asesor.sinConexion')}</p>}
      <div className="flex items-end gap-2">
        <textarea
          ref={campoRef}
          rows={1}
          value={borrador}
          maxLength={MAX_PREGUNTA}
          onChange={(e) => setBorrador(e.target.value)}
          onKeyDown={alTeclear}
          aria-label={t('asesor.campo')}
          placeholder={t('asesor.campo')}
          className="max-h-32 min-h-11 min-w-0 flex-1 resize-none rounded-xl border border-hc-border px-3.5 py-2.5 text-base [field-sizing:content] md:text-sm"
        />
        {enviando ? (
          <button type="button" onClick={parar} aria-label={t('asesor.parar')} className={`${BOTON_SECUNDARIO} size-11 shrink-0 !px-0`}>
            <StopIcon className="size-5" aria-hidden />
          </button>
        ) : (
          <button
            type="submit"
            disabled={!puedeEnviar}
            aria-label={t('asesor.enviar')}
            className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--hc-focus-ring)] disabled:opacity-50"
          >
            <ArrowUpIcon className="size-5" aria-hidden />
          </button>
        )}
      </div>
      <p className="text-xs text-hc-muted">{t('asesor.soloTemas')}</p>
    </form>
  )
}
