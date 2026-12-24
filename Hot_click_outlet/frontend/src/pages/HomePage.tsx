import { lazy, Suspense, useMemo, type ReactNode } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import MainLayout from '@/layouts/MainLayout'
import useChatStore from '@/store/chatStore'
import Chip from '@/components/comprador/Chip'
import ProductCard from '@/components/comprador/ProductCard'
import CategoryTile from '@/components/comprador/CategoryTile'
import { useCategoriasCatalogo } from '@/components/comprador/useCategoriasCatalogo'
import { rutaCategoria } from '@/components/comprador/header/useHeaderComprador'
import PantallaFalloServidor from '@/components/comprador/estados/PantallaFalloServidor'
import { esFalloServidor, referenciaDelError } from '@/components/comprador/estados/falloServidorHelpers'
import PantallaSinConexion from '@/components/comprador/estados/PantallaSinConexion'
import { esSinConexion } from '@/components/comprador/estados/conexionHelpers'
import TarjetaInstalarApp from '@/components/comprador/instalar/TarjetaInstalarApp'
import { navegacionV2Activa } from '@/config/featureFlags'
import PestanasHome from './home/navegacionV2/PestanasHome'
import Spinner from '@/components/ui/Spinner'
import { vistaDeUrl } from './home/navegacionV2/navV2Helpers'
import HomeSeo from './home/HomeSeo'
import { useDatosInicio } from './home/compra/useDatosInicio'
import EncabezadoSeccion from './home/compra/EncabezadoSeccion'
import TarjetaAsistente from './home/compra/TarjetaAsistente'
import SeguiDondeLoDejaste from './home/compra/SeguiDondeLoDejaste'
import FranjaConfianza from './home/compra/FranjaConfianza'
import BannerDescubrir from './home/compra/BannerDescubrir'
import { useBloquesCarrusel } from './home/compra/useBloquesCarrusel'
import HeroCorto from './home/inicio/HeroCorto'
import { CHIPS_ASISTENTE, MAX_CATEGORIAS_HOME, elegirDestacados } from './home/homeCompraHelpers'

const VistaProductos = lazy(() => import('./home/navegacionV2/VistaProductos'))
const VistaExplorar = lazy(() => import('./home/navegacionV2/VistaExplorar'))
const VistaMarcas = lazy(() => import('./home/marcasV2/VistaMarcas'))

/** Tarjeta de producto vacía del mismo tamaño (Figma `5:23`, 167x280) mientras cargan los destacados. */
const TARJETAS_ESQUELETO = [0, 1, 2, 3] as const
function EsqueletoTarjetas() {
  return TARJETAS_ESQUELETO.map((n) => (
    <li key={n} aria-hidden="true" data-testid="destacado-esqueleto" className="w-[167px] shrink-0 lg:w-auto">
      <div className="hc-skeleton aspect-[167/280] w-full rounded-[14px] border border-hc-n-200" />
    </li>
  ))
}

/**
 * Hero del inicio clásico (navegación nueva apagada): título, asistente, destacados y carrusel «Modo descubrir».
 * Con pestañas se usa `HeroCorto`.
 */
export function HeroInicio() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  const { categorias } = useCategoriasCatalogo()
  const { destacadosQuery, catalogoQuery } = useDatosInicio()
  const { bloques: bloquesCarrusel, cargando: cargandoCarrusel } = useBloquesCarrusel()
  const catalogo = catalogoQuery.data ?? []
  const destacados = elegirDestacados(destacadosQuery.data ?? [], catalogo)
  // Mientras llegan los datos la fila ocupa lo mismo que las tarjetas: si no, aparece de golpe y empuja todo (CLS, F4-003).
  const esqueletoDestacados = destacados.length === 0 && (catalogoQuery.isPending || destacadosQuery.isPending)
  const preguntar = (texto: string) => abrirChat(texto)
  return (
      <section
        aria-labelledby="home-titulo"
        className="flex flex-col lg:flex-row lg:gap-14 lg:bg-hc-n-0 lg:px-8 lg:pb-10 lg:pt-9 xl:px-[max(120px,calc((100%_-_1200px)/2))]"
      >
        <div className="flex flex-col gap-3 bg-hc-n-0 py-[18px] lg:w-[420px] lg:shrink-0 lg:gap-4 lg:bg-transparent lg:p-0">
          <div className="flex flex-col gap-1 px-4 lg:gap-4 lg:px-0">
            <h1 id="home-titulo" className="font-display text-[22px] font-bold leading-[28px] tracking-normal text-hc-n-900 [text-wrap:wrap] lg:text-[36px] lg:leading-[42px]">{t('home.compra.titulo')}</h1>
            <p className="text-[13px] leading-[18px] text-hc-n-600 lg:text-[15px] lg:leading-[22px]">
              <span className="lg:hidden">{t('home.compra.subtituloMovil')}</span>
              <span className="hidden lg:inline">{t('home.compra.subtitulo')}</span>
            </p>
          </div>
          {categorias.length > 0 && (
            <nav aria-label={t('comprador.header.categoriasAria')} className="hidden flex-wrap gap-2 lg:flex">
              {categorias.slice(0, 5).map((c) => <Chip key={c.id} texto={c.nombre} to={rutaCategoria(c.slug)} />)}
            </nav>
          )}
          <div className="flex gap-2 overflow-x-auto px-4 [scrollbar-width:none] lg:hidden">
            {CHIPS_ASISTENTE.map((clave) => (
              <Chip key={clave} texto={t(clave)} variante="asistente" onClick={() => preguntar(t(clave))} />
            ))}
          </div>
          <TarjetaAsistente variante="hero" onPreguntar={preguntar} className="hidden lg:flex" />
        </div>

        <div className="flex min-w-0 flex-1 flex-col gap-3 pb-[6px] pt-[22px] lg:gap-4 lg:p-0">
          <div className="px-4 lg:px-0">
            <EncabezadoSeccion
              id="home-destacados"
              titulo={t('home.compra.destacados')}
              tituloDesktop={t('home.compra.destacadosDesktop')}
              accion={{ texto: t('home.compra.verTodo'), to: '/categorias' }}
            />
          </div>
          <ul aria-labelledby="home-destacados" className="flex snap-x snap-mandatory gap-3 overflow-x-auto overscroll-x-contain px-4 [scrollbar-width:none] lg:grid lg:grid-cols-[repeat(4,minmax(0,167px))] lg:justify-between lg:overflow-visible lg:px-0">
            {destacados.map((p, i) => (
              <li key={p.id} className="w-[167px] shrink-0 snap-start lg:w-auto">
                <ProductCard product={p} priority={i < 2} className="h-full" />
              </li>
            ))}
            {esqueletoDestacados && <EsqueletoTarjetas />}
          </ul>
          <BannerDescubrir bloques={bloquesCarrusel} cargando={cargandoCarrusel} />
        </div>
      </section>
  )
}

