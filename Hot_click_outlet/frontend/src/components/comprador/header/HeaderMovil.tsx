import { Link, useLocation } from 'react-router-dom'
import { useRebote } from '@/hooks/useRebote'
import { useTranslation } from 'react-i18next'
import Chip from '../Chip'
import IconoFigma from '../IconoFigma'
import { ICONOS_COMPRADOR } from '../iconosComprador'
import ThemeToggle from '@/components/ui/ThemeToggle'
import MarcaComprador from './MarcaComprador'
import { rutaCategoria, useHeaderComprador } from './useHeaderComprador'
import { encontrarV3Activa, navegacionV2Activa } from '@/config/featureFlags'
import BotonAsistente from '@/pages/home/encontrar/BotonAsistente'

type HeaderMovilProps = {
  onBuscarConFoto: () => void
}

/**
 * Encabezado móvil del «Mixto 4» (con `VITE_FF_NAVEGACION_V2`): logo, botón oscuro del carrito y el buscador.
 * Sin chips de planes ni de categorías (siguen en Categorías de la barra inferior, los filtros y la búsqueda).
 */
function HeaderMovilV2({ onBuscarConFoto }: HeaderMovilProps) {
  const { t } = useTranslation()
  const { cantidadPedido } = useHeaderComprador()
  const rebote = useRebote(cantidadPedido)
  // En el inicio el prototipo pone las pestañas justo debajo del logo y el buscador de cada pestaña después;
  // la búsqueda general sigue en «Buscar» de la barra inferior.
  const enInicio = useLocation().pathname === '/'

  return (
    <div className="flex flex-col gap-3 border-b border-hc-n-200 bg-hc-n-0 px-4 py-3 leading-[normal] lg:hidden">
      <div className="flex items-center justify-between">
        <MarcaComprador tamano="movil" />
        <div className="flex items-center gap-1 text-hc-n-900">
          <ThemeToggle className="min-h-11 min-w-11" />
          <Link
            to="/carrito"
            data-carrito-destino=""
            aria-label={t('comprador.header.carrito', { count: cantidadPedido })}
            className="relative flex size-11 items-center justify-center rounded-[12px] bg-hc-n-900 text-hc-n-0"
          >
            <IconoFigma src={ICONOS_COMPRADOR.headerCarrito} size={20} />
            {cantidadPedido > 0 && (
              <span key={rebote.key} className={`${rebote.className} absolute right-[-4px] top-[-4px] flex size-[18px] items-center justify-center rounded-full bg-hc-primary-boton text-[10px] font-bold text-hc-n-0`}>
                {cantidadPedido}
              </span>
            )}
          </Link>
        </div>
      </div>
      {/* «Encontrar»: buscador, cámara y asistente fijos arriba también en el inicio, sin desplazar. */}
      {(!enInicio || encontrarV3Activa()) && <BuscadorMovil onBuscarConFoto={onBuscarConFoto} texto={t('encabezadoV2.buscador')} conAsistente={encontrarV3Activa()} />}
    </div>
  )
}

function BuscadorMovil({ onBuscarConFoto, texto, conAsistente = false }: HeaderMovilProps & { texto: string; conAsistente?: boolean }) {
  const { t } = useTranslation()
  const { abrirBusqueda } = useHeaderComprador()
  // QA: sin asistente el botón de búsqueda mide lo que el texto y la cámara 36 px; el `::after` (patrón de
  // BarraInferior/ProductCard) les da 44 px de área táctil sin agrandar el dibujo ni el encabezado.
  return (
    <div className="flex w-full items-center gap-[10px] rounded-[12px] bg-hc-n-100 py-[6px] pl-[14px] pr-[6px]">
      <button
        type="button"
        onClick={abrirBusqueda}
        className={`relative flex min-w-0 flex-1 items-center gap-[10px] text-left ${conAsistente ? 'min-h-11' : 'after:absolute after:left-1/2 after:top-1/2 after:h-11 after:w-full after:min-w-11 after:-translate-x-1/2 after:-translate-y-1/2'}`}
      >
        <IconoFigma src={ICONOS_COMPRADOR.buscador} size={20} className="text-hc-n-600" />
        <span className="min-w-0 flex-1 truncate text-[14px] text-hc-n-600">{texto}</span>
      </button>
      <button
        type="button"
        onClick={onBuscarConFoto}
        aria-label={t('comprador.header.buscarConFoto')}
        className={`relative flex shrink-0 items-center justify-center bg-hc-n-0 text-hc-blue-600 ${conAsistente ? 'size-11 rounded-[12px]' : 'size-9 rounded-[9px] after:absolute after:left-1/2 after:top-1/2 after:size-11 after:-translate-x-1/2 after:-translate-y-1/2'}`}
      >
        <IconoFigma src={ICONOS_COMPRADOR.buscarFoto} size={18} />
      </button>
      {conAsistente && <BotonAsistente />}
    </div>
  )
}

/** Header móvil del comprador (Figma `7:3`). Con la navegación nueva, el encabezado del «Mixto 4». */
export default function HeaderMovil(props: HeaderMovilProps) {
  return navegacionV2Activa() ? <HeaderMovilV2 {...props} /> : <HeaderMovilClasico {...props} />
}

function HeaderMovilClasico({ onBuscarConFoto }: HeaderMovilProps) {
  const { t } = useTranslation()
  const { cantidadPedido, categorias } = useHeaderComprador()
  const rebote = useRebote(cantidadPedido)

  return (
    <div className="flex flex-col gap-3 border-b border-hc-n-200 bg-hc-n-0 px-4 py-3 leading-[normal] lg:hidden">
      <div className="flex items-center justify-between">
        <MarcaComprador tamano="movil" />
        {/* QA C-24: cada icono tiene un área táctil de 44×44 (el dibujo sigue de 22 px); sin `gap` para que el
            espaciado visible quede como en Figma. */}
        <div className="flex items-center text-hc-n-900">
          <ThemeToggle className="min-h-11 min-w-11" />
          <Link to="/wishlist" aria-label={t('comprador.header.favoritos')} className="flex min-h-11 min-w-11 items-center justify-center">
            <IconoFigma src={ICONOS_COMPRADOR.headerFavoritos} size={22} />
          </Link>
          <Link
            to="/carrito"
            data-carrito-destino=""
            aria-label={t('comprador.header.carrito', { count: cantidadPedido })}
            className="flex min-h-11 min-w-11 items-center justify-center"
          >
            <span className="relative h-6 w-[26px]">
              <IconoFigma src={ICONOS_COMPRADOR.headerCarrito} size={22} className="absolute left-0 top-px" />
              {cantidadPedido > 0 && (
                <span key={rebote.key} className={`${rebote.className} absolute left-[13px] top-[-5px] flex size-4 items-center justify-center rounded-full bg-hc-primary-boton text-[10px] font-bold text-hc-n-0`}>
                  {cantidadPedido}
                </span>
              )}
            </span>
          </Link>
        </div>
      </div>

      <BuscadorMovil onBuscarConFoto={onBuscarConFoto} texto={t('comprador.header.buscadorMovil')} />

      <nav aria-label={t('comprador.header.categoriasAria')} className="-mx-4 flex items-center gap-2 overflow-x-auto px-4 [scrollbar-width:none]">
        {categorias.map((categoria) => (
          <Chip key={categoria.id} texto={categoria.nombre} to={rutaCategoria(categoria.slug)} />
        ))}
      </nav>
    </div>
  )
}
