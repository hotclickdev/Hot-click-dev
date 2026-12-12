import { useTranslation } from 'react-i18next'
import { vendeBajoCosto } from './ventaBajoCosto'

type Props = Readonly<{ compra: string; venta: string; className?: string }>

/** Aviso amarillo, no bloqueante, cuando el precio de venta es menor que el de compra (H-66). */
export default function AvisoVentaBajoCosto({ compra, venta, className = '' }: Props) {
  const { t } = useTranslation()
  if (!vendeBajoCosto(compra, venta)) return null
  return (
    <p
      role="status"
      className={`rounded-xl border border-hc-warning bg-hc-warning-bg px-3 py-2 text-sm text-hc-warning ${className}`.trim()}
    >
      <span className="font-semibold">{t('productoVendedor.bajoCosto.titulo')}</span>{' '}
      {t('productoVendedor.bajoCosto.detalle')}
    </p>
  )
}
