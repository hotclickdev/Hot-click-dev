import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { BOTON_SECUNDARIO } from './piezas'

/** Solo ADMIN y solo después de que el servidor rechazó el reembolso por la política: pide el motivo. */
export function ForzarReembolso({ ocupado, onForzar }: { ocupado: boolean; onForzar: (motivo: string) => void }) {
  const { t } = useTranslation()
  const [motivo, setMotivo] = useState('')
  return (
    <div className="flex flex-col gap-2 rounded-xl border border-hc-n-200 p-3">
      <p className="text-xs text-hc-n-600">{t('politicaDevolucion.forzar.ayuda')}</p>
      <label className="text-xs font-semibold text-hc-n-600">
        {t('politicaDevolucion.forzar.motivo')}
        <textarea value={motivo} maxLength={300} onChange={(e) => setMotivo(e.target.value)} className="mt-1 min-h-16 w-full rounded-xl border border-hc-n-200 bg-hc-surface px-3 py-2 text-sm text-hc-n-900 focus:border-hc-blue-600" />
      </label>
      <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado || !motivo.trim()} onClick={() => onForzar(motivo)}>
        {t('politicaDevolucion.forzar.boton')}
      </button>
    </div>
  )
}
