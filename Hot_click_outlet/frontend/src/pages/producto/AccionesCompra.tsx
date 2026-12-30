import type { ReactNode, RefObject } from 'react'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { useDockInferior } from '@/hooks/useDockInferior'
import useWishlistStore from '@/store/wishlistStore'
import { formatPrice } from '@/utils/format'
import { tieneOfertaActiva } from '@/utils/precioProducto'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'
import { BotonAgotado } from './ProductAgotado'
import { ICONOS_PRODUCTO } from './iconosProducto'

type AccionesCompraProps = {
  /**
   * `barra`: barra de compra fija del móvil (Figma 28:839, nodo 28:977).
   * `inline`: fila de acciones del desktop (Figma 29:2072, nodo 29:2150).
   */
  variante: 'barra' | 'inline'
  product: Producto
  quantity: number
  atMax: boolean
  inStock: boolean
  agotado: boolean
  cotizable: boolean
  justAdded: boolean
  enviandoEncargo: boolean
  turnstileBloqueaSubmit: boolean
  tallaSeleccionada: string | null
  onDecrease: () => void
  onIncrease: () => void
  onAdd: () => void
  /** Presente solo con VITE_FF_COMPRA_RAPIDA: agrega y va directo al pago. */
  onComprarAhora?: () => void
  mainCTARef?: RefObject<HTMLButtonElement | null>
}

/**
 * Glyph de cantidad (− o +): el carácter mide 10 px de ancho (Figma), pero el área táctil es un `::after` de 44×44
 * centrado (QA C-24: medía ~22×43). No cambia el tamaño visible ni el de escritorio.
 */
const CLASE_GLIFO_CANTIDAD =
  'relative flex w-[10px] items-center justify-center after:absolute after:left-1/2 after:top-1/2 after:size-11 after:-translate-x-1/2 after:-translate-y-1/2 disabled:opacity-30'

/**
 * «Comprar ahora» en la fila de escritorio (VITE_FF_COMPRA_RAPIDA). Nunca se encoge por debajo de su texto: si la columna
 * es angosta (1024–1235 px, o un idioma más largo), «Agregar al pedido» baja a la segunda línea (QA Fase B, H-1).
 */
const CLASE_COMPRAR_FILA =
  'flex shrink-0 grow-[999] items-center justify-center gap-2 rounded-[12px] px-2 py-[15px] text-[16px] font-semibold leading-[normal] text-hc-n-0 transition-colors'

function BotonGlifo({ onClick, disabled, etiqueta, children }: {
  onClick: () => void
  disabled?: boolean
  etiqueta: string
  children: ReactNode
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={etiqueta}
      className={CLASE_GLIFO_CANTIDAD}
    >
      {children}
    </button>
  )
}

