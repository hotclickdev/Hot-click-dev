import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import { MOTIVOS_REPORTE, reporteProductoService } from '@/services/moderacionService'
import type { Id } from '@/types/api'

export default function ReportarProductoButton({ productoId }: { productoId: Id }) {
  const { t } = useTranslation()
  const toast = useToast()
  const token = useAuthStore((s) => s.token)
  const [abierto, setAbierto] = useState(false)
  const [motivo, setMotivo] = useState<string>(MOTIVOS_REPORTE[0].id)
  const [detalle, setDetalle] = useState('')
  const [enviando, setEnviando] = useState(false)

  if (!token) return null

  async function enviar() {
    setEnviando(true)
    try {
      await reporteProductoService.crear(productoId, motivo, detalle.trim() || undefined)
      toast({ message: t('product.reporte.gracias'), type: 'success' })
      setAbierto(false)
      setDetalle('')
    } catch {
      toast({ message: t('product.reporte.error'), type: 'error' })
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="pt-2 border-t border-[#ececf0]">
      {!abierto ? (
        <button
          type="button"
          onClick={() => setAbierto(true)}
          className="text-xs font-semibold text-hc-muted underline underline-offset-2 min-h-11"
        >
          {t('product.reporte.boton')}
        </button>
      ) : (
        <div className="space-y-2 rounded-[12px] bg-[#f6f6f8] p-3">
          <p className="text-xs font-semibold text-hc-text">{t('product.reporte.pregunta')}</p>
          <select
            value={motivo}
            onChange={(e) => setMotivo(e.target.value)}
            className="w-full rounded-lg border border-hc-border bg-white px-2 py-2 text-sm"
          >
            {MOTIVOS_REPORTE.map((m) => (
              <option key={m.id} value={m.id}>{t(`product.reporte.motivos.${m.id}`)}</option>
            ))}
          </select>
          <textarea
            value={detalle}
            onChange={(e) => setDetalle(e.target.value)}
            rows={2}
            placeholder={t('product.reporte.detallePh')}
            className="w-full rounded-lg border border-hc-border bg-white px-2 py-2 text-sm"
          />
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
              onClick={() => setAbierto(false)}
              className="min-h-11 flex-1 rounded-[12px] border border-hc-border text-xs font-bold"
            >
              {t('product.reporte.cancelar')}
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
