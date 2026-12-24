import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import { fotoProducto } from '@/components/comprador/productCardHelpers'
import { RUTA_BUSCAR_FOTO } from '@/pages/buscar/rutasBuscar'
import useChatStore from '@/store/chatStore'
import type { Producto } from '@/types/producto'
import { textoPrecioProducto } from '@/utils/precioProducto'
import { useDatosInicio } from '../compra/useDatosInicio'
import { MAX_DESTACADOS, elegirDestacados } from '../homeCompraHelpers'
import { MARGEN } from './margen'

const FOCO = 'outline-none focus-visible:ring-2 focus-visible:ring-hc-blue-600 focus-visible:ring-offset-2 focus-visible:ring-offset-hc-n-0'
const CLASE_ACCESO = `flex min-h-[56px] w-full flex-col items-center justify-center gap-1 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-1 text-center text-[12px] font-semibold leading-[15px] text-hc-n-900 hover:border-hc-blue-600 lg:min-h-11 lg:w-auto lg:flex-row lg:gap-2 lg:px-3 lg:text-[13px] ${FOCO}`

const ACCESOS = [
  { clave: 'foto', icono: ICONOS_COMPRADOR.buscarFoto, to: RUTA_BUSCAR_FOTO },
  { clave: 'favoritos', icono: ICONOS_COMPRADOR.headerFavoritos, to: '/wishlist' },
  { clave: 'pedido', icono: ICONOS_COMPRADOR.navPedido, to: '/mis-pedidos' },
  { clave: 'asistente', icono: ICONOS_COMPRADOR.asistente, to: null },
] as const

/** Entradas del comprador que no están en otra parte del inicio: foto, favoritos, seguimiento del pedido y asistente. */
function AccesosRapidos() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  return (
    <ul aria-label={t('inicio.accesos.aria')} className="grid grid-cols-4 gap-2 lg:flex lg:flex-wrap">
      {ACCESOS.map((a) => {
        const completo = t(`inicio.accesos.${a.clave}`)
        const contenido = (
          <>
            <IconoFigma src={a.icono} size={18} className="text-hc-blue-600" />
            <span className="lg:hidden">{t(`inicio.accesos.${a.clave}Corto`)}</span>
            <span className="hidden lg:inline">{completo}</span>
          </>
        )
        return (
          <li key={a.clave}>
            {a.to
              ? <Link to={a.to} aria-label={completo} className={CLASE_ACCESO}>{contenido}</Link>
              : <button type="button" aria-label={completo} onClick={() => abrirChat()} className={CLASE_ACCESO}>{contenido}</button>}
          </li>
        )
      })}
    </ul>
  )
}

function DestacadoCompacto({ producto }: Readonly<{ producto: Producto }>) {
  const [rota, setRota] = useState(false)
  const foto = fotoProducto(producto)
  return (
    <Link
      to={`/productos/${producto.id}`}
      state={{ product: producto }}
      className={`flex h-[66px] items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-2 hover:border-hc-blue-600 ${FOCO}`}
    >
      <span className="flex size-12 shrink-0 items-center justify-center overflow-hidden rounded-[10px] bg-hc-blue-50">
        {foto && !rota
          ? <ImagenLiviana src={foto} anchos={[96, 160]} sizes="48px" alt="" loading="eager" onError={() => setRota(true)} className="size-full object-cover" />
          : <img src="/brand/hotclick-isotipo.png" alt="" className="w-3/5 object-contain" />}
      </span>
      <span className="flex min-w-0 flex-col gap-[2px]">
        <span className="truncate text-[13px] font-medium leading-[17px] text-hc-n-900">{producto.nombre}</span>
        <span className="font-display text-[14px] font-bold leading-[18px] text-hc-n-900">{textoPrecioProducto(producto)}</span>
      </span>
    </Link>
  )
}

/** Destacados del hero en una tira baja: fila deslizable en el celular, 2x2 en PC. Mientras cargan ocupan lo mismo (CLS). */
function DestacadosHero() {
  const { t } = useTranslation()
  const { destacadosQuery, catalogoQuery } = useDatosInicio()
  const destacados = elegirDestacados(destacadosQuery.data ?? [], catalogoQuery.data ?? [])
  const cargando = destacados.length === 0 && (catalogoQuery.isPending || destacadosQuery.isPending)
  if (!cargando && destacados.length === 0) return null
  return (
    <div className="flex min-w-0 flex-col gap-2 lg:w-[520px] lg:shrink-0">
      <p id="home-destacados" className="sr-only text-hc-n-600 lg:not-sr-only lg:text-[13px] lg:font-semibold lg:leading-[18px]">{t('home.compra.destacadosDesktop')}</p>
      <ul aria-labelledby="home-destacados" className="-mx-4 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:mx-0 lg:grid lg:grid-cols-2 lg:gap-3 lg:overflow-visible lg:px-0">
        {cargando
          ? Array.from({ length: MAX_DESTACADOS }, (_, n) => (
            <li key={n} aria-hidden="true" data-testid="destacado-esqueleto" className="w-[210px] shrink-0 lg:w-auto">
              <div className="hc-skeleton h-[66px] w-full rounded-[14px] border border-hc-n-200" />
            </li>
          ))
          : destacados.map((p) => (
            <li key={p.id} className="w-[210px] min-w-0 shrink-0 lg:w-auto"><DestacadoCompacto producto={p} /></li>
          ))}
      </ul>
    </div>
  )
}

/**
 * Hero del inicio con pestañas. Es corto a propósito: título, accesos y destacados tienen que verse junto con las pestañas
 * en la primera pantalla. El texto es fijo, sin animación de entrada ni observador: si el JS de movimiento no corre, igual
 * se lee. En Marcas el título es el `h1`; Productos y Explorar ya tienen el suyo.
 */
export default function HeroCorto({ principal }: Readonly<{ principal: boolean }>) {
  const { t } = useTranslation()
  const Titulo = principal ? 'h1' : 'h2'
  return (
    <section aria-labelledby="hero-titulo" className={`bg-hc-n-0 pb-3 pt-4 lg:pb-6 lg:pt-7 ${MARGEN}`}>
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between lg:gap-12">
        <div className="flex min-w-0 flex-col gap-3 lg:max-w-[632px] lg:gap-5">
          <div className="flex flex-col gap-1 lg:gap-2">
            <Titulo id="hero-titulo" className="font-display text-[22px] font-bold leading-[28px] tracking-normal text-hc-n-900 [text-wrap:balance] lg:text-[36px] lg:leading-[42px]">{t('inicio.hero.titulo')}</Titulo>
            <p className="text-[13px] leading-[18px] text-hc-n-600 [text-wrap:pretty] lg:text-[15px] lg:leading-[22px]">{t('inicio.hero.subtitulo')}</p>
          </div>
          <AccesosRapidos />
        </div>
        <DestacadosHero />
      </div>
    </section>
  )
}
