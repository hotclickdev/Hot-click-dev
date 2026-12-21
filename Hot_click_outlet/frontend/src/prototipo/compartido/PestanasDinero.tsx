import type { ReactNode } from 'react'
import { useSearchParams } from 'react-router-dom'
import FacturaHotclickPanel from './FacturaHotclickPanel'
import FacturaPedidosPanel from './FacturaPedidosPanel'

type Pestana = 'cobro' | 'factura' | 'pedidos'

function pestanaDe(valor: string | null): Pestana {
  if (valor === 'factura' || valor === 'pedidos') return valor
  return 'cobro'
}

/** "Mi dinero": métodos de cobro, la factura quincenal a HotClick y las facturas que piden los compradores. */
export default function PestanasDinero({ cobro }: Readonly<{ cobro: ReactNode }>) {
  const [params, setParams] = useSearchParams()
  const actual = pestanaDe(params.get('tab'))
  const elegir = (p: Pestana) => setParams(p === 'cobro' ? {} : { tab: p }, { replace: true })
  const clase = (p: Pestana) => `h-11 px-4 text-sm font-semibold transition-colors ${
    actual === p ? 'border-b-2 border-hc-primary text-hc-n-900' : 'text-hc-n-600 hover:text-hc-n-900'}`
  return (
    <div className="flex flex-col gap-4">
      <div role="tablist" aria-label="Mi dinero" className="flex gap-1 overflow-x-auto border-b border-hc-n-200">
        <button type="button" role="tab" aria-selected={actual === 'cobro'} className={clase('cobro')} onClick={() => elegir('cobro')}>
          Métodos de cobro
        </button>
        <button type="button" role="tab" aria-selected={actual === 'factura'} className={clase('factura')} onClick={() => elegir('factura')}>
          Factura a HotClick
        </button>
        <button type="button" role="tab" aria-selected={actual === 'pedidos'} className={clase('pedidos')} onClick={() => elegir('pedidos')}>
          Facturas de pedidos
        </button>
      </div>
      <div role="tabpanel">
        {actual === 'factura' && <FacturaHotclickPanel />}
        {actual === 'pedidos' && <FacturaPedidosPanel />}
        {actual === 'cobro' && cobro}
      </div>
    </div>
  )
}
