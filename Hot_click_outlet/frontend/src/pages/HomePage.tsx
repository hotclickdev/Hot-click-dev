import { lazy, Suspense, useMemo, type ReactNode } from 'react'
import PalabrasSube from '@/components/ui/PalabrasSube'
import { soloPublicables } from '@/pages/plataforma/destacados'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import MainLayout from '@/layouts/MainLayout'
import { negocioService } from '@/services/negocioService'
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
import { encontrarV3Activa, navegacionV2Activa } from '@/config/featureFlags'
import CabeceraEncontrar from './home/encontrar/CabeceraEncontrar'
import PestanasHome from './home/navegacionV2/PestanasHome'
import Spinner from '@/components/ui/Spinner'
import { vistaDeUrl } from './home/navegacionV2/navV2Helpers'
import Seo from '@/components/seo/Seo'
import HomeSeo from './home/HomeSeo'
import { useDatosInicio } from './home/compra/useDatosInicio'
import EncabezadoSeccion from './home/compra/EncabezadoSeccion'
import TarjetaAsistente from './home/compra/TarjetaAsistente'
import SeguiDondeLoDejaste from './home/compra/SeguiDondeLoDejaste'
import FranjaConfianza from './home/compra/FranjaConfianza'
import BannerDescubrir from './home/compra/BannerDescubrir'
import { MAX_POR_BLOQUE, armarBloques } from './home/compra/bannerSlides'
import {
  CHIPS_ASISTENTE, MAX_CATEGORIAS_HOME, MAX_NUEVOS, elegirDestacados, elegirNuevos,
} from './home/homeCompraHelpers'

const VistaProductos = lazy(() => import('./home/navegacionV2/VistaProductos'))
const VistaExplorar = lazy(() => import('./home/navegacionV2/VistaExplorar'))
const VistaMarcas = lazy(() => import('./home/marcasV2/VistaMarcas'))

const VIGENCIA_MS = 60_000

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
 * Hero del inicio (título animado, asistente, destacados y carrusel «Modo descubrir»). Es lo primero al entrar a `/`,
 * con la navegación nueva encendida o no. Comparte las consultas (mismas claves) con el resto del inicio.
 */
