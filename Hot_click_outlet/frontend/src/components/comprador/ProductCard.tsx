import { Link } from 'react-router-dom'
import Chispas from '@/components/ui/Chispas'
import { useRebote } from '@/hooks/useRebote'
import { useTranslation } from 'react-i18next'
import useWishlistStore from '@/store/wishlistStore'
import { textoPrecioProducto } from '@/utils/precioProducto'
import { formatPrice } from '@/utils/format'
import type { Producto } from '@/types/producto'
import IconoFigma from './IconoFigma'
import { ICONOS_COMPRADOR } from './iconosComprador'
import isotipo from '@/assets/figma/comprador/isotipo.png'
import favoritoActivo from '@/assets/figma/comprador/favorito-activo.svg'
import { useAgregarAlPedido } from './useAgregarAlPedido'
import { fotoProducto, insigniaTarjeta, nombreVendedor, precioDesde, precioListaTachado, tarjetaAgotada } from './productCardHelpers'
import { esProductoCotizable } from '@/utils/precioProducto'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

/** Foto 1:1 de la tarjeta: 2 columnas en móvil, 3-5 en escritorio (nunca más de ~260 px). */
const ANCHOS_TARJETA = [160, 240, 320, 480, 640] as const
const SIZES_TARJETA = '(min-width: 1024px) 260px, (min-width: 640px) 33vw, 50vw'

type ProductCardProps = {
  product: Producto
  className?: string
  priority?: boolean
  /** Muro en cascada del celular («Mixto 4»): en pantallas chicas la foto es 4:5 en vez de 1:1. */
  fotoAlta?: boolean
}

const CLASE_INSIGNIA = 'absolute left-2 top-2 rounded-full px-2 py-[3px] text-[11px] font-semibold leading-[13px]'
const COLOR_INSIGNIA = {
  hechoAPedido: 'bg-hc-warning-bg text-hc-warning',
  quedan: 'bg-hc-warning-bg text-hc-warning',
  oferta: 'bg-hc-red-50 text-hc-red-600',
} as const

/**
 * Tarjeta de producto del comprador (Figma `5:23`, 167x280): foto 1:1, una insignia
 * (Hecho a pedido, Quedan N u Oferta), favorito, nombre, vendedor, precio y Agregar.
 * La foto ocupa todo el ancho de la tarjeta, borde incluido, como en Figma: 1 + 167 + 111 + 1 = 280.
 * El favorito (right-1.5) parte del borde interior: queda a 8 px del borde de la foto, que sobresale 2 px.
 */
