import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import type { Producto } from '@/types/producto'
import { puntosImportantes, type PuntoImportante } from './productoV2'

function textoPunto(p: PuntoImportante, t: TFunction): string {
  switch (p.tipo) {
    case 'garantia': return p.valor === 1 ? t('productoV2.importanteGarantiaUno') : t('productoV2.importanteGarantia', { dias: p.valor })
    case 'aPedido': return t('productoV2.importanteAPedido')
    case 'categoria': return t('productoV2.importanteCategoria', { valor: p.valor })
    case 'condicion': return t('productoV2.importanteCondicion', { valor: p.valor })
    case 'marca': return t('productoV2.importanteMarca', { valor: p.valor })
    case 'talla': return t('productoV2.importanteTalla', { valor: p.valor })
    default: return t('productoV2.importanteColor', { valor: p.valor })
  }
}

/** «Lo importante»: hasta 4 puntos que salen de los datos de la ficha. Sin datos no se dibuja. */
export default function LoImportante({ product }: { product: Producto }) {
  const { t } = useTranslation()
  const puntos = puntosImportantes(product)
  if (puntos.length === 0) return null
  return (
    <section aria-labelledby="lo-importante" className="px-4 pb-2 pt-2 lg:p-0">
      <h2 id="lo-importante" className="mb-2 font-display text-[15px] font-bold text-hc-n-900">{t('productoV2.importanteTitulo')}</h2>
      <ul className="grid gap-2 sm:grid-cols-2">
        {puntos.map((p) => (
          <li key={p.tipo} className="flex items-start gap-2 text-[14px] leading-[21px] text-hc-n-900 wrap-anywhere">
            <span aria-hidden="true" className="mt-[8px] size-1.5 shrink-0 rounded-full bg-hc-n-900" />
            {textoPunto(p, t)}
          </li>
        ))}
      </ul>
    </section>
  )
}
