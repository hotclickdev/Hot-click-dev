import { memo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fmt, idProductoPos, stockPos, type ProductoPos } from './posProductSearchHelpers'
import TrustGlyph from '@/components/ui/TrustGlyph'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { ANCHOS_PROXY } from '@/utils/imageUtils'

/** La grilla abre con 60 tarjetas y «Ver más» suma 60: pintar el catálogo completo de golpe congela la caja. */
export const POS_GRILLA_PASO = 60

/** Anchos de la foto de la tarjeta (todos de ANCHOS_PROXY): la cuadrícula va de 2 a 5 columnas, tarjeta de ~140 a ~280 px. */
const ANCHOS_TARJETA = ANCHOS_PROXY.filter((ancho) => ancho >= 160 && ancho <= 640)

/** La tarjeta más ancha es la de 2 columnas en móvil (~45vw); con el ticket fijo (md+) queda ~140-200 px. */
const SIZES_TARJETA = '(min-width: 1280px) 140px, (min-width: 1024px) 160px, (min-width: 640px) 200px, 45vw'

/** Cuántas tarjetas van pintadas: al cambiar los productos (categoría o búsqueda) reabre en 60;
 *  sumar una unidad al pedido (la misma lista) conserva lo que el cajero ya tenía abierto. */
// eslint-disable-next-line react-refresh/only-export-components -- regla de paginación pura: la prueba la usa sin montar la grilla
export function visiblesGrilla(items: ProductoPos[], itemsPrevios: ProductoPos[], visibles: number): number {
  return items === itemsPrevios ? visibles : POS_GRILLA_PASO
}

/** «Ver más» suma un paso sin pasarse del total: así se llega a todo el catálogo. */
// eslint-disable-next-line react-refresh/only-export-components -- regla de paginación pura: la prueba la usa sin montar la grilla
export function visiblesTrasVerMas(visibles: number, total: number): number {
  return Math.min(visibles + POS_GRILLA_PASO, total)
}

export function ProductGrid({
  items,
  onAdd,
  cantidades = {},
}: {
  items: ProductoPos[]
  onAdd: (p: ProductoPos) => void
  cantidades?: Record<string, number>
}) {
  const { t } = useTranslation()
  const [visibles, setVisibles] = useState(POS_GRILLA_PASO)
  const [itemsPrevios, setItemsPrevios] = useState(items)
  if (items !== itemsPrevios) {
    setItemsPrevios(items)
    setVisibles(visiblesGrilla(items, itemsPrevios, visibles))
  }
  if (!items.length) {
    return (
      <div className="flex h-32 flex-col items-center justify-center gap-2 opacity-40">
        <p className="text-sm text-hc-muted">{t('pos.venta.sinProductosCategoria')}</p>
      </div>
    )
  }
  const pintadas = Math.min(visibles, items.length)
  return (
    <>
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
        {items.slice(0, pintadas).map((p) => (
          <TarjetaPos key={idProductoPos(p)} producto={p} qty={cantidades[idProductoPos(p)] ?? 0} onAdd={onAdd} />
        ))}
      </div>
      {pintadas < items.length && (
        <div className="mt-3 flex justify-center">
          <button
            type="button"
            onClick={() => setVisibles(visiblesTrasVerMas(visibles, items.length))}
            className="inline-flex min-h-11 items-center justify-center rounded-[14px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text hover:border-hc-n-400"
          >
            {t('products.verMas')}
          </button>
        </div>
      )}
    </>
  )
}

/** memo: sumar una unidad al pedido solo vuelve a dibujar la tarjeta del producto tocado. */
export const TarjetaPos = memo(function TarjetaPos({
  producto,
  qty,
  onAdd,
}: {
  producto: ProductoPos
  qty: number
  onAdd: (p: ProductoPos) => void
}) {
  // stockPos: sin existencias visibles para el equipo, el producto no sale como agotado.
  const agotado = stockPos(producto) <= 0
  const seleccionado = qty > 0
  const nombre = producto.nombreProducto ?? producto.nombre ?? 'Producto'
  return (
    <button
      type="button"
      onClick={() => { if (!agotado) onAdd(producto) }}
      disabled={agotado}
      className={`flex flex-col items-start gap-1.5 rounded-2xl p-2.5 text-left disabled:cursor-not-allowed disabled:opacity-40 ${
        seleccionado ? 'border-[1.5px] border-hc-primary' : 'border border-hc-border'
      }`}
    >
      <div className="relative h-24 w-full overflow-hidden rounded-xl bg-hc-surface-2">
        {producto.imagenPrincipalUrl ? (
          <ImagenLiviana
            src={producto.imagenPrincipalUrl}
            anchos={ANCHOS_TARJETA}
            sizes={SIZES_TARJETA}
            alt=""
            className="size-full object-cover"
          />
        ) : (
          <div className="flex size-full items-center justify-center">
            <TrustGlyph tipo="paquete" className="h-10 w-10 opacity-30" />
          </div>
        )}
        {qty > 0 && (
          <span className="absolute right-1.5 top-1.5 flex size-[26px] items-center justify-center rounded-full bg-hc-primary-boton text-xs font-bold text-white">
            {qty}
          </span>
        )}
      </div>
      <p className="line-clamp-2 w-full text-xs font-medium text-hc-text">{nombre}</p>
      <div className="flex w-full items-center justify-between">
        <span className="text-xs font-bold text-hc-primary-text">₡{fmt(producto.precioEfectivo ?? producto.precioVenta ?? producto.precio)}</span>
        <span
          className={`flex size-[26px] items-center justify-center rounded-full text-sm font-bold ${
            seleccionado ? 'text-hc-success-text' : 'bg-[var(--hc-n-900)] text-white'
          }`}
          style={seleccionado ? { background: 'var(--hc-success-bg)' } : undefined}
          aria-hidden
        >
          +
        </span>
      </div>
    </button>
  )
})
