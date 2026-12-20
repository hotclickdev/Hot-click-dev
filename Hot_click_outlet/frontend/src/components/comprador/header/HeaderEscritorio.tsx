import { useCallback, useEffect, useRef, useState, type FormEvent, type RefObject } from 'react'
import { useRebote } from '@/hooks/useRebote'
import { Link, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '../IconoFigma'
import { ICONOS_COMPRADOR } from '../iconosComprador'
import ThemeToggle from '@/components/ui/ThemeToggle'
import MarcaComprador from './MarcaComprador'
import { PLANES_DIRECTORIO, rutaDirectorioPlan } from '../negocios/negociosPublicos'
import { LARGO_MAXIMO_CONSULTA, recortarConsulta } from '@/pages/catalogo/buscarExplorar'
import DesplegableBusqueda from './DesplegableBusqueda'
import { navegacionV2Activa } from '@/config/featureFlags'
import {
  RUTA_CATEGORIAS, RUTA_SERVICIOS_HOT, RUTA_VENDE, rutaCategoria, useConsultaBuscador, useHeaderComprador,
} from './useHeaderComprador'

const CATEGORIAS_VISIBLES_ESCRITORIO = 6

type HeaderEscritorioProps = {
  onBuscarConFoto: () => void
}

/**
 * Encabezado desktop del «Mixto 4» (con `VITE_FF_NAVEGACION_V2`): logo, buscador, «Vendé en HotClick» y el botón
 * oscuro «Tu pedido». Sin barra de categorías ni de planes: las categorías siguen en los filtros y en la búsqueda.
 */
function HeaderEscritorioV2({ onBuscarConFoto }: HeaderEscritorioProps) {
  const { t } = useTranslation()
  const { cantidadPedido, conSesion, rutaCuenta, rutaPanel } = useHeaderComprador()
  const rebote = useRebote(cantidadPedido)

  return (
    <div className="hidden items-center gap-8 border-b border-hc-n-200 bg-hc-n-0 px-8 py-3 leading-[normal] lg:flex xl:px-[max(120px,calc((100%_-_1200px)/2))]">
      <MarcaComprador tamano="escritorio" />
      <div className="relative z-20 min-w-px flex-1">
        <BuscadorEscritorio onBuscarConFoto={onBuscarConFoto} simple />
      </div>
      <div className="flex shrink-0 items-center gap-4 text-hc-n-900">
        {rutaPanel && (
          <Link to={rutaPanel} className="text-[13px] font-medium text-hc-n-600 hover:text-hc-n-900">
            {t('comprador.header.panel')}
          </Link>
        )}
        <a href={RUTA_VENDE} className="whitespace-nowrap text-[13px] font-semibold text-hc-n-900 hover:text-hc-n-600">
          {t('comprador.header.vende')}
        </a>
        <ThemeToggle className="min-h-11 min-w-11" />
        <Link
          to={rutaCuenta}
          aria-label={conSesion ? t('comprador.header.miCuenta') : t('comprador.header.ingresar')}
          className="flex min-h-11 min-w-11 items-center justify-center"
        >
          <IconoFigma src={ICONOS_COMPRADOR.headerIngresar} size={20} />
        </Link>
        <Link
          to="/carrito"
          data-carrito-destino=""
          aria-label={t('comprador.header.carrito', { count: cantidadPedido })}
          className="flex items-center gap-2 rounded-[10px] bg-hc-n-900 px-4 py-[10px] text-[13px] font-semibold text-hc-n-0 hover:opacity-90"
        >
          <IconoFigma src={ICONOS_COMPRADOR.headerCarritoDesktop} size={18} />
          {t('encabezadoV2.tuPedido')}
          {cantidadPedido > 0 && (
            <span key={rebote.key} className={`${rebote.className} rounded-full bg-hc-primary-boton px-[7px] py-[2px] text-[11px] font-bold text-hc-n-0`}>
              {cantidadPedido}
            </span>
          )}
        </Link>
      </div>
    </div>
  )
}

/** Header desktop del comprador (Figma `9:172`). Con la navegación nueva, el encabezado del «Mixto 4». */
export default function HeaderEscritorio(props: HeaderEscritorioProps) {
  return navegacionV2Activa() ? <HeaderEscritorioV2 {...props} /> : <HeaderEscritorioClasico {...props} />
}

function HeaderEscritorioClasico({ onBuscarConFoto }: HeaderEscritorioProps) {
  const { t } = useTranslation()
  const { cantidadPedido, conSesion, rutaCuenta, rutaPanel, categorias } = useHeaderComprador()
  const rebote = useRebote(cantidadPedido)

  return (
    <div className="hidden flex-col gap-[14px] border-b border-hc-n-200 bg-hc-n-0 px-8 pt-4 leading-[normal] lg:flex xl:px-[max(120px,calc((100%_-_1200px)/2))]">
      <div className="flex items-center gap-8">
        <MarcaComprador tamano="escritorio" />
        <div className="relative z-20 min-w-px flex-1">
          <BuscadorEscritorio onBuscarConFoto={onBuscarConFoto} />
        </div>
        <div className="flex shrink-0 items-center gap-4 text-hc-n-900">
          <ThemeToggle className="min-h-11 min-w-11" />
          {rutaPanel && (
            <Link to={rutaPanel} className="text-[14px] font-medium text-hc-n-600 hover:text-hc-n-900">
              {t('comprador.header.panel')}
            </Link>
          )}
          <Link to={rutaCuenta} className="flex items-center gap-[6px] text-[14px] font-medium">
            <IconoFigma src={ICONOS_COMPRADOR.headerIngresar} size={20} />
            {conSesion ? t('comprador.header.miCuenta') : t('comprador.header.ingresar')}
          </Link>
          <Link to="/wishlist" aria-label={t('comprador.header.favoritos')} className="flex">
            <IconoFigma src={ICONOS_COMPRADOR.headerFavoritos} size={22} />
          </Link>
          <Link
            to="/carrito"
            data-carrito-destino=""
            aria-label={t('comprador.header.carrito', { count: cantidadPedido })}
            className="flex items-center gap-[6px]"
          >
            <IconoFigma src={ICONOS_COMPRADOR.headerCarritoDesktop} size={22} />
            {cantidadPedido > 0 && (
              <span key={rebote.key} className={`${rebote.className} rounded-full bg-hc-primary-boton px-[7px] py-[2px] text-[11px] font-bold text-hc-n-0`}>
                {cantidadPedido}
              </span>
            )}
          </Link>
        </div>
      </div>

      <nav aria-label={t('comprador.header.categoriasAria')} className="flex items-center gap-[26px] pb-[14px] pt-1">
        <Link to={RUTA_CATEGORIAS} className="flex shrink-0 items-center gap-1 text-[14px] font-semibold text-hc-n-900">
          {t('comprador.header.todasCategorias')}
          <IconoFigma src={ICONOS_COMPRADOR.chevronAbajo} size={16} />
        </Link>
        {/* Tiendas por plan (directorio filtrado en el backend), separadas de las categorías por un divisor fino. */}
        {PLANES_DIRECTORIO.map((p) => (
          <Link
            key={p.alias}
            to={rutaDirectorioPlan(p.alias)}
            className="shrink-0 whitespace-nowrap text-[14px] font-medium text-hc-n-600 hover:text-hc-n-900"
          >
            {t(p.nav)}
          </Link>
        ))}
        <span aria-hidden="true" className="h-4 w-px shrink-0 bg-hc-n-200" />
        {/* Las categorías que no caben pasan a una segunda línea oculta: nunca empujan "Servicios HOT". */}
        <div className="flex h-[18px] min-w-0 flex-1 flex-wrap items-center gap-x-[26px] overflow-hidden">
          {categorias.slice(0, CATEGORIAS_VISIBLES_ESCRITORIO).map((categoria) => (
            <Link
              key={categoria.id}
              to={rutaCategoria(categoria.id)}
              className="shrink-0 whitespace-nowrap text-[14px] font-medium leading-[18px] text-hc-n-600 hover:text-hc-n-900"
            >
              {categoria.nombre}
            </Link>
          ))}
        </div>
        <Link to={RUTA_SERVICIOS_HOT} className="shrink-0 whitespace-nowrap text-[13px] font-medium text-hc-n-600">
          {t('comprador.header.serviciosHot')}
        </Link>
        <a href={RUTA_VENDE} className="shrink-0 whitespace-nowrap text-[13px] font-medium text-hc-n-600">
          {t('comprador.header.vende')}
        </a>
      </nav>
    </div>
  )
}

function useCerrarAlSalir(caja: RefObject<HTMLElement | null>, activo: boolean, cerrar: () => void) {
  useEffect(() => {
    if (!activo) return
    const alClick = (evento: MouseEvent) => {
      if (!caja.current?.contains(evento.target as Node)) cerrar()
    }
    const alTecla = (evento: KeyboardEvent) => { if (evento.key === 'Escape') cerrar() }
    document.addEventListener('mousedown', alClick)
    document.addEventListener('keydown', alTecla)
    return () => {
      document.removeEventListener('mousedown', alClick)
      document.removeEventListener('keydown', alTecla)
    }
  }, [activo, caja, cerrar])
}

/** `simple`: el buscador del «Mixto 4», solo el campo (Enter busca); la foto sigue en el buscador del celular. */
function BuscadorEscritorio({ onBuscarConFoto, simple = false }: HeaderEscritorioProps & { simple?: boolean }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [consulta, setConsulta] = useConsultaBuscador()
  const [abierto, setAbierto] = useState(false)
  const cajaRef = useRef<HTMLDivElement>(null)
  const cerrar = useCallback(() => setAbierto(false), [])
  const visible = abierto && consulta.trim().length > 0
  useCerrarAlSalir(cajaRef, visible, cerrar)

  const buscar = (evento: FormEvent) => {
    evento.preventDefault()
    cerrar()
    const texto = recortarConsulta(consulta)
    navigate(texto ? `/productos?search=${encodeURIComponent(texto)}` : '/categorias')
  }

  return (
    <div ref={cajaRef} className="relative">
      <form
        role="search"
        onSubmit={buscar}
        className={`hc-foco flex w-full items-center gap-[10px] bg-hc-n-100 pl-4 ${simple ? 'rounded-full py-1 pr-1' : 'rounded-[12px] py-[6px] pr-[6px]'}`}
      >
        <IconoFigma src={ICONOS_COMPRADOR.buscador} size={simple ? 18 : 20} className="text-hc-n-600" />
        <input
          type="search"
          value={consulta}
          maxLength={LARGO_MAXIMO_CONSULTA}
          onChange={(e) => { setConsulta(e.target.value.slice(0, LARGO_MAXIMO_CONSULTA)); setAbierto(true) }}
          onFocus={() => setAbierto(true)}
          placeholder={t(simple ? 'encabezadoV2.buscador' : 'comprador.header.buscadorDesktop')}
          aria-label={t('comprador.header.buscar')}
          aria-controls="resultados-busqueda"
          className={`hc-input-libre min-w-px flex-1 truncate bg-transparent text-hc-n-900 placeholder:text-hc-n-500 focus:outline-none [&::-webkit-search-cancel-button]:hidden [&::-webkit-search-decoration]:hidden ${simple ? 'py-[6px] text-[13px]' : 'text-[14px]'}`}
        />
        <button
          type="button"
          onClick={() => { cerrar(); onBuscarConFoto() }}
          aria-label={simple ? t('comprador.header.buscarConFoto') : undefined}
          className={simple
            ? 'flex size-9 shrink-0 items-center justify-center rounded-full text-hc-n-600 hover:text-hc-n-900'
            : 'flex shrink-0 items-center gap-[6px] rounded-[9px] bg-hc-n-0 px-3 py-[9px] text-[13px] font-semibold text-hc-blue-600'}
        >
          <IconoFigma src={ICONOS_COMPRADOR.buscarFotoDesktop} size={16} />
          {!simple && t('comprador.header.foto')}
        </button>
        {!simple && (
          <button
            type="submit"
            className="shrink-0 rounded-[9px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-[18px] py-[9px] text-[14px] font-semibold text-hc-n-0"
          >
            {t('comprador.header.buscar')}
          </button>
        )}
      </form>
      <DesplegableBusqueda consulta={consulta} abierto={visible} onCerrar={cerrar} onCambiar={setConsulta} />
    </div>
  )
}
