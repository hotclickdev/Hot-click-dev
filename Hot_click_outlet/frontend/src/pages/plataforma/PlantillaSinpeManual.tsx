import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { BOTON_SECUNDARIO } from './piezas'
import { plantillaSinpeManual, type DatosPlantillaSinpe } from './reembolsoOnvo'

const CAMPO = 'mt-1 h-11 w-full rounded-xl border border-hc-n-200 bg-hc-surface px-3 text-sm text-hc-n-900 focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--color-hc-blue-100)]'

/**
 * S-028: cuando ONVO no puede devolver un pago SINPE, el admin copia este borrador y lo manda él mismo a
 * soporte de ONVO. La pantalla no envía nada. La referencia del pago la escribe el admin (la ve en ONVO).
 */
export function PlantillaSinpeManual({ datos }: Readonly<{ datos: Omit<DatosPlantillaSinpe, 'referencia'> }>) {
  const { t } = useTranslation()
  const [referencia, setReferencia] = useState('')
  const [copiado, setCopiado] = useState<'' | 'ok' | 'error'>('')
  const { asunto, cuerpo } = plantillaSinpeManual({ ...datos, referencia })
  const texto = `${t('reembolsoAdminUi.plantilla.etiquetaAsunto')}: ${asunto}\n\n${cuerpo}`

  async function copiar() {
    try {
      await navigator.clipboard.writeText(texto)
      setCopiado('ok')
    } catch (err) {
      console.error(err)
      setCopiado('error')
    }
  }

  return (
    <div className="rounded-[12px] border border-hc-n-200 bg-hc-n-50 p-3" data-testid="plantilla-sinpe-manual">
      <p className="text-sm font-semibold text-hc-n-900">{t('reembolsoAdminUi.plantilla.titulo')}</p>
      <p className="mt-1 text-xs text-hc-n-600">{t('reembolsoAdminUi.plantilla.ayuda')}</p>
      <label className="mt-2 block text-xs font-semibold text-hc-n-600">
        {t('reembolsoAdminUi.plantilla.referencia')}
        <input value={referencia} onChange={(e) => { setReferencia(e.target.value); setCopiado('') }} maxLength={80} className={CAMPO} />
      </label>
      <pre className="mt-2 max-h-60 overflow-auto whitespace-pre-wrap break-words rounded-[10px] border border-hc-n-200 bg-hc-surface p-2 font-sans text-xs text-hc-n-900">{texto}</pre>
      <button type="button" className={`${BOTON_SECUNDARIO} mt-2 w-full`} onClick={() => void copiar()}>
        {t('reembolsoAdminUi.plantilla.copiar')}
      </button>
      {copiado && (
        <p role="status" className="mt-1 text-xs text-hc-n-600">
          {copiado === 'ok' ? t('reembolsoAdminUi.plantilla.copiado') : t('reembolsoAdminUi.plantilla.errorCopiar')}
        </p>
      )}
    </div>
  )
}
