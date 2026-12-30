import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_PRODUCTO } from '@/pages/producto/iconosProducto'
import { useDockInferior } from '@/hooks/useDockInferior'

/** Barra fija del celular: publica su alto en `--hc-dock-alto` para que el banner de cookies se apile encima y no tape «Agregar». */
function BarraFija({ className, children }: { className: string; children: ReactNode }) {
  const ref = useDockInferior<HTMLDivElement>()
  return <div ref={ref} className={className}>{children}</div>
}

/** Glifo − / + con área táctil mayor que el carácter (Figma `28:977`). */
function Glifo({ etiqueta, disabled, onClick, children }: { etiqueta: string; disabled?: boolean; onClick: () => void; children: string }) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={etiqueta}
      className="relative flex w-[10px] items-center justify-center after:absolute after:-inset-x-[6px] after:-inset-y-3 disabled:opacity-30"
    >
      {children}
    </button>
  )
}

/**
 * Compra en la ficha de la tienda (derivado de Figma: barra fija `28:977` en móvil y fila `29:2150` en
 * escritorio): cantidad + "Agregar · ₡total" y "Comprar ahora" debajo. La lógica es la de siempre.
 */
export default function TiendaBuyActions({
  variante, slug, stockDisponible, cantidad, onCantidad, total, agregado, onAgregar, onComprarAhora, cotizarHref,
}: {
  variante: 'barra' | 'inline'
  slug: string
  stockDisponible: number
  cantidad: number
  onCantidad: (cantidad: number) => void
  total: string
  agregado: boolean
  onAgregar: () => void
  onComprarAhora: () => void
  /** Producto «A cotizar»: sin compra directa (cobraría ₡1); solo se solicita cotización. */
  cotizarHref?: string
}) {
  const esBarra = variante === 'barra'
  if (cotizarHref) {
    const cotizar = (
      <Link
        to={cotizarHref}
        className="flex w-full items-center justify-center rounded-[12px] bg-[var(--t-primary)] py-[14px] text-[15px] font-semibold leading-[normal] text-[var(--t-primary-texto)]"
      >
        Solicitar cotización
      </Link>
    )
    return esBarra
      ? <BarraFija className="fixed inset-x-0 bottom-0 z-40 border-t border-hc-n-200 bg-hc-n-0 px-4 pb-6 pt-3">{cotizar}</BarraFija>
      : cotizar
  }
  if (stockDisponible <= 0) return null

  const fila = (
    <div className="flex items-center gap-[10px]">
      <div className="flex shrink-0 items-center gap-[14px] rounded-[12px] border border-hc-n-200 bg-hc-n-0 p-3 text-[16px] font-semibold leading-[normal] text-hc-n-900">
        <Glifo etiqueta="Uno menos" disabled={cantidad <= 1} onClick={() => onCantidad(Math.max(1, cantidad - 1))}>−</Glifo>
        <span aria-live="polite" className="min-w-[7px] text-center text-[15px]"><span key={cantidad} className="hc-rodillo">{cantidad}</span></span>
        <Glifo etiqueta="Uno más" disabled={cantidad >= stockDisponible} onClick={() => onCantidad(Math.min(stockDisponible, cantidad + 1))}>+</Glifo>
      </div>
      <button
        type="button"
        data-volar=""
        onClick={onAgregar}
        className={`hc-press hc-brillo flex min-w-0 flex-1 items-center justify-center gap-2 rounded-[12px] py-[14px] text-[15px] font-semibold leading-[normal] ${
          agregado ? 'bg-[var(--hc-success-solid)] text-hc-n-0' : 'bg-[var(--t-primary)] text-[var(--t-primary-texto)]'
        }`}
      >
        <IconoFigma src={ICONOS_PRODUCTO.bolsa} size={18} />
        <span key={agregado ? 'ok' : total} className="hc-rodillo whitespace-nowrap">{agregado ? 'Agregado al pedido' : `Agregar · ${total}`}</span>
      </button>
    </div>
  )

  const comprar = (
    <div className="flex items-center gap-3">
      <button
        type="button"
        onClick={onComprarAhora}
        className="flex flex-1 items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 py-3 text-[14px] font-semibold leading-[normal] text-hc-n-900 hover:bg-hc-n-50"
      >
        Comprar ahora
      </button>
      {agregado && (
        <Link to={`/tienda/${slug}/carrito`} className="shrink-0 text-[13px] font-semibold text-hc-blue-600">
          Ver pedido
        </Link>
      )}
    </div>
  )

  if (esBarra) {
    return (
      <BarraFija className="fixed inset-x-0 bottom-0 z-40 flex flex-col gap-2 border-t border-hc-n-200 bg-hc-n-0 px-4 pb-6 pt-3">
        {fila}
        {comprar}
      </BarraFija>
    )
  }
  return (
    <div className="mt-2 flex flex-col gap-3">
      {fila}
      {comprar}
    </div>
  )
}
