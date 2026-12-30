import { useEffect, useRef, useState, type MouseEvent } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { HotClickMark } from '@/components/ui/BrandLogo'
import { getOptimizedUrl } from '@/utils/imageUtils'
import type { Producto } from '@/types/producto'
import { etiquetaPrecioChat, ofertaUsable, requiereFichaEncargo } from './chatProductoPrecio'
import { formatPrice } from '@/utils/format'

type ProductoTarjetaAi = Producto & {
  ratingPromedio?: number | string | null
  totalResenas?: number | null
  precioEtiqueta?: string | null
}

export default function AIProductCard({
  producto,
  onAdd,
}: {
  producto: ProductoTarjetaAi
  similarity?: number | null
  onAdd?: (producto: Producto) => void
  whatsappNumber?: string
}) {
  const { t } = useTranslation()
  const [added, setAdded] = useState(false)
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const encargo = requiereFichaEncargo(producto)
  const sinStock = !encargo && producto.stock != null && producto.stock <= 0

  useEffect(() => () => {
    if (timerRef.current) clearTimeout(timerRef.current)
  }, [])

  function handleAdd(e: MouseEvent<HTMLButtonElement>) {
    e.preventDefault()
    if (added || encargo || sinStock) return
    onAdd?.(producto)
    setAdded(true)
    timerRef.current = setTimeout(() => setAdded(false), 2000)
  }

  const precioTxt = etiquetaPrecioChat(producto)
  const conEtiquetaPropia = !!producto.precioEtiqueta?.trim()
  const enOferta = !encargo && !conEtiquetaPropia && producto.precio != null && producto.precio > 0 && ofertaUsable(producto) != null
  const imgSrc = producto.imagenUrl
    ? getOptimizedUrl(producto.imagenUrl, { width: 320, quality: 80 })
    : null

  const availableBtnStyle = sinStock
    ? { background: '#F3F4F6', color: '#9CA3AF', border: '1px solid #E5E7EB', cursor: 'not-allowed' as const }
    : { background: '#E73B33', color: '#fff', border: 'none' }
  const btnStyle = added
    ? { background: 'rgba(34,197,94,0.10)', color: '#178A50', border: '1px solid rgba(34,197,94,0.25)' }
    : availableBtnStyle
  const addLabel = added ? t('chat.added') : (sinStock ? t('chat.outOfStock') : t('chat.add'))

  return (
    <div
      className="rounded-2xl overflow-hidden"
      style={{
        background: '#ffffff',
        border: '1px solid #E5E7EB',
        boxShadow: '0 2px 8px rgba(0,0,0,0.06)',
        animation: 'ai-msg-in 0.28s ease both',
      }}
    >
      <Link to={`/productos/${producto.id}`} className="block group">
        <div className="aspect-square w-full overflow-hidden" style={{ background: '#F3F4F6' }}>
          {imgSrc
            ? (
              <img
                src={imgSrc}
                alt={producto.nombre}
                className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-200"
                loading="lazy"
              />
              )
            : (
              <div className="w-full h-full flex items-center justify-center">
                <HotClickMark size={48} />
              </div>
              )}
        </div>
        <div className="p-3 flex flex-col gap-1">
          <p className="text-sm font-bold leading-snug line-clamp-2" style={{ color: '#111827' }}>
            {producto.nombre}
          </p>
          <div className="flex items-baseline gap-1.5">
            <span className="text-base font-black" style={{ color: '#E73B33' }}>
              {precioTxt}
            </span>
            {enOferta && (
              <span className="text-xs line-through" style={{ color: '#9CA3AF' }}>
                {formatPrice(producto.precio)}
              </span>
            )}
          </div>
        </div>
      </Link>

      <div className="px-3 pb-3">
        {encargo ? (
          <Link
            to={`/productos/${producto.id}`}
            className="w-full py-2.5 rounded-xl text-xs font-bold transition-all active:scale-95 inline-flex items-center justify-center"
            style={{ background: '#E73B33', color: '#fff', border: 'none', minHeight: 44 }}
          >
            {t('chat.quote')}
          </Link>
        ) : (
          <button type="button"
            onClick={handleAdd}
            disabled={sinStock}
            aria-live="polite"
            className="w-full py-2.5 rounded-xl text-xs font-bold transition-all active:scale-95"
            style={{ ...btnStyle, minHeight: 44 }}
          >
            {addLabel}
          </button>
        )}
      </div>
    </div>
  )
}
