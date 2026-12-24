import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import type { NegocioPublico } from '@/services/negocioService'
import BannerDescubrir from '../compra/BannerDescubrir'
import EncabezadoSeccion from '../compra/EncabezadoSeccion'
import { iniciales } from '../compra/bannerSlides'
import { useBloquesCarrusel } from '../compra/useBloquesCarrusel'
import { RUTA_TODAS_LAS_TIENDAS } from './destinosInicio'
import { MAX_NEGOCIOS_INICIO, diaCostaRica, elegirNegociosInicio, fotosPorNegocio } from './seleccionNegocios'
import { useCatalogoInicio } from './useCatalogoInicio'
import { useNegociosPublicos } from './useNegociosPublicos'

const GRILLA = 'grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6 lg:gap-4'
const ALTO_FOTO = 'h-[96px] lg:h-[112px]'

/** Tarjeta de un negocio: foto de uno de sus productos; si falta o falla, su logo; si tampoco hay, sus iniciales. */
function TarjetaNegocio({ negocio, foto }: Readonly<{ negocio: NegocioPublico; foto: string | undefined }>) {
  const { t } = useTranslation()
  const [rotas, setRotas] = useState<string[]>([])
  const imagen = [foto, negocio.logoUrl].find((url) => url && !rotas.includes(url))
  return (
    <Link
      to={`/tienda/${encodeURIComponent(negocio.slug)}`}
      className="flex h-full flex-col overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 outline-none hover:border-hc-blue-600 focus-visible:ring-2 focus-visible:ring-hc-blue-600 focus-visible:ring-offset-2 focus-visible:ring-offset-hc-n-50"
    >
      <span className={`flex w-full items-center justify-center bg-hc-blue-50 ${ALTO_FOTO}`}>
        {imagen
          ? <ImagenLiviana key={imagen} src={imagen} anchos={[240, 360, 480]} sizes="(min-width: 1024px) 190px, 50vw" alt="" onError={() => setRotas((r) => [...r, imagen])} className={`size-full ${imagen === foto ? 'object-cover' : 'object-contain p-3'}`} />
          : <span aria-hidden="true" className="font-display text-[30px] font-extrabold leading-none text-hc-blue-600">{iniciales(negocio.nombre)}</span>}
      </span>
      <span className="flex min-w-0 flex-col gap-[2px] px-3 py-[10px]">
        <span className="truncate text-[14px] font-semibold leading-[18px] text-hc-n-900">{negocio.nombre}</span>
        <span className="min-h-4 truncate text-[12px] leading-4 text-hc-n-600">
          {negocio.categoria || (negocio.productos > 0 ? t('navegacionV2.explorar.productosTienda', { count: negocio.productos }) : '')}
        </span>
      </span>
    </Link>
  )
}

function ListaNegocios() {
  const { t } = useTranslation()
  const negociosQuery = useNegociosPublicos()
  const catalogoQuery = useCatalogoInicio()
  const [dia] = useState(() => diaCostaRica(Date.now()))
  const negocios = useMemo(() => elegirNegociosInicio(negociosQuery.data ?? [], dia), [negociosQuery.data, dia])
  const fotos = useMemo(() => fotosPorNegocio(catalogoQuery.data ?? []), [catalogoQuery.data])

  if (negociosQuery.isPending) {
    return (
      <ul aria-hidden="true" className={GRILLA}>
        {Array.from({ length: MAX_NEGOCIOS_INICIO }, (_, n) => (
          <li key={n}><div className="hc-skeleton h-[154px] rounded-[14px] border border-hc-n-200 lg:h-[170px]" /></li>
        ))}
      </ul>
    )
  }
  if (negociosQuery.isError) {
    return (
      <div role="status" className="flex flex-wrap items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-4 py-3">
        <p className="text-[13px] leading-[18px] text-hc-n-600">{t('inicio.negocios.error')}</p>
        <button type="button" onClick={() => void negociosQuery.refetch()} className="min-h-11 text-[13px] font-semibold text-hc-blue-600 hover:underline">{t('inicio.negocios.reintentar')}</button>
      </div>
    )
  }
  if (negocios.length === 0) return <p className="text-[13px] leading-[18px] text-hc-n-600">{t('inicio.negocios.vacio')}</p>
  return (
    <ul className={GRILLA}>
      {negocios.map((n) => <li key={n.slug} className="min-w-0"><TarjetaNegocio negocio={n} foto={fotos.get(n.slug)} /></li>)}
    </ul>
  )
}

/** Primera sección del inicio: seis negocios que rotan y, de cierre, el carrusel «Modo descubrir» en versión baja. */
export default function NegociosInicio() {
  const { t } = useTranslation()
  const { bloques, cargando } = useBloquesCarrusel()
  return (
    <section aria-labelledby="inicio-negocios" className="flex flex-col gap-3 lg:gap-4">
      <EncabezadoSeccion
        id="inicio-negocios"
        titulo={t('inicio.negocios.titulo')}
        nota={t('inicio.negocios.nota')}
        accion={{ texto: t('inicio.negocios.verTodos'), textoDesktop: t('inicio.negocios.verTodosDesktop'), to: RUTA_TODAS_LAS_TIENDAS }}
      />
      <ListaNegocios />
      <BannerDescubrir bloques={bloques} cargando={cargando} compacto />
    </section>
  )
}
