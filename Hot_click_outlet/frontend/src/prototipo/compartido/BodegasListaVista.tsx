import type { ReactNode } from 'react'
import { usePuede } from '@/utils/capacidades'
import PinBodegaLista from './PinBodegaLista'
import EnvioPropioBodegaLista from './EnvioPropioBodegaLista'
import { Boton } from './ui'
import { ListaStagger, ItemListaStagger } from './motion/ListaStagger'
import EstadoVacioConversacional from './motion/EstadoVacioConversacional'
import ListadoFeedback from './ListadoFeedback'
import { avisoTopeBodegas } from './nuevaBodegaHelpers'
import { useTenantPlanListo } from '@/app/useTenantPlanListo'
import useTenantStore from '@/store/tenantStore'

export type BodegaListaItem = {
  id: string
  nombre: string
  ubicacion: string
  productos: number
  principal: boolean
  latitud?: number | null
  longitud?: number | null
  envioPropio?: boolean
  envioPropioTarifa?: number
}

export type BodegasListaVariante = 'emp' | 'seller'

type Props = Readonly<{
  bodegas: BodegaListaItem[]
  cargando: boolean
  error: string | null
  rutaNueva: string
  variante?: BodegasListaVariante
  /** CTA alternativa (p. ej. EnlacePrimario Emp). Por defecto Boton compartido. */
  ctaNueva?: ReactNode
}>

/**
 * Cuerpo compartido Mis Bodegas (sin chrome de página).
 */
export default function BodegasListaVista({
  bodegas,
  cargando,
  error,
  rutaNueva,
  variante = 'seller',
  ctaNueva,
}: Props) {
  const puedeEditar = usePuede('editar')
  useTenantPlanListo()
  const loaded = useTenantStore((s) => s.loaded)
  const loadError = useTenantStore((s) => s.loadError)
  const planNombre = useTenantStore((s) => s.planNombre)
  const maxBodegas = useTenantStore((s) => s.maxBodegas)
  const aviso = avisoTopeBodegas({ loaded, loadError, planNombre, maxBodegas }, bodegas.length)
  const ctaSegunTope = aviso ? (
    <div>
      <Boton disabled>+ Nueva bodega</Boton>
      <p className="mt-2 text-[13px] text-hc-muted" role="status">{aviso}</p>
    </div>
  ) : (
    ctaNueva ?? <Boton to={rutaNueva}>+ Nueva bodega</Boton>
  )
  const cta = puedeEditar ? ctaSegunTope : null
  const emp = variante === 'emp'

  return (
    <ListadoFeedback
      cargando={cargando}
      error={error}
      cantidad={bodegas.length}
      skeletonLabel="Cargando bodegas"
      className={emp ? 'space-y-3' : 'mt-4 space-y-3'}
      empty={(
        <EstadoVacioConversacional
          titulo="Todavía no tenés bodegas"
          mensaje="Creá la primera para saber dónde guardás tu inventario."
          accion={cta}
        />
      )}
    >
      {!emp ? cta : null}
      <ListaStagger className={emp ? 'flex flex-col gap-4' : 'mt-5 space-y-3'}>
        {bodegas.map((item) => (
          <ItemListaStagger key={item.id}>
            {emp ? <TarjetaEmp bodega={item} /> : <TarjetaSeller bodega={item} />}
          </ItemListaStagger>
        ))}
      </ListaStagger>
      {emp ? cta : null}
    </ListadoFeedback>
  )
}

function TarjetaEmp({ bodega }: { bodega: BodegaListaItem }) {
  return (
    <div className="rounded-xl border border-hc-border bg-hc-surface p-4 md:p-6">
      <div className="flex flex-col gap-1">
        <p className="text-[15px] font-semibold text-hc-text">{bodega.nombre}</p>
        <p className="text-[13px] text-hc-muted">{detalleEmp(bodega)}</p>
        <PinBodegaLista bodega={bodega} />
        <div className="mt-3"><EnvioPropioBodegaLista bodegaId={bodega.id} envioPropio={bodega.envioPropio} tarifa={bodega.envioPropioTarifa} /></div>
      </div>
    </div>
  )
}

function TarjetaSeller({ bodega }: { bodega: BodegaListaItem }) {
  return (
    <div className="rounded-xl bg-hc-surface-2 p-3.5">
    <div className="flex items-start gap-3">
      <span className="flex size-11 items-center justify-center rounded-full bg-hc-surface text-sm font-bold">
        {bodega.nombre.slice(0, 1)}
      </span>
      <div className="flex-1">
        <p className="text-sm font-medium">{bodega.nombre}</p>
        <p className="text-xs text-hc-muted">{bodega.ubicacion || 'Sin ubicación'}</p>
      </div>
      {bodega.principal ? (
        <span
          className="rounded-full px-2.5 py-1 text-[10px]"
          style={{ background: 'var(--hc-info-bg)', color: 'var(--hc-info)' }}
        >
          Principal
        </span>
      ) : null}
    </div>
      {/* En celular el mapa y el envío usan todo el ancho; desde md siguen alineados con el nombre. */}
      <div className="md:pl-14">
        <PinBodegaLista bodega={bodega} />
        <div className="mt-3"><EnvioPropioBodegaLista bodegaId={bodega.id} envioPropio={bodega.envioPropio} tarifa={bodega.envioPropioTarifa} /></div>
      </div>
    </div>
  )
}

function detalleEmp(bodega: BodegaListaItem): string {
  const base = `${bodega.ubicacion} · ${bodega.productos} productos`
  return bodega.principal ? `${base} · Principal` : base
}
