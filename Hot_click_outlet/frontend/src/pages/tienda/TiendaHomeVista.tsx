import type { FormEvent, ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import TextoConCifra from '@/components/ui/CifraAnimada'
import IconoFigma from '@/components/comprador/IconoFigma'
import { esColorClaro } from '@/utils/contraste'
import { estiloAcentoMarca, estiloPerfilTienda, marcaTienda, resolverEstiloTienda, TEMAS_TIENDA } from './tiendaTheme'
import FondoTienda from './FondoTienda'
import { useFondoActivo } from './useFondoActivo'
import { ICONOS_TIENDA } from './iconosTienda'
import TiendaPortada from './TiendaPortada'
import TiendaEncabezadoNegocio from './TiendaEncabezadoNegocio'
import TiendaComoComprarle from './TiendaComoComprarle'
import TiendaProductoCard from './TiendaProductoCard'
import EsqueletoCatalogo from './EsqueletoCatalogo'
import TiendaCatalogoError from './TiendaCatalogoError'
import TiendaCatalogoNuevo from './TiendaCatalogoNuevo'
import TiendaCatalogoBusquedaVacia from './TiendaCatalogoBusquedaVacia'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'

export type CategoriaTienda = { id: Id; nombreCategoria?: string }

const TITULO_SECCION = 'font-display text-[17px] font-bold leading-[normal] text-hc-n-900 lg:text-lg lg:leading-[23px]'

export type TiendaHomeVistaProps = {
  slug: string
  empresa: EmpresaTiendaPublica | null
  nombre: string
  sobreNosotros: string
  /** Estilo de las fichas de la tienda (`VITE_FF_FICHA_V2`). */
  v2: boolean
  /** Aplica el mapeo de los tres colores del negocio (principal/secundario/acento). Solo con VITE_FF_TEMAS_TIENDA o en la vista previa. */
  coloresMarca?: boolean
  /** Fondo con imagen (solo se pinta con el interruptor de apariencia encendido); `null` = la tienda de siempre. */
  apariencia: AparienciaTienda | null
  productos: readonly Producto[]
  categorias: readonly CategoriaTienda[]
  loading: boolean
  loadError: boolean
  catalogoNuevo: boolean
  busquedaVacia: boolean
  totalProductos: number
  page: number
  totalPages: number
  busqueda: string
  catActiva: Id | null
  agregados: Readonly<Record<string, boolean>>
  historias?: ReactNode
  verPedido?: ReactNode
  onBusqueda: (v: string) => void
  onBuscar: (e: FormEvent) => void
  onFiltrar: (id: Id | null) => void
  onCargar: (p: number) => void
  onAgregar: (producto: Producto) => void
  onLimpiar: () => void
  onReintentar: () => void
}

/**
 * Perfil del negocio en /tienda/:slug (Figma `29:922` móvil, `29:2308` escritorio, `51:2468` con los
 * colores de la tienda): portada, encabezado, sobre nosotros, catálogo con buscador y categorías, y "Cómo comprarle".
 * Los colores de marca: `--t-primary` (banner y botones principales), `--t-secondary` (fondos suaves, bordes y logo sin imagen) y
 * `--t-accent` (botones «+», chip activo e íconos). El patrón (estilo) no los reemplaza.
 * Es el ÚNICO diseño de tienda: lo comparten `TiendaHomePage` y la vista previa de «Apariencia de tu tienda».
 */
export default function TiendaHomeVista(p: TiendaHomeVistaProps) {
  const { t } = useTranslation()
  const { slug, empresa, nombre, sobreNosotros, v2, productos, loading, loadError, catalogoNuevo } = p
  const tema = TEMAS_TIENDA[resolverEstiloTienda(empresa?.estiloTienda, empresa?.categoriaNegocio)]
  const fondo = useFondoActivo(p.apariencia)
  const marca = marcaTienda(empresa, p.coloresMarca ?? false)
  const estilo = v2 ? { ...estiloPerfilTienda(tema, marca.acento), '--hc-velo-color': tema.bg } : marca.acento ? estiloAcentoMarca(marca.acento) : undefined
  const clases = [v2 ? `hc-estilo-tienda${esColorClaro(tema.bg) ? ' hc-papel-blanco' : ''}` : '', fondo.src ? 'relative isolate' : ''].filter(Boolean).join(' ')

  return (
    <div className={clases || undefined} style={estilo} data-estilo-tienda={v2 ? tema.clave : undefined} data-fondo={fondo.src ? '' : undefined}>
      {fondo.src && <FondoTienda src={fondo.src} modo={p.apariencia?.fondoModo ?? 'cubrir'} onError={fondo.alFallar} />}
      <TiendaPortada nombre={nombre} portadaUrl={empresa?.ogImagenUrl} bannerPrincipal={marca.bannerPrincipal} />
      <TiendaEncabezadoNegocio empresa={empresa} nombre={nombre} suave={marca.suave} />
      {p.historias}

      <div className="mx-auto grid max-w-[1232px] grid-cols-1 px-4 lg:grid-cols-[320px_minmax(0,1fr)] lg:grid-rows-[auto_1fr] lg:gap-x-10 lg:pb-14 lg:pt-8">
        {sobreNosotros && (
          <section className="hc-reveal flex flex-col gap-2 pb-[6px] pt-[18px] lg:col-start-1 lg:row-start-1 lg:gap-5 lg:pb-0 lg:pt-0">
            <h2 className={TITULO_SECCION}>{t('tienda.sobreNosotros')}</h2>
            <p className="text-sm leading-[21px] text-hc-n-600 wrap-anywhere">{sobreNosotros}</p>
          </section>
        )}

        <section className="flex flex-col gap-3 pb-[6px] pt-5 lg:col-start-2 lg:row-span-2 lg:row-start-1 lg:gap-4 lg:pb-0 lg:pt-0">
          <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
            <div className="flex items-center justify-between gap-3 lg:justify-start lg:gap-4">
              <h2 className="font-display text-[17px] font-bold leading-[normal] text-hc-n-900 lg:text-[22px] lg:leading-7">{catalogoNuevo ? t('tienda.productos') : <TextoConCifra texto={t('tienda.productosTotal', { total: p.totalProductos })} valor={p.totalProductos} />}</h2>
              {p.verPedido}
            </div>
            {!catalogoNuevo && !loadError && (
              <BuscadorTienda nombre={nombre} busqueda={p.busqueda} onBusqueda={p.onBusqueda} onBuscar={p.onBuscar} />
            )}
          </div>

          {!catalogoNuevo && !loadError && (
            <FiltrosCategoria categorias={p.categorias} catActiva={p.catActiva} onFiltrar={p.onFiltrar} suave={marca.suave} />
          )}

          {loading && <EsqueletoCatalogo />}
          {!loading && loadError && <TiendaCatalogoError onRetry={p.onReintentar} />}
          {catalogoNuevo && <TiendaCatalogoNuevo nombre={nombre} />}
          {p.busquedaVacia && <TiendaCatalogoBusquedaVacia onLimpiar={p.onLimpiar} />}
          {!loading && !loadError && productos.length > 0 && (
            <div className="grid grid-cols-[repeat(2,minmax(0,167px))] justify-between gap-y-4 sm:grid-cols-[repeat(auto-fill,167px)] sm:justify-start sm:gap-x-4 sm:gap-y-5">
              {productos.map((producto) => (
                <TiendaProductoCard
                  key={producto.id}
                  slug={slug}
                  producto={producto}
                  vendedor={nombre}
                  agregado={!!p.agregados[String(producto.id)]}
                  onAgregar={p.onAgregar}
                />
              ))}
            </div>
          )}

          {!catalogoNuevo && !loadError && (
            <PaginacionTienda page={p.page} totalPages={p.totalPages} onCargar={p.onCargar} />
          )}
        </section>

        <section className="hc-reveal flex flex-col gap-3 pb-7 pt-[22px] lg:col-start-1 lg:row-start-2 lg:gap-5 lg:self-start lg:pb-0 lg:pt-5">
          <h2 className={TITULO_SECCION}>{t('tienda.comoComprarle')}</h2>
          <TiendaComoComprarle empresa={empresa} />
        </section>
      </div>
    </div>
  )
}

export function BuscadorTienda({
  nombre, busqueda, onBusqueda, onBuscar,
}: {
  nombre: string
  busqueda: string
  onBusqueda: (v: string) => void
  onBuscar: (e: FormEvent) => void
}) {
  const { t } = useTranslation()
  return (
    <form
      onSubmit={onBuscar}
      role="search"
      className="flex items-center gap-2 rounded-[12px] border border-[var(--t-border)] bg-[var(--t-surface)] px-3 py-[11px] lg:h-11 lg:w-[320px] lg:px-[14px]"
    >
      <IconoFigma src={ICONOS_TIENDA.buscar} size={17} className="text-hc-n-500" />
      <input
        type="search"
        value={busqueda}
        onChange={(e) => onBusqueda(e.target.value)}
        placeholder={t('tienda.buscarEn', { nombre })}
        aria-label={t('tienda.buscarEn', { nombre })}
        enterKeyHint="search"
        className="hc-input-libre h-4 min-w-0 flex-1 bg-transparent p-0 text-sm leading-4 text-hc-n-900 outline-none placeholder:text-hc-n-500"
      />
    </form>
  )
}

export function FiltrosCategoria({
  categorias, catActiva, onFiltrar, suave = false,
}: {
  categorias: readonly CategoriaTienda[]
  catActiva: Id | null
  onFiltrar: (id: Id | null) => void
  suave?: boolean
}) {
  const { t } = useTranslation()
  if (categorias.length === 0) return null
  return (
    <div className="-mx-4 flex gap-2 overflow-x-auto px-4 scrollbar-none lg:mx-0 lg:px-0">
      <ChipCategoria suave={suave} activa={catActiva === null} onClick={() => onFiltrar(null)}>{t('tienda.todo')}</ChipCategoria>
      {categorias.map((c) => (
        <ChipCategoria key={c.id} suave={suave} activa={catActiva === c.id} onClick={() => onFiltrar(c.id)}>
          {c.nombreCategoria}
        </ChipCategoria>
      ))}
    </div>
  )
}

function ChipCategoria({ activa, suave, onClick, children }: { activa: boolean; suave: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={activa}
      className={`min-h-11 shrink-0 whitespace-nowrap rounded-full border px-[14px] py-2 text-[13px] font-medium leading-[normal] lg:min-h-0 ${
        activa ? '' : `${suave ? 'border-[color-mix(in_srgb,var(--t-secondary)_35%,var(--t-border))]' : 'border-[var(--t-border)]'} bg-[var(--t-surface)] text-hc-n-900`
      }`}
      style={activa ? { backgroundColor: 'var(--t-accent)', borderColor: 'var(--t-accent)', color: 'var(--t-accent-texto)' } : undefined}
    >
      {children}
    </button>
  )
}

export function PaginacionTienda({
  page, totalPages, onCargar,
}: {
  page: number
  totalPages: number
  onCargar: (p: number) => void
}) {
  const { t } = useTranslation()
  if (totalPages <= 1) return null
  return (
    <div className="flex justify-center gap-2 pt-4">
      <button
        type="button"
        disabled={page === 0}
        onClick={() => onCargar(page - 1)}
        className="min-h-11 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-[10px] text-[13px] font-semibold text-hc-n-900 disabled:opacity-40"
      >
        {t('common.previous')}
      </button>
      <span className="px-4 py-2 text-sm text-[var(--t-muted)]">
        {page + 1} / {totalPages}
      </span>
      <button
        type="button"
        disabled={page + 1 >= totalPages}
        onClick={() => onCargar(page + 1)}
        className="min-h-11 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-[10px] text-[13px] font-semibold text-hc-n-900 disabled:opacity-40"
      >
        {t('common.next')}
      </button>
    </div>
  )
}
