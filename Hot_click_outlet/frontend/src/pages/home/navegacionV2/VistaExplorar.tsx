import { useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import Chip from '@/components/comprador/Chip'
import ProductCard from '@/components/comprador/ProductCard'
import { soloPublicables } from '@/pages/plataforma/destacados'
import { negocioService, type NegocioDestacado, type NegocioPublico } from '@/services/negocioService'
import { productService } from '@/services/productService'
import { TIPOS_CONTENIDO, type ContenidoPublico, type TipoContenido } from '@/services/contenidoPublicoService'
import type { Producto } from '@/types/producto'
import EncabezadoSeccion from '@/pages/home/compra/EncabezadoSeccion'
import TarjetaContenido from './TarjetaContenido'
import { useContenidoLista } from './useContenidoLista'
import { interesesDeContenido, mezclarMuro } from './navV2Helpers'
import AvatarTienda from './AvatarTienda'
import BloqueTiendas from '../marcasV2/BloqueTiendas'

const MARGEN = 'px-4 lg:px-8 xl:px-[max(120px,calc((100%_-_1200px)/2))]'
const VIGENCIA_MS = 60_000
const TAMANO_MURO = 24

function listaDePagina(data: unknown): Producto[] {
  if (Array.isArray(data)) return data as Producto[]
  if (data && typeof data === 'object' && 'content' in data) return (data as { content: Producto[] }).content ?? []
  return []
}

function TiendaDestacada({ negocio }: { negocio: NegocioDestacado }) {
  const { t } = useTranslation()
  return (
    <section aria-labelledby="ex-destacada" className="flex flex-col gap-3">
      <h2 id="ex-destacada" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{t('navegacionV2.explorar.tiendaDestacada')}</h2>
      <Link to={`/tienda/${encodeURIComponent(negocio.slug)}`} className="flex overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 max-sm:flex-col">
        {negocio.fotoPortada && (
          <span className="block aspect-[16/9] bg-hc-n-100 sm:aspect-auto sm:w-[320px] sm:shrink-0">
            <img src={negocio.fotoPortada} alt="" loading="lazy" decoding="async" className="size-full object-cover" />
          </span>
        )}
        <span className="flex min-w-0 flex-1 flex-col justify-center gap-1 p-4">
          <span className="truncate font-display text-[20px] font-extrabold leading-[24px] text-hc-n-900">{negocio.nombre}</span>
          <span className="truncate text-[13px] leading-[normal] text-hc-n-600">{[negocio.categoria, negocio.provincia].filter(Boolean).join(' · ')}</span>
          <span className="pt-1 text-[14px] font-semibold text-hc-blue-600">{t('navegacionV2.explorar.visitarTienda')}</span>
        </span>
      </Link>
    </section>
  )
}

/** Fila de filtro con su rótulo visible («Por tipo», «Por interés»): así se distinguen los dos filtros. */
function FilaFiltro({ rotulo, aria, children }: { rotulo: string; aria: string; children: ReactNode }) {
  return (
    <div className="flex items-center gap-3">
      <span aria-hidden="true" className="w-[76px] shrink-0 text-[12px] font-semibold text-hc-n-600 lg:w-[88px]">{rotulo}</span>
      <div role="group" aria-label={aria} className="flex min-w-0 gap-2 overflow-x-auto [scrollbar-width:none]">{children}</div>
    </div>
  )
}

function FiltroInteres({ intereses, grupo, onElegir }: { intereses: string[]; grupo: string; onElegir: (g: string) => void }) {
  const { t } = useTranslation()
  // Con un solo interés no hay nada que elegir.
  if (intereses.length < 2) return null
  return (
    <FilaFiltro rotulo={t('navegacionV2.explorar.porInteres')} aria={t('navegacionV2.explorar.filtroInteresAria')}>
      <Chip texto={t('navegacionV2.explorar.interesTodos')} variante={grupo === '' ? 'seleccionado' : 'categoria'} presionado={grupo === ''} onClick={() => onElegir('')} />
      {intereses.map((g) => (
        <Chip key={g} texto={g} variante={grupo === g ? 'seleccionado' : 'categoria'} presionado={grupo === g} onClick={() => onElegir(g)} />
      ))}
    </FilaFiltro>
  )
}

function DetrasDeCadaNegocio() {
  const { t } = useTranslation()
  const [tipo, setTipo] = useState<TipoContenido | ''>('')
  const [grupo, setGrupo] = useState('')
  const { items, cargando, apagado } = useContenidoLista({ tipo: tipo || undefined, grupo: grupo || undefined, size: 8 })
  // Los intereses salen del contenido publicado (sin filtros), así solo aparecen los que traen algo.
  const { items: base } = useContenidoLista({ size: 30 })
  const intereses = useMemo(() => interesesDeContenido(base), [base])
  const conFiltro = tipo !== '' || grupo !== ''
  // Con el contenido apagado en el servidor (404) o sin ninguno publicado, la fila se oculta sin error. Con un filtro elegido que no trae nada, queda para poder cambiar de chip.
  if (apagado || (!conFiltro && !cargando && items.length === 0)) return null
  const quitarFiltros = () => { setTipo(''); setGrupo('') }
  return (
    <section aria-labelledby="ex-detras" className="flex flex-col gap-3 lg:gap-4">
      <EncabezadoSeccion id="ex-detras" titulo={t('navegacionV2.explorar.detras')} nota={t('navegacionV2.explorar.detrasNota')} />
      <div className="flex flex-col gap-2">
        <FilaFiltro rotulo={t('navegacionV2.explorar.porTipo')} aria={t('navegacionV2.explorar.filtroTipoAria')}>
          <Chip texto={t('navegacionV2.explorar.tipos.todos')} variante={tipo === '' ? 'seleccionado' : 'categoria'} presionado={tipo === ''} onClick={() => setTipo('')} />
          {TIPOS_CONTENIDO.map((x) => (
            <Chip key={x} texto={t(`navegacionV2.explorar.tipos.${x}`)} variante={tipo === x ? 'seleccionado' : 'categoria'} presionado={tipo === x} onClick={() => setTipo(x)} />
          ))}
        </FilaFiltro>
        <FiltroInteres intereses={intereses} grupo={grupo} onElegir={setGrupo} />
      </div>
      {items.length === 0 ? (
        <div className="flex flex-wrap items-center gap-3 py-4">
          <p className="text-[13px] text-hc-n-600">{cargando ? t('navegacionV2.explorar.cargando') : t('navegacionV2.explorar.sinContenidoFiltro')}</p>
          {!cargando && conFiltro && (
            <button type="button" onClick={quitarFiltros} className="text-[13px] font-semibold text-hc-blue-600 hover:underline">{t('navegacionV2.explorar.quitarFiltros')}</button>
          )}
        </div>
      ) : (
        // Es el eje de Explorar: en el celular, fila deslizable; en PC, cuadrícula de 4 que se ve completa.
        <ul className="flex gap-3 overflow-x-auto pb-1 [scrollbar-width:none] lg:grid lg:grid-cols-4 lg:gap-4 lg:overflow-visible">
          {items.map((c) => (
            <li key={c.id} className="w-[220px] shrink-0 lg:w-auto"><TarjetaContenido contenido={c} llena /></li>
          ))}
        </ul>
      )}
    </section>
  )
}

function TiendasNuevas({ tiendas }: { tiendas: NegocioPublico[] }) {
  const { t } = useTranslation()
  if (tiendas.length === 0) return null
  return (
    <section aria-labelledby="ex-nuevas" className="flex flex-col gap-3">
      <h2 id="ex-nuevas" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{t('navegacionV2.explorar.tiendasNuevas')}</h2>
      <ul className="flex gap-3 overflow-x-auto pb-1 [scrollbar-width:none]">
        {tiendas.map((n) => (
          <li key={n.slug} className="w-[200px] shrink-0">
            <Link to={`/tienda/${encodeURIComponent(n.slug)}`} className="flex h-full items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-3">
              <AvatarTienda nombre={n.nombre} logoUrl={n.logoUrl} />
              <span className="flex min-w-0 flex-col">
                <span className="truncate text-[14px] font-semibold leading-[normal] text-hc-n-900">{n.nombre}</span>
                <span className="truncate text-[12px] leading-[normal] text-hc-n-600">{n.categoria || t('navegacionV2.explorar.productosTienda', { count: n.productos })}</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}

function MuroParaVos({ productos, contenidos }: { productos: Producto[]; contenidos: ContenidoPublico[] }) {
  const { t } = useTranslation()
  const piezas = useMemo(() => mezclarMuro(productos, contenidos), [productos, contenidos])
  if (piezas.length === 0) return null
  return (
    <section aria-labelledby="ex-para-vos" className="flex flex-col gap-3">
      <EncabezadoSeccion id="ex-para-vos" titulo={t('navegacionV2.explorar.paraVos')} nota={t('navegacionV2.explorar.paraVosNota')} />
      <ul className="grid grid-cols-[repeat(2,minmax(0,1fr))] gap-3 sm:grid-cols-[repeat(auto-fill,minmax(167px,1fr))] sm:gap-4">
        {piezas.map((p) => (
          <li key={`${p.tipo}-${p.tipo === 'producto' ? p.producto.id : p.contenido.id}`} className={p.tipo === 'contenido' ? 'col-span-2' : undefined}>
            {p.tipo === 'producto' ? <ProductCard product={p.producto} className="h-full" /> : <TarjetaContenido contenido={p.contenido} llena />}
          </li>
        ))}
      </ul>
    </section>
  )
}

/** Pestaña Explorar: «Detrás de cada negocio» (por tipo e interés), una tienda destacada, tiendas nuevas, «Tiendas» (buscador, colecciones y mapa) y el muro «Para vos». */
export default function VistaExplorar() {
  const { t } = useTranslation()
  const destacadaQuery = useQuery({
    queryKey: ['explorar', 'destacada'],
    queryFn: () => negocioService.destacados(1).then((r) => (Array.isArray(r.data) ? soloPublicables(r.data) : [])),
    staleTime: VIGENCIA_MS,
  })
  const nuevasQuery = useQuery({
    queryKey: ['explorar', 'tiendas-nuevas'],
    queryFn: () => negocioService.buscar({ limite: 8 }).then((r) => (Array.isArray(r.data) ? r.data : [])),
    staleTime: VIGENCIA_MS,
  })
  const catalogoQuery = useQuery({
    queryKey: ['home', 'catalogo', TAMANO_MURO],
    queryFn: () => productService.getAll(0, TAMANO_MURO).then((r) => listaDePagina(r.data)),
    staleTime: VIGENCIA_MS,
  })
  const { items: contenidoMuro } = useContenidoLista({ size: 12 })
  const destacada = destacadaQuery.data?.[0]

  return (
    <div className={`flex flex-col gap-8 bg-hc-n-50 py-5 lg:gap-10 lg:py-8 ${MARGEN}`}>
      <h1 className="sr-only">{t('navegacionV2.pestanas.explorar')}</h1>
      {/* D-03: «Detrás de cada negocio» es el eje de Explorar en el diseño Mixto 4, por eso va primero. */}
      <DetrasDeCadaNegocio />
      {destacada && <TiendaDestacada negocio={destacada} />}
      <TiendasNuevas tiendas={nuevasQuery.data ?? []} />
      <BloqueTiendas />
      <MuroParaVos productos={catalogoQuery.data ?? []} contenidos={contenidoMuro} />
    </div>
  )
}