export default function ProductCard({ product, className = '', priority = false, fotoAlta = false }: ProductCardProps) {
  const { t } = useTranslation()
  const agregar = useAgregarAlPedido()
  const toggleFavorito = useWishlistStore((s) => s.toggle)
  const esFavorito = useWishlistStore((s) => s.items.some((i) => i.id === product.id))
  const latido = useRebote(esFavorito ? 1 : 0, 'hc-latido')
  const nombre = product.nombre ?? ''
  const foto = fotoProducto(product)
  const insignia = insigniaTarjeta(product)
  const precioLista = precioListaTachado(product)
  const agotado = tarjetaAgotada(product)
  // A cotizar: el botón no agrega al pedido, lleva a la ficha para «Solicitar encargo» (QA H-73).
  const cotizable = esProductoCotizable(product)
  const desde = agotado ? null : precioDesde(product)
  const destino = `/productos/${product.id}`

  return (
    <article className={`hc-reveal hc-lift relative flex flex-col overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 ${className}`}>
      <Link to={destino} state={{ product }} className={`hc-zoom relative block aspect-square ${fotoAlta ? 'max-sm:aspect-[4/5]' : ''} w-[calc(100%+2px)] shrink-0 overflow-hidden bg-hc-n-100`} tabIndex={-1} aria-hidden="true">
        {foto ? (
          <ImagenLiviana src={foto} anchos={ANCHOS_TARJETA} sizes={SIZES_TARJETA} alt="" width={167} height={167} className="size-full object-cover" loading={priority ? 'eager' : 'lazy'} fetchPriority={priority ? 'high' : undefined} />
        ) : (
          // BAJO 360 px: sin foto se veía un bloque gris vacío; mostramos el isotipo atenuado.
          <span data-sin-foto className="flex size-full items-center justify-center bg-hc-n-50">
            <img src={isotipo} alt="" width={48} height={48} className="size-12 object-contain opacity-30" loading="lazy" decoding="async" />
          </span>
        )}
        {insignia && (
          <span className={`${CLASE_INSIGNIA} ${COLOR_INSIGNIA[insignia.tipo]}`}>
            {insignia.tipo === 'quedan'
              ? t('comprador.tarjeta.quedan', { count: insignia.cantidad })
              : t(`comprador.tarjeta.${insignia.tipo}`)}
          </span>
        )}
      </Link>
      <button
        type="button"
        onClick={() => toggleFavorito(product)}
        aria-pressed={esFavorito}
        aria-label={t(esFavorito ? 'comprador.tarjeta.favoritoQuitar' : 'comprador.tarjeta.favoritoAgregar', { nombre })}
        className={`hc-press absolute right-1.5 top-2 flex size-8 after:absolute after:left-1/2 after:top-1/2 after:size-11 after:-translate-x-1/2 after:-translate-y-1/2 items-center justify-center rounded-full bg-hc-n-0 shadow-[0px_1px_4px_0px_rgba(0,0,0,0.12)] ${esFavorito ? 'text-hc-red-600' : 'text-hc-n-600'}`}
      >
        <span key={latido.key} className={`flex ${latido.className}`}>
          <IconoFigma src={esFavorito ? favoritoActivo : ICONOS_COMPRADOR.favorito} size={16} />
        </span>
        {esFavorito && latido.key > 0 && <Chispas key={latido.key} />}
      </button>
      <div className="flex flex-col gap-[2px] p-[10px]">
        <Link to={destino} state={{ product }} className="line-clamp-2 min-h-[34px] text-[13px] font-medium leading-[17px] text-hc-n-900">
          {nombre}
        </Link>
        <p className="truncate text-[11px] leading-[15px] text-hc-n-600">{nombreVendedor(product)}</p>
        <div className="flex items-center justify-between pt-[6px]">
          <p className="flex min-w-0 flex-wrap items-baseline gap-x-1 pr-1 font-display text-[15px] font-bold leading-[normal] text-hc-n-900">
            {desde != null && (
              <span className="w-full font-sans text-[11px] font-normal leading-[normal] text-hc-n-600">{t('comprador.tarjeta.desde')}</span>
            )}
            <span className="whitespace-nowrap">
              {agotado ? t('comprador.tarjeta.agotado') : desde != null ? formatPrice(desde) : textoPrecioProducto(product)}
            </span>
            {precioLista != null && (
              <s className="font-sans text-[11px] font-normal leading-[normal] text-hc-n-600">
                <span className="sr-only">{t('comprador.tarjeta.precioAnterior')} </span>
                {formatPrice(precioLista)}
              </s>
            )}
          </p>
          <button
            type="button"
            onClick={() => agregar(product)}
            disabled={agotado}
            aria-label={t(cotizable ? 'comprador.tarjeta.solicitarEncargo' : 'comprador.tarjeta.agregar', { nombre })}
            data-volar={cotizable ? undefined : ''}
            className="hc-press hc-agregar relative flex size-8 shrink-0 after:absolute after:left-1/2 after:top-1/2 after:size-11 after:-translate-x-1/2 after:-translate-y-1/2 items-center justify-center rounded-[10px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-hc-n-0 disabled:bg-hc-primary-boton-inactivo"
          >
            <IconoFigma src={ICONOS_COMPRADOR.agregar} size={16} />
          </button>
        </div>
      </div>
    </article>
  )
}
