import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { useAgregarAlPedido } from '@/components/comprador/useAgregarAlPedido'
import { fotoProducto, nombreVendedor, tarjetaAgotada } from '@/components/comprador/productCardHelpers'
import { textoPrecioProducto } from '@/utils/precioProducto'
import type { Producto } from '@/types/producto'
import type { CategoriaDestacada, TiendaBanner } from './navV2Helpers'
import ProductCard from '@/components/comprador/ProductCard'

const BOTON_ROJO = 'rounded-[10px] bg-hc-primary-boton px-4 py-2 text-[13px] font-semibold leading-[normal] text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo'

/** Producto grande: «Elegido de la semana» (composición A) o «Recomendado» (C). Muestra siempre la tienda y el IVA. */
export function ProductoGrande({ producto, etiqueta }: { producto: Producto; etiqueta: 'elegido' | 'recomendado' }) {
  const { t } = useTranslation()
  const agregar = useAgregarAlPedido()
  const foto = fotoProducto(producto)
  const tienda = nombreVendedor(producto)
  const agotado = tarjetaAgotada(producto)
  return (
    <article className="flex h-full w-full overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 max-sm:flex-col">
      {foto && (
        <Link to={`/productos/${producto.id}`} state={{ product: producto }} tabIndex={-1} aria-hidden="true" className="block aspect-square bg-hc-n-100 sm:w-[200px] sm:shrink-0 lg:w-[45%]">
          <ImagenLiviana src={foto} anchos={[240, 360, 480, 640]} sizes="(min-width: 1024px) 280px, (min-width: 640px) 200px, 100vw" alt="" className="size-full object-cover" />
        </Link>
      )}
      <div className="flex min-w-0 flex-1 flex-col justify-between gap-3 p-4">
        <div className="flex flex-col gap-1">
          <p className="text-[12px] font-semibold uppercase leading-[normal] tracking-[0.04em] text-hc-n-600">{t(`navegacionV2.productos.${etiqueta}`)}</p>
          <Link to={`/productos/${producto.id}`} state={{ product: producto }} className="line-clamp-2 font-display text-[17px] font-bold leading-[22px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{producto.nombre}</Link>
          {tienda && <p className="truncate text-[12px] leading-[normal] text-hc-n-600">{t('navegacionV2.productos.deTienda', { tienda })}</p>}
        </div>
        <div className="flex items-end justify-between gap-3">
          <p className="flex flex-col font-display text-[20px] font-extrabold leading-[normal] text-hc-n-900">
            {agotado ? t('comprador.tarjeta.agotado') : textoPrecioProducto(producto)}
            <span className="font-sans text-[11px] font-normal text-hc-n-600">{t('navegacionV2.productos.ivaIncluido')}</span>
          </p>
          <button type="button" onClick={() => agregar(producto)} disabled={agotado} className={BOTON_ROJO}>
            {t('navegacionV2.productos.agregar')}<span className="sr-only"> {producto.nombre}</span>
          </button>
        </div>
      </div>
    </article>
  )
}

/** Banner de una tienda (composición A): nombre, enlace y hasta tres de sus productos. */
export function BannerTienda({ tienda }: { tienda: TiendaBanner }) {
  const { t } = useTranslation()
  // D-05: solo los productos con foto; sin ninguna, el banner queda con el texto y «Ver tienda».
  const conFoto = tienda.productos.flatMap((p) => {
    const foto = fotoProducto(p)
    return foto ? [{ p, foto }] : []
  })
  return (
    <section aria-label={t('navegacionV2.productos.bannerTienda', { tienda: tienda.nombre })} className="flex h-full w-full flex-col justify-between gap-4 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-4 lg:p-6">
      <div className="flex min-w-0 flex-col gap-1">
        <h3 className="truncate font-display text-[17px] font-bold leading-[normal] text-hc-n-900 lg:text-[22px]">{t('navegacionV2.productos.bannerTienda', { tienda: tienda.nombre })}</h3>
        <p className="text-[13px] leading-[normal] text-hc-n-600">{t('navegacionV2.productos.bannerTiendaNota')}</p>
      </div>
      {conFoto.length > 0 && (
        <ul className="flex gap-2">
          {conFoto.map(({ p, foto }) => (
            <li key={p.id} className="size-16 overflow-hidden rounded-[10px] bg-hc-n-100 lg:size-24">
              <Link to={`/productos/${p.id}`} state={{ product: p }} aria-label={p.nombre} className="block size-full">
                <ImagenLiviana src={foto} anchos={[128, 192]} sizes="64px" alt="" className="size-full object-cover" />
              </Link>
            </li>
          ))}
        </ul>
      )}
      <Link to={`/tienda/${encodeURIComponent(tienda.slug)}`} className={`self-start ${BOTON_ROJO}`}>{t('navegacionV2.productos.verTienda')}</Link>
    </section>
  )
}

