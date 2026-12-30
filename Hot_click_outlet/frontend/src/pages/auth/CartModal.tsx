import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import HojaInferior from '@/components/comprador/HojaInferior'
import { BotonPago } from '@/pages/pago/PiezasPago'
import { useToast } from '@/components/ui/Toast'
import { MENSAJE_MAX_LINEAS_CARRITO } from '@/store/cartStore'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'

export type ItemCarritoRecuperable = {
  productoId?: Id
  nombre?: string
  precio?: number
  imagenUrl?: string
  stock?: number
  cantidad?: number
}

export type CarritoRecuperable = {
  id?: Id
  items?: ItemCarritoRecuperable[]
}

type CartModalProps = {
  open: boolean
  cart: CarritoRecuperable | null
  addItem: (product: Producto, qty?: number) => boolean
  onClose: () => void
  onDone: () => void
}

/** Recuperar el carrito guardado al iniciar sesión (derivado de Figma `29:2036`, en hoja inferior `45:1612`). */
export default function CartModal({ open, cart, addItem, onClose, onDone }: CartModalProps) {
  const { t } = useTranslation()
  const toast = useToast()
  const restore = async () => {
    let tope = false
    cart?.items?.forEach((item) => {
      const ok = addItem({ id: item.productoId, nombre: item.nombre, precio: item.precio,
                imagenUrl: item.imagenUrl, stock: item.stock ?? item.cantidad ?? 1 } as Producto, item.cantidad ?? 1)
      if (!ok) tope = true
    })
    if (tope) toast({ message: MENSAJE_MAX_LINEAS_CARRITO, type: 'error' })
    try {
      const { abandonedCartService: svc } = await import('@/services/abandonedCartService')
      await svc.deleteAbandonedCart(cart?.id as Id)
    } catch { /* ok */ }
    onClose(); onDone()
  }
  const discard = async () => {
    try {
      const { abandonedCartService: svc } = await import('@/services/abandonedCartService')
      await svc.deleteAbandonedCart(cart?.id as Id)
    } catch { /* ok */ }
    onClose(); onDone()
  }
  const items = cart?.items ?? []
  return (
    // Sin cierre libre, como antes: el comprador elige restaurar o descartar.
    <HojaInferior abierta={open} onCerrar={() => {}} titulo={<h2 className="font-display text-[19px] font-bold tracking-normal text-hc-n-900">{t('recuperarCarrito.modal.titulo')}</h2>}>
      <div className="flex flex-col gap-3 leading-[normal]">
        <p className="text-[14px] leading-5 text-hc-n-600">
          {t('recuperarCarrito.modal.texto', { count: items.length })}
        </p>
        <div className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0">
          {items.slice(0, 3).map((item, i) => (
            <div key={i} className="flex items-center gap-[10px] border-t border-hc-n-200 px-[14px] py-[10px] first:border-t-0">
              <span className="flex size-11 shrink-0 items-center justify-center overflow-hidden rounded-[10px] bg-hc-n-100">
                {item.imagenUrl && <ImagenLiviana src={item.imagenUrl} anchos={[88, 132]} sizes="44px" alt="" width={44} height={44} className="size-full object-cover" />}
              </span>
              <span className="min-w-0 flex-1 truncate text-[14px] font-medium text-hc-n-900">{item.nombre}</span>
              <span className="shrink-0 text-[13px] text-hc-n-600">×{item.cantidad ?? 1}</span>
            </div>
          ))}
          {items.length > 3 && (
            <p className="border-t border-hc-n-200 px-[14px] py-[10px] text-[12px] text-hc-n-600">{t('recuperarCarrito.modal.mas', { count: items.length - 3 })}</p>
          )}
        </div>
        <div className="flex flex-col gap-2 pt-1">
          <BotonPago variante="primario" onClick={() => { void restore() }}>{t('recuperarCarrito.modal.restaurar')}</BotonPago>
          <BotonPago variante="secundario" onClick={() => { void discard() }}>{t('recuperarCarrito.modal.descartar')}</BotonPago>
        </div>
      </div>
    </HojaInferior>
  )
}
