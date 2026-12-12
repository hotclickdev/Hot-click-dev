import { useTranslation } from 'react-i18next'
import { Chip } from '@/prototipo/compartido/ui'
import { etiquetaEstadoEncargo, FILTROS_ESTADO_ENCARGO } from '@/prototipo/compartido/ventaLlegada'

type Props = Readonly<{
  filtro: string
  onCambiar: (filtro: string) => void
  /** Apariencia de la tarjeta de Pedidos (chips) o la clásica del admin (botones). */
  venta: boolean
}>

/** Filtros de estado de los encargos, con el texto legible del estado (no el valor crudo del sistema). */
export default function FiltrosEstadoEncargo({ filtro, onCambiar, venta }: Props) {
  const { t } = useTranslation()
  return (
    <div
      data-mm="seller-encargos-filtros"
      className={venta ? 'flex gap-2 overflow-x-auto' : 'flex flex-wrap gap-2'}
    >
      {FILTROS_ESTADO_ENCARGO.map((f) => (
        venta ? (
          <Chip key={f} activo={filtro === f} onClick={() => onCambiar(f)}>
            {etiquetaEstadoEncargo(f, t)}
          </Chip>
        ) : (
          <button
            key={f}
            type="button"
            onClick={() => onCambiar(f)}
            className="text-xs px-3 py-1.5 rounded-full border"
            style={{
              borderColor: filtro === f ? 'var(--hc-accent)' : 'var(--hc-border)',
              background: filtro === f ? 'rgba(231,59,51,0.08)' : 'transparent',
            }}
          >
            {etiquetaEstadoEncargo(f, t)}
          </button>
        )
      ))}
    </div>
  )
}
