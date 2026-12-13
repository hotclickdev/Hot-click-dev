import { useId, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { fotoProducto } from '@/components/comprador/productCardHelpers'
import { textoPrecioProducto } from '@/utils/precioProducto'
import { INICIALES_POR_COLECCION, iniciales, type Coleccion } from './coleccionesHelpers'

/** Colores de las iniciales: solo tokens neutros y el azul de marca (un único acento por tarjeta). */
const FONDOS_INICIAL = ['bg-hc-n-900', 'bg-hc-blue-600', 'bg-hc-n-600'] as const

/** Collage: una foto grande y dos pequeñas. Con menos fotos se reparte el espacio; sin fotos no se dibuja nada. */
function Collage({ fotos }: Readonly<{ fotos: string[] }>) {
  if (fotos.length === 0) return null
  const [grande, ...chicas] = fotos
  return (
    <div className={`grid h-[98px] gap-[2px] overflow-hidden lg:h-[104px] ${chicas.length > 0 ? 'grid-cols-[2fr_1fr]' : 'grid-cols-1'}`}>
      <span className="relative block min-h-0 overflow-hidden">
        <img src={grande} alt="" loading="lazy" decoding="async" className="absolute inset-0 size-full object-cover" />
      </span>
      {chicas.length > 0 && (
        <div className={`grid min-h-0 gap-[2px] ${chicas.length > 1 ? 'grid-rows-[repeat(2,minmax(0,1fr))]' : 'grid-rows-[minmax(0,1fr)]'}`}>
          {chicas.map((f) => (
            <span key={f} className="relative block min-h-0 overflow-hidden">
              <img src={f} alt="" loading="lazy" decoding="async" className="absolute inset-0 size-full object-cover" />
            </span>
          ))}
        </div>
      )}
    </div>
  )
}

/** Tarjeta de colección del Mixto 4: collage, nombre, una línea de descripción, 3 mini productos, iniciales de tiendas y «Ver N tiendas». */
export default function TarjetaColeccion({ coleccion }: Readonly<{ coleccion: Coleccion }>) {
  const { t } = useTranslation()
  const [abierta, setAbierta] = useState(false)
  const idLista = useId()
  const { clave, fotos, productos, tiendas } = coleccion
  const idTitulo = `${idLista}-titulo`

  return (
    <article aria-labelledby={idTitulo} className="flex h-full flex-col overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 transition-shadow duration-200 hover:shadow-[0_6px_18px_rgba(15,23,42,0.08)]">
      <Collage fotos={fotos} />
      <div className="flex flex-1 flex-col gap-2 p-[10px] lg:p-3">
        <div className="flex flex-col gap-[2px]">
          <h3 id={idTitulo} className="font-display text-[14px] font-bold leading-[18px] text-hc-n-900 lg:text-[15px]">{t(`marcasV2.colecciones.${clave}.nombre`)}</h3>
          <p className="line-clamp-2 text-[11px] leading-[14px] text-hc-n-600 lg:text-[12px] lg:leading-[16px]">{t(`marcasV2.colecciones.${clave}.descripcion`)}</p>
        </div>
        <ul className="grid grid-cols-3 gap-[6px]">
          {productos.map((p) => {
            const foto = fotoProducto(p)
            return (
              <li key={p.id} className="flex min-w-0 flex-col gap-[3px]">
                <Link to={`/productos/${p.id}`} aria-label={p.nombre} className="block overflow-hidden rounded-[8px] focus-visible:outline focus-visible:outline-2 focus-visible:outline-hc-blue-600">
                  {foto ? (
                    <img src={foto} alt="" loading="lazy" decoding="async" className="aspect-square w-full object-cover" />
                  ) : (
                    <span className="line-clamp-3 flex aspect-square w-full items-center justify-center rounded-[8px] border border-hc-n-200 p-1 text-center text-[10px] leading-[12px] text-hc-n-900">{p.nombre}</span>
                  )}
                </Link>
                <span className="truncate text-[11px] font-bold leading-[14px] text-hc-n-900">{textoPrecioProducto(p)}</span>
              </li>
            )
          })}
        </ul>
        <p className="text-[10px] leading-[12px] text-hc-n-600">{t('marcasV2.ivaIncluido')}</p>
        {tiendas.length > 0 && (
          <div className="mt-auto flex flex-wrap items-center gap-2 pt-1">
            <span aria-hidden="true" className="flex -space-x-[6px]">
              {tiendas.slice(0, INICIALES_POR_COLECCION).map((ti, i) => (
                <span key={ti.slug} className={`flex size-6 items-center justify-center rounded-full border-2 border-hc-n-0 text-[9px] font-bold text-hc-n-0 ${FONDOS_INICIAL[i % FONDOS_INICIAL.length]}`}>
                  {iniciales(ti.nombre)}
                </span>
              ))}
            </span>
            <button
              type="button"
              aria-expanded={abierta}
              aria-controls={idLista}
              onClick={() => setAbierta((v) => !v)}
              className="text-[12px] font-semibold leading-[16px] text-hc-blue-600 hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-hc-blue-600"
            >
              {t('marcasV2.verTiendas', { count: tiendas.length })} <span aria-hidden="true">{abierta ? '↑' : '→'}</span>
            </button>
          </div>
        )}
        {tiendas.length > 0 && (
          <ul id={idLista} hidden={!abierta} className={`${abierta ? 'flex' : 'hidden'} flex-col gap-1 border-t border-hc-n-200 pt-2`}>
            {tiendas.map((ti) => (
              <li key={ti.slug}>
                <Link to={`/tienda/${encodeURIComponent(ti.slug)}`} className="block truncate text-[12px] leading-[18px] text-hc-n-900 hover:underline">{ti.nombre}</Link>
              </li>
            ))}
          </ul>
        )}
      </div>
    </article>
  )
}
