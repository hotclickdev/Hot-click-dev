import { useEffect } from 'react'
import { Link } from 'react-router-dom'
import useTenantStore from '@/store/tenantStore'
import { vistaContadorProductos, type EstadoContador } from './vistaLimiteProductos'

const PLANES_CON_TOPE = new Set(['EMPRENDEDOR', 'PYME', 'NEGOCIO_PLUS'])

const COLOR_BARRA: Record<EstadoContador, string> = {
  ok: 'var(--hc-success)',
  cerca: 'var(--hc-warning)',
  limite: 'var(--hc-primary)',
  sobre: 'var(--hc-primary)',
  sinLimite: 'var(--hc-success)',
}

type Props = Readonly<{
  /** Ruta de «Tu Plan» del panel donde se muestra; sin ella el aviso no lleva enlace. */
  hrefPlan?: string
}>

/**
 * «3 de 5 productos»: cuánto lleva el negocio contra el tope de su plan. Lee /tenant/info y /tenant/uso (mismo conteo
 * con el que el servidor frena la creación). No se pinta hasta tener los dos datos, para no mostrar un «0 de 5» falso.
 */
export default function ContadorProductosPlan({ hrefPlan }: Props) {
  const planNombre = useTenantStore((s) => s.planNombre)
  const cargado = useTenantStore((s) => s.loaded)
  const errorCarga = useTenantStore((s) => s.loadError)
  const usoCargado = useTenantStore((s) => s.usoCargado)
  const uso = useTenantStore((s) => s.usoProductos)
  const max = useTenantStore((s) => s.maxProductos)

  useEffect(() => {
    const st = useTenantStore.getState()
    if (!st.loaded && !st.loading) void st.loadTenantInfo()
    void st.loadTenantUso()
  }, [])

  if (!cargado || errorCarga || !usoCargado || !PLANES_CON_TOPE.has(planNombre)) return null

  const v = vistaContadorProductos(uso, max)
  const llegoAlTope = v.estado === 'limite' || v.estado === 'sobre'

  return (
    <section
      className="rounded-[14px] border border-hc-border bg-hc-surface p-4"
      aria-label="Productos de tu plan"
      data-testid="contador-productos-plan"
      data-estado={v.estado}
    >
      <p className="text-sm font-semibold text-hc-text">{v.texto}</p>
      {v.porcentaje != null ? (
        <div
          className="mt-2 h-1.5 overflow-hidden rounded-full bg-hc-surface-2"
          role="progressbar"
          aria-label="Productos usados del plan"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={v.porcentaje}
        >
          <div className="h-full rounded-full" style={{ width: `${v.porcentaje}%`, backgroundColor: COLOR_BARRA[v.estado] }} />
        </div>
      ) : null}
      {v.aviso ? (
        <p className="mt-2 text-xs text-hc-muted">
          {v.aviso}
          {llegoAlTope && hrefPlan ? (
            <>
              {' '}
              <Link to={hrefPlan} className="font-semibold text-hc-primary underline">Ver mi plan</Link>
            </>
          ) : null}
        </p>
      ) : null}
    </section>
  )
}
