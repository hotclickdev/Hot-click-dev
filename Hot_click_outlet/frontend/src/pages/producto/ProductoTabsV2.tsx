import { useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { Producto } from '@/types/producto'
import OpinionesProducto from './OpinionesProducto'
import { HowToList, SpecsList } from './ProductTabs'

const TABS = ['descripcion', 'detalles', 'opiniones'] as const
type TabV2 = typeof TABS[number]

/**
 * Pestañas de la ficha nueva: Descripción, Detalles y Opiniones (con barras de estrellas). Usa las listas
 * de `ProductTabs` para las especificaciones y el «cómo usar». Todo el texto del vendedor va como texto plano.
 */
export default function ProductoTabsV2({ product, conOpiniones }: { product: Producto; conOpiniones: boolean }) {
  const { t } = useTranslation()
  const visibles = TABS.filter((id) => id !== 'opiniones' || conOpiniones)
  const [activa, setActiva] = useState<TabV2>('descripcion')

  const alTeclear = (e: KeyboardEvent<HTMLButtonElement>, i: number) => {
    const paso = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    if (!paso) return
    e.preventDefault()
    const siguiente = visibles[(i + paso + visibles.length) % visibles.length]
    setActiva(siguiente)
    document.getElementById(`tab-producto-${siguiente}`)?.focus()
  }

  const descripcion = (product.descripcionLarga || product.descripcion || '').trim()
  const especificaciones = product.especificaciones?.trim() ?? ''
  const comoUsar = product.comoUsar?.trim() ?? ''

  return (
    <section className="flex flex-col gap-4 px-4 pb-6 pt-3 leading-[normal] lg:px-0">
      <div role="tablist" aria-label={t('productoV2.tabsAria')} className="flex gap-1 border-b border-hc-n-200">
        {visibles.map((id, i) => (
          <button
            key={id}
            id={`tab-producto-${id}`}
            type="button"
            role="tab"
            aria-selected={activa === id}
            aria-controls={`panel-producto-${id}`}
            tabIndex={activa === id ? 0 : -1}
            onClick={() => setActiva(id)}
            onKeyDown={(e) => alTeclear(e, i)}
            className={`-mb-px min-h-11 border-b-2 px-4 py-3 text-[14px] font-semibold ${
              activa === id ? 'border-hc-n-900 text-hc-n-900' : 'border-transparent text-hc-n-600'
            }`}
          >
            {t(`productoV2.tab${id === 'descripcion' ? 'Descripcion' : id === 'detalles' ? 'Detalles' : 'Opiniones'}`)}
          </button>
        ))}
      </div>

      <div
        role="tabpanel"
        id={`panel-producto-${activa}`}
        aria-labelledby={`tab-producto-${activa}`}
        className="flex flex-col gap-4"
      >
        {activa === 'descripcion' && (
          descripcion
            ? <p className="whitespace-pre-line text-[14px] leading-[22px] text-hc-n-900 wrap-anywhere">{descripcion}</p>
            : <p className="text-[14px] text-hc-n-600">{t('productoV2.descripcionVacia')}</p>
        )}
        {activa === 'detalles' && (
          especificaciones || comoUsar ? (
            <>
              {especificaciones && (
                <div className="rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-4"><SpecsList texto={especificaciones} /></div>
              )}
              {comoUsar && (
                <div className="rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-4"><HowToList texto={comoUsar} /></div>
              )}
            </>
          ) : <p className="text-[14px] text-hc-n-600">{t('productoV2.detallesVacio')}</p>
        )}
        {activa === 'opiniones' && <OpinionesProducto productoId={product.id} conBarras />}
      </div>
    </section>
  )
}
