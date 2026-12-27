import { useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { ChevronLeftIcon } from '@heroicons/react/24/outline'
import CompararPlanesVista, { type CompararPlanesVariante } from '@/prototipo/compartido/CompararPlanesVista'
import FacturaHotclickPanel from '@/prototipo/compartido/FacturaHotclickPanel'
import FacturaPedidosPanel from '@/prototipo/compartido/FacturaPedidosPanel'
import MetodosCobroPanel from '@/prototipo/compartido/MetodosCobroPanel'
import EntradaPagina from '@/prototipo/compartido/motion/EntradaPagina'
import { usePuede } from '@/utils/capacidades'
import { pestanaInicial, pestanasDisponibles, type PestanaCuenta } from './cuentaPlanPestanas'

type Props = Readonly<{
  /** Pantalla a la que vuelve la flecha del móvil (Opciones). */
  volverA: string
  /** «Agregar método de cobro» (flujo de varios pasos, sigue siendo su propia pantalla). */
  agregarCobroTo: string
  /** Pantalla de «Plan actualizado» tras cambiar de plan. */
  rutaExitoPlan: string
  /** Plan vigente tal como lo nombra la API (`EMPRENDEDOR`, `PYME`, `NEGOCIO_PLUS`). */
  planActualApi: string
  variante: CompararPlanesVariante
}>

/**
 * Pantalla «Mi dinero y plan»: junta lo que antes eran «Mi dinero» (cobros y facturas) y «Tu plan». Cada dato vive en
 * una sola pestaña. Vive en `/dinero-y-plan` de cada panel; `?tab=` elige la pestaña. Las pestañas siguen las mismas
 * capacidades de antes (`dinero` para cobros y facturas, `plan` para el plan); no se agregó ningún permiso.
 * El Plan queda montado tras abrirlo una vez para no perder el paso del asistente al cambiar de pestaña.
 */
export default function CuentaPlanPage({ volverA, agregarCobroTo, rutaExitoPlan, planActualApi, variante }: Props) {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const puedeDinero = usePuede('dinero')
  const puedePlan = usePuede('plan')
  const refs = useRef<Partial<Record<PestanaCuenta, HTMLButtonElement | null>>>({})
  const disponibles = pestanasDisponibles({ dinero: puedeDinero, plan: puedePlan })
  const activa = pestanaInicial(params.get('tab'), disponibles)
  const [planAbierto, setPlanAbierto] = useState(activa === 'plan')

  function elegir(p: PestanaCuenta) {
    if (p === 'plan') setPlanAbierto(true)
    setParams({ tab: p }, { replace: true })
    refs.current[p]?.focus()
  }

  function alTeclear(e: KeyboardEvent<HTMLButtonElement>, i: number) {
    const paso = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    const destino = e.key === 'Home' ? 0 : e.key === 'End' ? disponibles.length - 1 : i + paso
    if (destino === i && e.key !== 'Home' && e.key !== 'End') return
    const siguiente = disponibles[(destino + disponibles.length) % disponibles.length]
    if (!siguiente) return
    e.preventDefault()
    elegir(siguiente)
  }

  const verPlan = disponibles.includes('plan') && (planAbierto || activa === 'plan')
  const anchoPanel = 'mt-6 md:max-w-[760px]'

  return (
    <main className="px-5 pb-8 pt-8 md:px-12 md:pt-12">
      <EntradaPagina>
        <div className="md:max-w-[1120px] xl:max-w-[1360px]">
          <div className="flex items-center gap-1">
            <Link to={volverA} aria-label={t('cuentaPlan.volver')} className="-ml-3 flex size-11 shrink-0 items-center justify-center text-hc-text md:hidden">
              <ChevronLeftIcon className="size-5" aria-hidden />
            </Link>
            <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('cuentaPlan.titulo')}</h1>
          </div>
          <p className="mt-0.5 text-sm text-hc-muted">{t('cuentaPlan.subtitulo')}</p>

          {disponibles.length > 1 && (
            <div role="tablist" aria-label={t('cuentaPlan.pestanas.etiqueta')} className="mt-5 flex gap-1 overflow-x-auto border-b border-hc-border">
              {disponibles.map((p, i) => (
                <button
                  key={p}
                  ref={(el) => { refs.current[p] = el }}
                  type="button"
                  role="tab"
                  id={`cuenta-tab-${p}`}
                  aria-selected={p === activa}
                  aria-controls={`cuenta-panel-${p}`}
                  tabIndex={p === activa ? 0 : -1}
                  onClick={() => elegir(p)}
                  onKeyDown={(e) => alTeclear(e, i)}
                  className={`min-h-11 shrink-0 border-b-2 px-4 text-sm font-semibold ${p === activa ? 'border-hc-accent text-hc-text' : 'border-transparent text-hc-muted hover:text-hc-text'}`}
                >
                  {t(`cuentaPlan.pestanas.${p}`)}
                </button>
              ))}
            </div>
          )}

          {disponibles.includes('cobro') && (
            <div role="tabpanel" id="cuenta-panel-cobro" aria-labelledby="cuenta-tab-cobro" hidden={activa !== 'cobro'} className={anchoPanel}>
              {activa === 'cobro' && <MetodosCobroPanel agregarTo={agregarCobroTo} />}
            </div>
          )}
          {disponibles.includes('factura') && (
            <div role="tabpanel" id="cuenta-panel-factura" aria-labelledby="cuenta-tab-factura" hidden={activa !== 'factura'} className={anchoPanel}>
              {activa === 'factura' && <FacturaHotclickPanel />}
            </div>
          )}
          {disponibles.includes('pedidos') && (
            <div role="tabpanel" id="cuenta-panel-pedidos" aria-labelledby="cuenta-tab-pedidos" hidden={activa !== 'pedidos'} className={anchoPanel}>
              {activa === 'pedidos' && <FacturaPedidosPanel />}
            </div>
          )}
          {disponibles.includes('plan') && (
            <div role="tabpanel" id="cuenta-panel-plan" aria-labelledby="cuenta-tab-plan" hidden={activa !== 'plan'} className="mt-6">
              {verPlan && (
                <CompararPlanesVista
                  planActualApi={planActualApi}
                  rutaExito={rutaExitoPlan}
                  variante={variante}
                  renderShell={({ children, error }) => (
                    <>
                      {error ? <p role="alert" className="mb-4 text-sm text-red-500">{error}</p> : null}
                      {children}
                    </>
                  )}
                />
              )}
            </div>
          )}
        </div>
      </EntradaPagina>
    </main>
  )
}
