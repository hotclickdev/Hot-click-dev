import { useTranslation } from 'react-i18next'
import { Campo } from './ui'
import { errorTarifaEnvioPropio, type EnvioPropioForm } from './envioPropioHelpers'

type Props = Readonly<{
  valor: EnvioPropioForm
  onChange: (valor: EnvioPropioForm) => void
}>

/**
 * «Yo hago el envío»: el negocio entrega él mismo los pedidos de esta bodega y fija la tarifa por viaje.
 * Con tarifa vacía o 0 el envío es gratis. El checkout muestra «Envío del negocio» y el servidor cobra esta tarifa.
 */
export default function EnvioPropioCampos({ valor, onChange }: Props) {
  const { t } = useTranslation()
  return (
    <div className="mt-3 rounded-xl border border-hc-border bg-hc-surface p-4">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-sm font-semibold text-hc-text">{t('admin.vendedor.ubicacion.envioPropioTitulo')}</p>
          <p className="mt-1 text-xs text-hc-muted">{t('admin.vendedor.ubicacion.envioPropioTexto')}</p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={valor.activo}
          aria-label={t('admin.vendedor.ubicacion.envioPropioAria')}
          onClick={() => onChange({ ...valor, activo: !valor.activo })}
          className={`relative h-7 w-12 shrink-0 rounded-full transition-colors ${
            valor.activo ? 'bg-hc-primary' : 'bg-[var(--hc-border-strong)]'
          }`}
        >
          <span
            className={`absolute top-0.5 size-6 rounded-full bg-white hc-papel-blanco shadow transition-transform ${
              valor.activo ? 'left-5' : 'left-0.5'
            }`}
          />
        </button>
      </div>
      {valor.activo ? (
        <div className="mt-3">
          <Campo
            etiqueta={t('admin.vendedor.ubicacion.envioPropioTarifa')}
            value={valor.tarifa}
            onChange={(tarifa) => onChange({ ...valor, tarifa })}
            placeholder="0"
            type="text"
            inputMode="numeric"
            errorMensaje={errorTarifaEnvioPropio(valor) ? t('admin.vendedor.ubicacion.envioPropioTarifaInvalida') : null}
          />
          <p className="mt-1 text-xs text-hc-muted">{t('admin.vendedor.ubicacion.envioPropioTarifaAyuda')}</p>
        </div>
      ) : null}
    </div>
  )
}
