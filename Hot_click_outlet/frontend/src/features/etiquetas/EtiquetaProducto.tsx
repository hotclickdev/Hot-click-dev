import { useTranslation } from 'react-i18next'
import { formatPrice } from '@/utils/format'
import BarrasCode128 from './BarrasCode128'
import type { EtiquetaImprimible } from './etiquetasHelpers'

/** Una etiqueta a tamaño real: nombre, precio (si es fijo), barras y el código legible. */
export default function EtiquetaProducto({ etiqueta }: Readonly<{ etiqueta: EtiquetaImprimible }>) {
  const { t } = useTranslation()
  const { nombre, precio, codigo } = etiqueta
  return (
    <div className="hc-etq" role="group" aria-label={t('admin.vendedor.etiquetas.etiquetaAria', { nombre, codigo })}>
      <div className="hc-etq-nombre">{nombre}</div>
      {precio !== null && <div className="hc-etq-precio">{formatPrice(precio)}</div>}
      <BarrasCode128 valor={codigo} etiquetaAria={t('admin.vendedor.etiquetas.barrasAria', { codigo })} className="hc-etq-barras" />
      <div className="hc-etq-codigo">{codigo}</div>
    </div>
  )
}
