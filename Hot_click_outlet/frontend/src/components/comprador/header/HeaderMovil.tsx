import { Link, useLocation } from 'react-router-dom'
import { useRebote } from '@/hooks/useRebote'
import { useTranslation } from 'react-i18next'
import Chip from '../Chip'
import IconoFigma from '../IconoFigma'
import { ICONOS_COMPRADOR } from '../iconosComprador'
import ThemeToggle from '@/components/ui/ThemeToggle'
import MarcaComprador from './MarcaComprador'
import { PLANES_DIRECTORIO, rutaDirectorioPlan } from '../negocios/negociosPublicos'
import { rutaCategoria, useHeaderComprador } from './useHeaderComprador'
import { navegacionV2Activa } from '@/config/featureFlags'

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
      {!enInicio && <BuscadorMovil onBuscarConFoto={onBuscarConFoto} texto={t('encabezadoV2.buscador')} />}
    </div>
  )
}

function BuscadorMovil({ onBuscarConFoto, texto }: HeaderMovilProps & { texto: string }) {
  const { t } = useTranslation()
  const { abrirBusqueda } = useHeaderComprador()
  return (
    <div className="flex w-full items-center gap-[10px] rounded-[12px] bg-hc-n-100 py-[6px] pl-[14px] pr-[6px]">
      <button
        type="button"
        onClick={abrirBusqueda}
        className="flex min-w-0 flex-1 items-center gap-[10px] text-left"
      >
        <IconoFigma src={ICONOS_COMPRADOR.buscador} size={20} className="text-hc-n-600" />
        <span className="min-w-0 flex-1 truncate text-[14px] text-hc-n-600">{texto}</span>
      </button>
      <button
        type="button"
        onClick={onBuscarConFoto}
        aria-label={t('comprador.header.buscarConFoto')}
        className="flex size-9 shrink-0 items-center justify-center rounded-[9px] bg-hc-n-0 text-hc-blue-600"
      >
        <IconoFigma src={ICONOS_COMPRADOR.buscarFoto} size={18} />
      </button>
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
        {PLANES_DIRECTORIO.map((p) => (
          <Chip key={p.alias} texto={t(p.nav)} to={rutaDirectorioPlan(p.alias)} />
        ))}
        {categorias.length > 0 && <span aria-hidden="true" className="h-5 w-px shrink-0 bg-hc-n-200" />}
        {categorias.map((categoria) => (
          <Chip key={categoria.id} texto={categoria.nombre} to={rutaCategoria(categoria.id)} />
        ))}
      </nav>
    </div>
  )
}