export function HeroInicio({ conPestanas = false }: { conPestanas?: boolean }) {
  const idTitulo = conPestanas ? 'hero-titulo' : 'home-titulo'
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  const { categorias } = useCategoriasCatalogo()
  const { destacadosQuery, catalogoQuery } = useDatosInicio()
  const negociosDestacadosQuery = useQuery({
    queryKey: ['home', 'carrusel', 'negocios', MAX_POR_BLOQUE],
    queryFn: () => negocioService.destacados(MAX_POR_BLOQUE).then((r) => (Array.isArray(r.data) ? soloPublicables(r.data) : [])),
    staleTime: VIGENCIA_MS,
  })
  const catalogo = catalogoQuery.data ?? []
  const destacados = elegirDestacados(destacadosQuery.data ?? [], catalogo)
  const bloquesCarrusel = armarBloques(destacadosQuery.data ?? [], negociosDestacadosQuery.data ?? [], catalogo)
  const cargandoCarrusel = catalogoQuery.isPending || destacadosQuery.isPending || negociosDestacadosQuery.isPending
  // Mientras llegan los datos la fila ocupa lo mismo que las tarjetas: si no, aparece de golpe y empuja todo (CLS, F4-003).
  const esqueletoDestacados = destacados.length === 0 && (catalogoQuery.isPending || destacadosQuery.isPending)
  const preguntar = (texto: string) => abrirChat(texto)
  return (
      <section
        aria-labelledby={idTitulo}
        className="flex flex-col lg:flex-row lg:gap-14 lg:bg-hc-n-0 lg:px-8 lg:pb-10 lg:pt-9 xl:px-[max(120px,calc((100%_-_1200px)/2))]"
      >
        <div className="hc-parallax-suave flex flex-col gap-3 bg-hc-n-0 py-[18px] lg:w-[420px] lg:shrink-0 lg:gap-4 lg:bg-transparent lg:p-0">
          <div className="flex flex-col gap-1 px-4 lg:gap-4 lg:px-0">
            <PalabrasSube como={conPestanas ? 'h2' : 'h1'} id={idTitulo} className="font-display text-[22px] font-bold leading-[28px] tracking-normal text-hc-n-900 [text-wrap:wrap] lg:text-[36px] lg:leading-[42px]" texto={t('home.compra.titulo')} />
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

/** Inicio de siempre (la vista «Marcas»). `pestanas` solo llega con la navegación nueva encendida. */
function HomeMarcas({ pestanas }: { pestanas?: ReactNode }) {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  const { categorias } = useCategoriasCatalogo()

  const { destacadosQuery, catalogoQuery } = useDatosInicio()

  const catalogo = catalogoQuery.data ?? []
  const destacados = elegirDestacados(destacadosQuery.data ?? [], catalogo)
  const nuevos = elegirNuevos(catalogo, destacados, MAX_NUEVOS)
  const preguntar = (texto: string) => abrirChat(texto)
  const pantallaDeFallo = usePantallaDeFallo()
  if (pantallaDeFallo) return pantallaDeFallo

  return (
    <MainLayout>
      {pestanas}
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

      {nuevos.length > 0 && (
        <section aria-labelledby="home-nuevos" className="flex flex-col gap-[14px] px-4 pb-[6px] pt-6 lg:gap-[18px] lg:px-8 lg:pb-2 lg:pt-11 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
          <EncabezadoSeccion
            id="home-nuevos"
            titulo={t('home.compra.nuevos')}
            accion={{ texto: t('home.compra.verTodo'), textoDesktop: t('home.compra.verCatalogo'), to: '/categorias' }}
          />
          <ul className="grid grid-cols-[repeat(2,minmax(0,167px))] justify-between gap-y-4 sm:grid-cols-[repeat(auto-fill,167px)] sm:justify-start sm:gap-x-4 lg:grid-cols-[repeat(6,minmax(0,167px))] lg:justify-between lg:gap-x-4">
            {nuevos.map((p, i) => (
              <li key={p.id} className={i >= 4 ? 'hidden lg:block' : undefined}>
                <ProductCard product={p} className="h-full" />
              </li>
            ))}
          </ul>
          <Link
            to="/categorias"
            className="flex items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 py-[13px] text-[14px] font-semibold leading-[normal] text-hc-n-900 lg:hidden"
          >
            {t('home.compra.verCatalogo')}
          </Link>
        </section>
      )}

      <FranjaConfianza />
      <TarjetaInstalarApp />
    </MainLayout>
  )
}

/**
 * Con la navegación nueva (`VITE_FF_NAVEGACION_V2=true`) el inicio tiene tres pestañas; apagada, es exactamente el inicio de siempre.
 * Marcas usa sus propios componentes (`home/marcasV2`): el diseño viejo no se reutiliza ni se toca.
 * Sin datos por un fallo, la entrada (`/`) muestra la pantalla completa; Productos y Explorar avisan con lo suyo.
 */
function HomeConPestanas() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const vista = vistaDeUrl(params.get('vista'))
  const pantallaDeFallo = usePantallaDeFallo()
  if (vista === 'marcas' && pantallaDeFallo) return pantallaDeFallo
  return (
    <MainLayout>
      {/* Marcas pinta el SEO de la portada (HomeSeo); las otras pestañas llevan su título y la misma canónica. */}
      {vista !== 'marcas' && <Seo title={`${t(`navegacionV2.pestanas.${vista}`)} | HotClick`} description={t('home.seoDescription')} url="https://hotclick.lat/" />}
      {encontrarV3Activa() ? <CabeceraEncontrar /> : <HeroInicio conPestanas />}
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
