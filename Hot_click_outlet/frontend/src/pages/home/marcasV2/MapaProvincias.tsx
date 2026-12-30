import { useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import AvatarTienda from '@/pages/home/navegacionV2/AvatarTienda'
import type { Producto } from '@/types/producto'
import {
  FORMAS_PROVINCIA, LIENZO_MAPA, SLUGS_PROVINCIA, TIENDAS_POR_PROVINCIA, productosDeTienda, provinciasFueraDelTop, topProvincias,
  type Provincia, type SlugProvincia, type TiendaProvincia,
} from './provinciasHelpers'
import { NumeroBloque } from './NumeroBloque'
import { FilaProductos } from './FilaProductos'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

type Props = { provincias: Provincia[]; catalogo: Producto[] }

const idPanel = (slug: string) => `marcas-provincia-${slug}`

function MapaCostaRica({ provincias, top, abierta, onElegir }: Readonly<{
  provincias: Provincia[]; top: Provincia[]; abierta: SlugProvincia | null; onElegir: (s: SlugProvincia) => void
}>) {
  const { t } = useTranslation()
  const conTiendas = new Map(provincias.map((p) => [p.slug, p]))
  const puesto = new Map(top.map((p, i) => [p.slug, i + 1]))
  const tecla = (e: KeyboardEvent, s: SlugProvincia) => {
    if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onElegir(s) }
  }
  return (
    <svg viewBox={`0 0 ${LIENZO_MAPA.ancho} ${LIENZO_MAPA.alto}`} role="group" aria-label={t('marcasV2.mapa.aria')} className="h-auto w-full">
      {SLUGS_PROVINCIA.map((s) => {
        const p = conTiendas.get(s)
        const { d } = FORMAS_PROVINCIA[s]
        if (!p) return <path key={s} d={d} className="fill-hc-n-100 stroke-hc-n-0" strokeWidth={2} />
        const activa = abierta === s
        return (
          <path
            key={s}
            d={d}
            role="button"
            tabIndex={0}
            aria-label={t('marcasV2.mapa.provinciaAria', { provincia: p.nombre, count: p.tiendas.length })}
            aria-pressed={activa}
            aria-controls={idPanel(s)}
            onClick={() => onElegir(s)}
            onKeyDown={(e) => tecla(e, s)}
            className={`cursor-pointer stroke-hc-n-0 outline-none transition-colors duration-200 focus-visible:stroke-hc-n-900 ${activa ? 'fill-hc-blue-600' : 'fill-hc-blue-100 hover:fill-hc-blue-600/40'}`}
            strokeWidth={2}
          />
        )
      })}
      {top.map((p) => {
        const [x, y] = FORMAS_PROVINCIA[p.slug].centro
        const activa = abierta === p.slug
        return (
          <g key={p.slug} aria-hidden="true" className="pointer-events-none">
            <circle cx={x} cy={y} r={11} className={activa ? 'fill-hc-n-0' : 'fill-hc-n-900'} />
            <text x={x} y={y + 4} textAnchor="middle" className={`text-[11px] font-bold ${activa ? 'fill-hc-blue-600' : 'fill-hc-n-0'}`}>{puesto.get(p.slug)}</text>
          </g>
        )
      })}
    </svg>
  )
}

function TarjetaTiendaProvincia({ tienda, catalogo }: Readonly<{ tienda: TiendaProvincia; catalogo: Producto[] }>) {
  const { t } = useTranslation()
  const productos = useMemo(() => productosDeTienda(catalogo, tienda.slug), [catalogo, tienda.slug])
  const ruta = `/tienda/${encodeURIComponent(tienda.slug)}`
  return (
    <li className="flex flex-col gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-3">
      <div className="flex items-center gap-3">
        {tienda.logoUrl ? (
          <ImagenLiviana src={tienda.logoUrl} anchos={[80, 160]} sizes="48px" conTransparencia alt="" className="size-12 shrink-0 rounded-[12px] border border-hc-n-200 object-cover" />
        ) : (
          <AvatarTienda nombre={tienda.nombre} logoUrl={null} />
        )}
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="truncate font-display text-[15px] font-bold leading-[19px] text-hc-n-900">{tienda.nombre}</span>
          {tienda.tagline && <span className="line-clamp-1 text-[12px] leading-[16px] text-hc-n-600">{tienda.tagline}</span>}
        </div>
      </div>
      {productos.length > 0 && (
        <>
          <FilaProductos productos={productos} claseGrilla="grid grid-cols-4 gap-2" />
          <p className="text-[10px] leading-[12px] text-hc-n-600">{t('marcasV2.ivaIncluido')}</p>
        </>
      )}
      <Link
        to={ruta}
        className="self-start rounded-[10px] bg-hc-primary-boton px-3 py-[7px] text-[12px] font-semibold leading-[16px] text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
      >
        {t('marcasV2.provincias.verTienda')}
      </Link>
    </li>
  )
}

/**
 * Bloques 3 y 4 del Mixto 4: mapa ilustrado de Costa Rica con el Top 5 y provincias plegables.
 * Mapa y acordeón comparten la provincia abierta: tocar una provincia en el mapa abre su panel y viceversa.
 */
