import { useId, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import type { PlanConfig } from '@/prototipo/compartido/plan'
import { soporteService } from '@/services/soporteService'
import useAuthStore from '@/store/authStore'
import useAsesorStore from './asesorStore'
import { MAX_RESUMEN, OCULTO, armarCaso } from './asesorTexto'
import { BOTON_PRIMARIO, BOTON_SECUNDARIO } from './piezasAsesor'

/**
 * «¿Querés que le envíe tu consulta a soporte?». La vista previa es el título y la descripción exactos del ticket:
 * no se envía nada que no esté ahí, y solo sale con el clic en «Enviar a soporte». Si falla, el texto se conserva.
 */
export default function AsesorSoporte({ plan }: { plan: PlanConfig }) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const idCampo = useId()
  const { pathname } = useLocation()
  const negocio = useAuthStore((s) => s.empresaNombre) ?? '-'
  const resumen = useAsesorStore((s) => s.resumenSoporte)
  const setResumen = useAsesorStore((s) => s.setResumenSoporte)
  const cerrar = useAsesorStore((s) => s.cerrarSoporte)
  const casoCreado = useAsesorStore((s) => s.casoCreado)
  const [editando, setEditando] = useState(resumen.trim() === '')
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState(false)
  const caso = armarCaso({
    resumen, negocio, plan: plan.planLabel, pantalla: pathname, version: import.meta.env.VITE_APP_RELEASE as string | undefined,
  })

  const enviar = async () => {
    setEnviando(true)
    setFallo(false)
    try {
      const { data } = await soporteService.crearTicket(caso) as { data?: { id?: number | string } }
      casoCreado(data?.id == null ? '' : String(data.id))
    } catch {
      setFallo(true)
      setEnviando(false)
    }
  }

  return (
    <section aria-labelledby={idTitulo} className="flex flex-col gap-3 rounded-2xl border border-hc-border bg-hc-surface-2 p-4">
      <h3 id={idTitulo} className="text-sm font-semibold text-hc-text">{t('asesor.soporte.titulo')}</h3>
      {editando ? (
        <>
          <label htmlFor={idCampo} className="text-xs text-hc-muted">{t('asesor.soporte.contanos')}</label>
          <textarea
            id={idCampo}
            rows={4}
            value={resumen}
            maxLength={MAX_RESUMEN}
            onChange={(e) => setResumen(e.target.value)}
            className="w-full resize-y rounded-xl border border-hc-border px-3 py-2.5 text-sm"
          />
        </>
      ) : (
        <div className="flex flex-col gap-1.5">
          <p className="text-xs text-hc-muted">{t('asesor.soporte.previa')}</p>
          <div data-testid="asesor-previa" className="max-h-56 overflow-y-auto rounded-xl border border-hc-border bg-hc-surface p-3 text-[13px] leading-[19px]">
            <p className="break-words font-semibold">{caso.titulo}</p>
            <p className="mt-1.5 whitespace-pre-wrap break-words">{caso.descripcion}</p>
          </div>
          {caso.descripcion.includes(OCULTO) ? <p className="text-xs text-hc-muted">{t('asesor.soporte.ocultamos')}</p> : null}
        </div>
      )}
      <p className="text-xs text-hc-muted">{t('asesor.soporte.privacidad')}</p>
      {fallo ? <p role="alert" className="text-[13px] font-medium text-hc-danger">{t('asesor.soporte.error')}</p> : null}
      <div className="flex flex-wrap gap-2">
        <button type="button" className={BOTON_SECUNDARIO} disabled={enviando} onClick={cerrar}>{t('asesor.soporte.cancelar')}</button>
        {editando ? (
          <button type="button" className={BOTON_PRIMARIO} disabled={resumen.trim().length < 5} onClick={() => setEditando(false)}>
            {t('asesor.soporte.verPrevia')}
          </button>
        ) : (
          <>
            <button type="button" className={BOTON_SECUNDARIO} disabled={enviando} onClick={() => setEditando(true)}>{t('asesor.soporte.editar')}</button>
            <button type="button" className={BOTON_PRIMARIO} disabled={enviando} onClick={() => void enviar()}>
              {t(enviando ? 'asesor.soporte.enviando' : 'asesor.soporte.enviar')}
            </button>
          </>
        )}
      </div>
    </section>
  )
}