/** Lista compacta de tres productos (composición B), con tienda y precio con IVA. */
export function ListaCompacta({ productos }: { productos: Producto[] }) {
  const { t } = useTranslation()
  const agregar = useAgregarAlPedido()
  if (productos.length === 0) return null
  return (
    <section aria-label={t('navegacionV2.productos.listaTitulo')} className="flex h-full w-full flex-col rounded-[14px] border border-hc-n-200 bg-hc-n-0">
      <h3 className="px-4 pt-3 font-display text-[15px] lg:pt-4 lg:text-[18px] font-bold leading-[normal] text-hc-n-900">{t('navegacionV2.productos.listaTitulo')}</h3>
      <ul className="flex flex-col divide-y divide-hc-n-200">
        {productos.map((p) => {
          const foto = fotoProducto(p)
          const tienda = nombreVendedor(p)
          const agotado = tarjetaAgotada(p)
          return (
            <li key={p.id} className="flex items-center gap-3 px-4 py-3">
              {foto && (
                <Link to={`/productos/${p.id}`} state={{ product: p }} tabIndex={-1} aria-hidden="true" className="size-14 shrink-0 overflow-hidden rounded-[10px] bg-hc-n-100">
                  <ImagenLiviana src={foto} anchos={[112, 168]} sizes="56px" alt="" className="size-full object-cover" />
                </Link>
              )}
              <div className="flex min-w-0 flex-1 flex-col">
                <Link to={`/productos/${p.id}`} state={{ product: p }} className="truncate text-[14px] font-medium leading-[normal] text-hc-n-900">{p.nombre}</Link>
                {tienda && <span className="truncate text-[12px] leading-[normal] text-hc-n-600">{t('navegacionV2.productos.deTienda', { tienda })}</span>}
                <span className="font-display text-[14px] font-bold leading-[normal] text-hc-n-900">
                  {agotado ? t('comprador.tarjeta.agotado') : textoPrecioProducto(p)}
                  <span className="pl-1 font-sans text-[11px] font-normal text-hc-n-600">{t('navegacionV2.productos.ivaIncluido')}</span>
                </span>
              </div>
              <button type="button" onClick={() => agregar(p)} disabled={agotado} className={BOTON_ROJO}>
                {t('navegacionV2.productos.agregar')}<span className="sr-only"> {p.nombre}</span>
              </button>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

/** Una categoría para descubrir (composición C). El enlace aplica la categoría en el catálogo. */
export function CategoriaParaDescubrir({ categoria, onElegir }: { categoria: CategoriaDestacada; onElegir: (id: string) => void }) {
  const { t } = useTranslation()
  return (
    <section aria-label={t('navegacionV2.productos.descubri')} className="flex h-full w-full flex-col justify-between gap-4 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-4 lg:p-6">
      <div className="flex flex-col gap-1">
        <p className="text-[12px] font-semibold uppercase leading-[normal] tracking-[0.04em] text-hc-n-600">{t('navegacionV2.productos.descubri')}</p>
        <h3 className="font-display text-[22px] font-extrabold leading-[28px] text-hc-n-900 lg:text-[30px] lg:leading-[36px]">{categoria.nombre}</h3>
        <p className="text-[13px] leading-[normal] text-hc-n-600">{t('navegacionV2.productos.cantidad', { count: categoria.cantidad })}</p>
      </div>
      <button type="button" onClick={() => onElegir(categoria.id)} className={`self-start ${BOTON_ROJO}`}>
        {t('navegacionV2.productos.verCategoria', { categoria: categoria.nombre })}
      </button>
    </section>
  )
}

/** Fila horizontal de tarjetas (ofertas, favoritas). */
export function FilaProductos({ id, titulo, productos }: { id: string; titulo: string; productos: Producto[] }) {
  if (productos.length === 0) return null
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{titulo}</h2>
      <ul className="flex gap-3 overflow-x-auto pb-1 [scrollbar-width:none]">
        {productos.map((p) => (
          <li key={p.id} className="w-[167px] shrink-0"><ProductCard product={p} className="h-full" /></li>
        ))}
      </ul>
    </section>
  )
}
