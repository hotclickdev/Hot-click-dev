import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import { MOTIVOS_REPORTE, reporteProductoService } from '@/services/moderacionService'
import { LIMITE_DETALLE, datosReporte, estadoInicial } from './reportarProductoDatos'
import type { Id } from '@/types/api'

export default function ReportarProductoButton({ productoId }: { productoId: Id }) {
  const { t } = useTranslation()
  const toast = useToast()
  const token = useAuthStore((s) => s.token)
  const [abierto, setAbierto] = useState(false)
  const [motivo, setMotivo] = useState<string>(MOTIVOS_REPORTE[0].id)
  const [detalle, setDetalle] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState(false)
  const envioEnCurso = useRef(false)
  const refBoton = useRef<HTMLButtonElement>(null)
  const refSelector = useRef<HTMLSelectElement>(null)
  const idPregunta = 'reportar-producto-pregunta'

  useEffect(() => {
    setAbierto(false)
    const inicial = estadoInicial()
    setMotivo(inicial.motivo)
    setDetalle(inicial.detalle)
    setFallo(false)
  }, [productoId])

  useEffect(() => {
    if (abierto) refSelector.current?.focus()
  }, [abierto])

  if (!token) return null

  function cerrar() {
    setAbierto(false)
    const inicial = estadoInicial()
    setMotivo(inicial.motivo)
    setDetalle(inicial.detalle)
    setFallo(false)
    refBoton.current?.focus()
  }

  async function enviar() {
    if (envioEnCurso.current) return
    envioEnCurso.current = true
    setEnviando(true)
    try {
      const datos = datosReporte(productoId, motivo, detalle)
      await reporteProductoService.crear(datos.productoId, datos.motivo, datos.detalle)
      toast({ message: t('product.reporte.gracias'), type: 'success' })
      setAbierto(false)
      const inicial = estadoInicial()
      setMotivo(inicial.motivo)
      setDetalle(inicial.detalle)
      setFallo(false)
      refBoton.current?.focus()
    } catch {
      setFallo(true)
      toast({ message: t('product.reporte.error'), type: 'error' })
    } finally {
      envioEnCurso.current = false
      setEnviando(false)
    }
  }

  return (
    <div className="pt-2 border-t border-hc-border">
      <button
        type="button"
        ref={refBoton}
        aria-expanded={abierto}
        onClick={() => setAbierto(true)}
        className="text-xs font-semibold text-hc-muted underline underline-offset-2 min-h-11"
      >
        {t('product.reporte.boton')}
      </button>
      {abierto && (
        <div className="mt-2 space-y-2 rounded-[12px] bg-hc-surface-2 p-3">
          <p id={idPregunta} className="text-xs font-semibold text-hc-text">{t('product.reporte.pregunta')}</p>
          <select
            ref={refSelector}
            aria-labelledby={idPregunta}
            value={motivo}
            onChange={(e) => setMotivo(e.target.value)}
            className="w-full rounded-lg border border-hc-border bg-hc-surface px-2 py-2 text-base md:text-sm"
          >
            {MOTIVOS_REPORTE.map((m) => (
              <option key={m.id} value={m.id}>{t(`product.reporte.motivos.${m.id}`)}</option>
            ))}
          </select>
          <textarea
            aria-label={t('product.reporte.detallePh')}
            value={detalle}
            maxLength={LIMITE_DETALLE}
            onChange={(e) => setDetalle(e.target.value)}
            rows={2}
            placeholder={t('product.reporte.detallePh')}
            className="w-full rounded-lg border border-hc-border bg-hc-surface px-2 py-2 text-base md:text-sm"
          />
          {fallo && (
            <p role="alert" className="text-xs font-semibold text-hc-danger">{t('product.reporte.error')}</p>
          )}
          <div className="flex gap-2">
            <button
              type="button"
              disabled={enviando}
              onClick={enviar}
              className="min-h-11 flex-1 rounded-[12px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-white text-xs font-bold disabled:bg-hc-primary-boton-inactivo"
            >
              {t('product.reporte.enviar')}
            </button>
            <button
              type="button"
              disabled={enviando}
              onClick={cerrar}
              className="min-h-11 flex-1 rounded-[12px] border border-hc-border bg-hc-surface text-xs font-bold disabled:opacity-60"
            >
              {t('product.reporte.cancelar')}
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