export default function MapaProvincias({ provincias, catalogo }: Readonly<Props>) {
  const { t, i18n } = useTranslation()
  const top = useMemo(() => topProvincias(provincias), [provincias])
  const fuera = useMemo(() => provinciasFueraDelTop(provincias), [provincias])
  const enLista = (nombres: string[]) => new Intl.ListFormat(i18n.language, { type: 'conjunction' }).format(nombres)
  const [abierta, setAbierta] = useState<SlugProvincia | null>(null)
  const refs = useRef(new Map<SlugProvincia, HTMLElement>())
  if (provincias.length === 0) return null

  const elegirDesdeMapa = (s: SlugProvincia) => {
    setAbierta(s)
    refs.current.get(s)?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }
  const alternar = (s: SlugProvincia) => setAbierta((actual) => (actual === s ? null : s))

  return (
    <>
      <section aria-labelledby="marcas-mapa" className="flex flex-col gap-3">
        <div className="flex flex-col gap-[2px]">
          <h2 id="marcas-mapa" className="flex items-center gap-2 font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[20px]">
            <NumeroBloque n={3} />
            {t('marcasV2.mapa.titulo')}
          </h2>
          <p className="text-[12px] leading-[16px] text-hc-n-600">{t('marcasV2.mapa.nota')}</p>
        </div>
        <div className="flex flex-col gap-4 rounded-[18px] border border-hc-n-200 bg-hc-n-0 p-4 lg:flex-row lg:items-center lg:gap-8 lg:p-6">
          <div className="lg:w-[56%]">
            <MapaCostaRica provincias={provincias} top={top} abierta={abierta} onElegir={elegirDesdeMapa} />
          </div>
          <div className="flex flex-1 flex-col gap-2">
            <h3 className="font-display text-[15px] font-bold text-hc-n-900">{t('marcasV2.mapa.top')}</h3>
            <ol className="flex flex-col gap-1">
              {top.map((p, i) => (
                <li key={p.slug}>
                  <button
                    type="button"
                    aria-pressed={abierta === p.slug}
                    aria-controls={idPanel(p.slug)}
                    onClick={() => elegirDesdeMapa(p.slug)}
                    className={`flex min-h-11 w-full items-center gap-3 rounded-[10px] px-2 py-2 text-left transition-colors ${abierta === p.slug ? 'bg-hc-blue-50' : 'hover:bg-hc-n-50'}`}
                  >
                    <span className="flex size-6 shrink-0 items-center justify-center rounded-full bg-hc-n-900 text-[12px] font-bold text-hc-n-0">{i + 1}</span>
                    <span className="flex-1 text-[14px] font-semibold text-hc-n-900">{p.nombre}</span>
                    <span className="text-[12px] text-hc-n-600">{t('marcasV2.provincias.cantidad', { count: p.tiendas.length })}</span>
                  </button>
                </li>
              ))}
            </ol>
            <div className="flex flex-col gap-1 px-2 text-[12px] leading-[16px] text-hc-n-600">
              <p>{t('marcasV2.mapa.topRegla')}</p>
              {fuera.conTiendas.length > 0 && <p>{t('marcasV2.mapa.topTambien', { provincias: enLista(fuera.conTiendas) })}</p>}
              {fuera.sinTiendas.length > 0 && <p>{t('marcasV2.mapa.topSinTiendas', { provincias: enLista(fuera.sinTiendas) })}</p>}
            </div>
          </div>
        </div>
      </section>

      <section aria-labelledby="marcas-provincias" className="flex flex-col gap-3">
        <h2 id="marcas-provincias" className="flex items-center gap-2 font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[20px]">
          <NumeroBloque n={4} />
          {t('marcasV2.provincias.titulo')}
        </h2>
        <ul className="flex flex-col gap-2">
          {provincias.map((p) => {
            const abiertaEsta = abierta === p.slug
            return (
              <li
                key={p.slug}
                ref={(el) => { if (el) refs.current.set(p.slug, el); else refs.current.delete(p.slug) }}
                className={`overflow-hidden rounded-[14px] border bg-hc-n-0 transition-colors ${abiertaEsta ? 'border-hc-blue-600' : 'border-hc-n-200'}`}
              >
                <h3>
                  <button
                    type="button"
                    aria-expanded={abiertaEsta}
                    aria-controls={idPanel(p.slug)}
                    onClick={() => alternar(p.slug)}
                    className="flex w-full items-center gap-3 px-4 py-3 text-left"
                  >
                    <span className="flex-1 font-display text-[16px] font-bold text-hc-n-900">{p.nombre}</span>
                    <span className="text-[12px] text-hc-n-600">{t('marcasV2.provincias.cantidad', { count: p.tiendas.length })}</span>
                    <span aria-hidden="true" className={`text-hc-n-600 transition-transform duration-200 ${abiertaEsta ? 'rotate-180' : ''}`}>⌄</span>
                  </button>
                </h3>
                <div id={idPanel(p.slug)} hidden={!abiertaEsta} className={`${abiertaEsta ? 'flex' : 'hidden'} flex-col gap-3 px-4 pb-4`}>
                  <ul className="grid gap-3 lg:grid-cols-3">
                    {p.tiendas.slice(0, TIENDAS_POR_PROVINCIA).map((ti) => <TarjetaTiendaProvincia key={ti.slug} tienda={ti} catalogo={catalogo} />)}
                  </ul>
                  <Link to={`/tiendas/${p.slug}`} className="self-start text-[13px] font-semibold text-hc-blue-600 hover:underline">
                    {t('marcasV2.provincias.verTodas', { count: p.tiendas.length, provincia: p.nombre })} <span aria-hidden="true">→</span>
                  </Link>
                </div>
              </li>
            )
          })}
        </ul>
      </section>
    </>
  )
}