/** Pantalla completa de «fallo del servidor» o «sin conexión» cuando el inicio no tiene ningún dato que mostrar; si no, `null`. */
function usePantallaDeFallo(): ReactNode {
  const { destacadosQuery, catalogoQuery } = useDatosInicio()
  const catalogo = catalogoQuery.data ?? []
  const sinDatos = catalogo.length === 0 && elegirDestacados(destacadosQuery.data ?? [], catalogo).length === 0
  const referencia = useMemo(() => referenciaDelError(catalogoQuery.error), [catalogoQuery.error])
  if (!sinDatos) return null
  const reintentar = () => { void catalogoQuery.refetch(); void destacadosQuery.refetch() }
  if (esFalloServidor(catalogoQuery.error)) return <PantallaFalloServidor referencia={referencia} onReintentar={reintentar} />
  if (esSinConexion(catalogoQuery.error) || esSinConexion(destacadosQuery.error)) return <PantallaSinConexion onReintentar={reintentar} />
  return null
}

/** Inicio clásico, con la navegación nueva apagada. */
function HomeMarcas() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  const { categorias } = useCategoriasCatalogo()

  const { destacadosQuery, catalogoQuery } = useDatosInicio()

  const catalogo = catalogoQuery.data ?? []
  const destacados = elegirDestacados(destacadosQuery.data ?? [], catalogo)
  const preguntar = (texto: string) => abrirChat(texto)
  const pantallaDeFallo = usePantallaDeFallo()
  if (pantallaDeFallo) return pantallaDeFallo

  return (
    <MainLayout>
      <HomeSeo destacados={destacados} />

      <HeroInicio />

      {/* Figma: en móvil "Seguí donde lo dejaste" va antes de categorías (`12:370`); en desktop después (`9:340`, `9:379`). */}
      <div className="flex flex-col">
        <div className="order-1 lg:order-2">
          <SeguiDondeLoDejaste />
        </div>
        {categorias.length > 0 && (
          <section aria-labelledby="home-categorias" className="order-2 flex flex-col gap-[14px] px-4 pb-[6px] pt-6 lg:order-1 lg:gap-[18px] lg:px-8 lg:pb-2 lg:pt-11 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
            <EncabezadoSeccion
              id="home-categorias"
              titulo={t('home.compra.categorias')}
              accion={{ texto: t('home.compra.todas'), textoDesktop: t('home.compra.todasDesktop'), to: '/categorias' }}
            />
            <ul className="grid grid-cols-[repeat(2,minmax(0,167px))] justify-between gap-y-[18px] sm:grid-cols-[repeat(auto-fill,167px)] sm:justify-start sm:gap-x-4 lg:grid-cols-[repeat(6,minmax(0,167px))] lg:justify-between lg:gap-x-4">
              {categorias.slice(0, MAX_CATEGORIAS_HOME).map((c) => (
                <li key={c.id}>
                  <CategoryTile nombre={c.nombre} cantidad={c.cantidad} fotoUrl={c.fotoUrl} to={rutaCategoria(c.slug)} />
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>

      <section aria-label={t('home.compra.asistenteTitulo')} className="px-4 pb-[6px] pt-6 lg:hidden">
        <TarjetaAsistente variante="seccion" onPreguntar={preguntar} />
      </section>

      <FranjaConfianza />
      <TarjetaInstalarApp />
    </MainLayout>
  )
}

/**
 * Con la navegación nueva (`VITE_FF_NAVEGACION_V2=true`) el inicio tiene tres pestañas; apagada, es el inicio clásico.
 * Las pestañas van pegadas al hero: las dos cosas se ven juntas en la primera pantalla.
 * Sin datos por un fallo, la entrada (`/`) muestra la pantalla completa; Productos y Explorar avisan con lo suyo.
 */
function HomeConPestanas() {
  const [params] = useSearchParams()
  const vista = vistaDeUrl(params.get('vista'))
  const pantallaDeFallo = usePantallaDeFallo()
  if (vista === 'marcas' && pantallaDeFallo) return pantallaDeFallo
  return (
    <MainLayout>
      <HeroCorto principal={vista === 'marcas'} />
      <PestanasHome vista={vista} />
      <Suspense fallback={<div className="flex justify-center py-24"><Spinner variante="figma" /></div>}>
        {vista === 'marcas' && <VistaMarcas />}
        {vista === 'productos' && <VistaProductos />}
        {vista === 'explorar' && <VistaExplorar />}
      </Suspense>
    </MainLayout>
  )
}

export default function HomePage() {
  return navegacionV2Activa() ? <HomeConPestanas /> : <HomeMarcas />
}