export default function AccionesCompra({
  variante, product, quantity, atMax, inStock, agotado, cotizable, justAdded,
  enviandoEncargo, turnstileBloqueaSubmit, tallaSeleccionada, onDecrease, onIncrease, onAdd, onComprarAhora, mainCTARef,
}: AccionesCompraProps) {
  const { t } = useTranslation()
  const toggleWishlist = useWishlistStore((s) => s.toggle)
  const guardado = useWishlistStore((s) => s.isLiked(product.id as Id))
  const esBarra = variante === 'barra'
  const dock = useDockInferior<HTMLDivElement>()

  const precioUnitario = tieneOfertaActiva(product) && product.precioOferta != null ? product.precioOferta : product.precio
  const precio = formatPrice(precioUnitario * quantity)
  const conTalla = Boolean(tallaSeleccionada) && !product.esPersonalizado
  let etiqueta = t('product.addToCart')
  if (esBarra) {
    if (product.esPersonalizado) etiqueta = t('product.agregarPersonalizado', { precio })
    else if (conTalla) etiqueta = t('product.agregarTalla', { talla: tallaSeleccionada, precio })
    else etiqueta = t('product.agregarPrecio', { precio })
  }
  if (justAdded) etiqueta = t('product.addedBtn')
  const iconoBoton = esBarra && (product.esPersonalizado || conTalla) ? ICONOS_PRODUCTO.agregarBarra : ICONOS_PRODUCTO.bolsa

  const botonBase = `flex min-w-0 flex-1 items-center justify-center gap-2 rounded-[12px] font-semibold leading-[normal] text-hc-n-0 transition-colors ${
    esBarra ? 'py-[14px] text-[15px]' : 'px-4 py-[15px] text-[16px]'
  }`

  let principal: ReactNode
  if (agotado) {
    principal = <BotonAgotado mainCTARef={esBarra ? undefined : mainCTARef} t={t} />
  } else if (cotizable) {
    principal = (
      <button
        ref={esBarra ? undefined : mainCTARef}
        type="button"
        disabled={enviandoEncargo || turnstileBloqueaSubmit}
        onClick={onAdd}
        className={`${botonBase} bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo`}
      >
        {enviandoEncargo ? t('product.enviando') : t('product.solicitarEncargo')}
      </button>
    )
  } else if (onComprarAhora && !product.esPersonalizado) {
    // Compra rápida: «Comprar ahora» es la acción principal y «Agregar al pedido» queda como secundaria.
    const cantidad = (
      <div
        className={`flex shrink-0 items-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 font-semibold leading-[normal] text-hc-n-900 ${
          esBarra ? 'gap-[14px] p-3 text-[16px]' : 'gap-[18px] px-4 py-[14px] text-[16px]'
        }`}
      >
        <BotonGlifo onClick={onDecrease} disabled={quantity <= 1} etiqueta={t('product.menosUno')}>−</BotonGlifo>
        <span aria-live="polite" className={`w-[7px] text-center ${esBarra ? 'text-[15px]' : ''}`}>{quantity}</span>
        <BotonGlifo onClick={onIncrease} disabled={atMax || !inStock} etiqueta={t('product.masUno')}>+</BotonGlifo>
      </div>
    )
    const comprar = (
      <button
        ref={esBarra ? undefined : mainCTARef}
        type="button"
        onClick={onComprarAhora}
        disabled={!inStock}
        className={`${esBarra ? botonBase : CLASE_COMPRAR_FILA} min-h-11 bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-60`}
      >
        <IconoFigma src={iconoBoton} size={18} className="text-hc-n-0" />
        <span className="whitespace-nowrap">{esBarra ? t('product.comprarAhoraPrecio', { precio }) : t('product.buyNow')}</span>
      </button>
    )
    const agregar = (
      <button
        type="button"
        onClick={onAdd}
        disabled={!inStock}
        className={`flex min-h-11 items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 text-[15px] font-semibold leading-[normal] text-hc-n-900 disabled:opacity-60 ${esBarra ? 'w-full px-4' : 'shrink-0 grow whitespace-nowrap px-3'}`}
      >
        {justAdded ? t('product.addedBtn') : t('product.addToCart')}
      </button>
    )
    principal = esBarra ? (
      <div className="flex w-full flex-col gap-2">
        <div className="flex items-center gap-[10px]">{cantidad}{comprar}</div>
        {agregar}
      </div>
    ) : (
      <div className="flex min-w-0 flex-1 flex-wrap items-center gap-[10px]">{cantidad}{comprar}{agregar}</div>
    )
  } else {
    principal = (
      <>
        {!product.esPersonalizado && (
        <div
          className={`flex shrink-0 items-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 font-semibold leading-[normal] text-hc-n-900 ${
            esBarra ? 'gap-[14px] p-3 text-[16px]' : 'gap-[18px] px-4 py-[14px] text-[16px]'
          }`}
        >
          <BotonGlifo onClick={onDecrease} disabled={quantity <= 1} etiqueta={t('product.menosUno')}>−</BotonGlifo>
          <span aria-live="polite" className={`w-[7px] text-center ${esBarra ? 'text-[15px]' : ''}`}>{quantity}</span>
          <BotonGlifo onClick={onIncrease} disabled={atMax || !inStock} etiqueta={t('product.masUno')}>+</BotonGlifo>
        </div>
        )}
        <button
          ref={esBarra ? undefined : mainCTARef}
          type="button"
          onClick={onAdd}
          disabled={!inStock}
          className={`${botonBase} ${justAdded ? 'bg-hc-success' : 'bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press'} disabled:opacity-60`}
        >
          <IconoFigma src={iconoBoton} size={18} className="text-hc-n-0" />
          <span className="whitespace-nowrap">{etiqueta}</span>
        </button>
      </>
    )
  }

  if (esBarra) {
    return (
      // QA C-25: publica su alto en `--hc-dock-alto` (useDockInferior) para que el banner de cookies se apile encima
      // y no tape «Agregar · ₡…» en el celular.
      <div ref={dock} className="fixed inset-x-0 bottom-0 z-40 flex items-center gap-[10px] border-t border-hc-n-200 bg-hc-n-0 px-4 pb-[calc(24px+env(safe-area-inset-bottom,0px))] pt-3 lg:hidden">
        {principal}
      </div>
    )
  }

  return (
    <div className="hidden items-center gap-[10px] lg:flex">
      {principal}
      <button
        type="button"
        onClick={() => toggleWishlist(product)}
        aria-label={guardado ? t('product.saved') : t('common.save')}
        aria-pressed={guardado}
        className={`flex size-[52px] shrink-0 items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 text-hc-n-900 ${onComprarAhora ? 'self-start' : ''}`}
      >
        <IconoFigma src={ICONOS_PRODUCTO.favoritoEscritorio} size={20} className={guardado ? 'text-hc-red-500' : ''} />
      </button>
    </div>
  )
}
