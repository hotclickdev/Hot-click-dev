import { useEffect, useState, type ReactNode } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Boton } from './ui'
import { NOTA_UNA_VEZ_POR_NEGOCIO } from '@/config/planesPrecios'
import { useDiasPrimerMes } from '@/pages/planes/useOfertaPrimerMes'
import { billingService } from '@/services/billingService'
import { emprendeCupoService, type CupoEmprende } from '@/services/emprendeCupoService'
import useTenantStore from '@/store/tenantStore'
import PagoPlanEmbed from '@/features/billing/PagoPlanEmbed'
import { EstadoActivacionPago, MontoPlanPago } from '@/features/billing/AvisoPagoPlan'
import { montoCobroVisible } from '@/features/billing/montoPlan'
import { useCambiarPlan } from '@/features/billing/useCambiarPlan'
import SolicitudCambioPlanForm from '@/features/billing/SolicitudCambioPlanForm'
import FormularioPorPasos, { ProgresoPasos } from './FormularioPorPasos'
import {
  mapApiPlanToUi,
  mostrarTrialEmprendedor,
  textoTrialEmprendedor,
  type PlanApiTuPlan,
  PASOS_CAMBIAR_PLAN,
  TOTAL_PASOS_PLAN,
  validarPasoElegirPlan,
  type PlanUi,
} from './planesPageHelpers'
import { ItemListaStagger, ListaStagger } from './motion/ListaStagger'
import useAuthStore from '@/store/authStore'
import EmprendimientoPasoVerificar from '@/pages/auth/emprendimiento/EmprendimientoPasoVerificar'
import TarjetaTrialCard from '@/features/billing/TarjetaTrialCard'
import { useVerificarCorreoOtp } from '@/hooks/useVerificarCorreoOtp'
import { requiereVerificarCorreo } from './planesPageHelpers'

export type CompararPlanesVariante = 'emp' | 'seller'

type Props = Readonly<{
  planActualApi: string
  rutaExito: string
  /** Shell de página (cabecera + EntradaPagina + main). */
  renderShell: (args: { children: ReactNode; error: string | null }) => ReactNode
  variante?: CompararPlanesVariante
}>

/**
 * Wizard comparar / cambiar plan — lógica única Emp + Seller.
 */
export default function CompararPlanesVista({
  planActualApi,
  rutaExito,
  renderShell,
  variante = 'seller',
}: Props) {
  const [planes, setPlanes] = useState<PlanUi[]>([])
  const [cargando, setCargando] = useState(true)
  const [paso, setPaso] = useState(0)
  const [planElegido, setPlanElegido] = useState<PlanUi | null>(null)
  const [cupo, setCupo] = useState<CupoEmprende | null>(null)
  const estadoPlan = useTenantStore((s) => s.estadoPlan)
  const [params] = useSearchParams()
  const correoVerificado = useAuthStore((s) => s.correoVerificado)
  const userEmail = useAuthStore((s) => s.userEmail)
  const otp = useVerificarCorreoOtp(userEmail ?? '')
  const planPedido = (params.get('plan') ?? '').toUpperCase()
  const {
    loadingPlan,
    error,
    setError,
    pagoPendiente,
    seleccionarPlan,
    cancelarPago, confirmarPagoEmbed, activacion,
    solicitud, cerrarSolicitud,
  } = useCambiarPlan({ rutaExito, planActual: planActualApi })

  useEffect(() => {
    billingService.getPlanes()
      .then(({ data }) => {
        const lista = Array.isArray(data)
          ? data as PlanApiTuPlan[]
          : []
        setPlanes(lista.map(mapApiPlanToUi))
      })
      .catch(() => setError('No se pudieron cargar los planes'))
      .finally(() => setCargando(false))
  }, [setError])

  // Cupos del trial de Emprendedor; si falla no se muestra la línea (no se inventan cifras).
  useEffect(() => {
    let vivo = true
    emprendeCupoService.get()
      .then(({ data }) => { if (vivo) setCupo(data) })
      .catch(() => { /* sin cupos: la tarjeta no menciona el trial */ })
    return () => { vivo = false }
  }, [])

  useEffect(() => {
    if (pagoPendiente) setPaso(2)
  }, [pagoPendiente])

  useEffect(() => {
    const pedido = planes.find((plan) => plan.nombreApi.toUpperCase() === planPedido)
    if (!pedido || pedido.nombreApi.toUpperCase() === planActualApi.toUpperCase()) return
    setPlanElegido(pedido)
    setPaso(1)
  }, [planPedido, planes, planActualApi])

  const idPaso = PASOS_CAMBIAR_PLAN[paso]?.id
  const confirmando = loadingPlan !== null
  const emp = variante === 'emp'
  const trialEmprendedor = mostrarTrialEmprendedor(planActualApi, estadoPlan) ? textoTrialEmprendedor(cupo) : null

  function validarPaso(indice: number): string | null {
    if (PASOS_CAMBIAR_PLAN[indice]?.id !== 'elegir') return null
    return validarPasoElegirPlan(planElegido, planActualApi)
  }

  async function confirmarCambio() {
    if (!planElegido) return
    await seleccionarPlan(planElegido.id, planElegido.nombreApi)
  }

  function volverDesdePago() {
    cancelarPago()
    setPaso(1)
  }

  // NP-3: un plan de pago exige correo verificado; mismo paso de código + «Reenviar» que el registro.
  if (paso === 1 && requiereVerificarCorreo(planElegido, correoVerificado || otp.verificado)) {
    return renderShell({
      error,
      children: (
        <EmprendimientoPasoVerificar
          correoReg={userEmail ?? ''}
          otpFalló={otp.otpFalló}
          codigoVerif={otp.codigoVerif}
          error={otp.error}
          loading={otp.loading}
          reenvioLoad={otp.reenvioLoad}
          setCodigoVerif={otp.setCodigoVerif}
          onSubmit={otp.verificar}
          onReenviar={otp.reenviar}
        />
      ),
    })
  }

  if (paso === 2 && pagoPendiente) {
    return renderShell({
      error,
      children: (
        <>
          <ProgresoPasos indice={2} total={TOTAL_PASOS_PLAN} titulo="Pago" />
          <div className="space-y-3 rounded-xl border border-hc-border p-4">
            <p className="text-sm font-semibold">
              Pagar {pagoPendiente.planNombre ?? planElegido?.nombre}
            </p>
            <MontoPlanPago monto={montoCobroVisible(pagoPendiente)} />
            <EstadoActivacionPago estado={activacion} />
            <PagoPlanEmbed pago={pagoPendiente} onPagado={() => { void confirmarPagoEmbed() }} />
          </div>
          {emp ? (
            <button
              type="button"
              onClick={volverDesdePago}
              className="flex min-h-11 w-full items-center justify-center rounded-[14px] border border-hc-border py-3.5 text-[13px] font-medium text-hc-text"
            >
              Atrás
            </button>
          ) : (
            <Boton variante="contorno" onClick={volverDesdePago}>Atrás</Boton>
          )}
        </>
      ),
    })
  }

  return renderShell({
    error,
    children: (
      <>
        {solicitud ? (
          <SolicitudCambioPlanForm
            planId={solicitud.planId}
            planNombre={planElegido?.nombre ?? solicitud.planNombre}
            planActual={planActualApi}
            onCerrar={() => { cerrarSolicitud(); setError(null) }}
          />
        ) : null}
        {/* Trial Emprendedor: días que quedan + «Agregar tarjeta» (solo se pinta en TRIAL / PENDIENTE_CUPO del propietario). */}
        <TarjetaTrialCard />
        {cargando ? (
          <p className="text-sm text-hc-muted">Cargando planes…</p>
        ) : (
          <FormularioPorPasos
            pasos={PASOS_CAMBIAR_PLAN}
            pasoActual={paso}
            onPasoChange={setPaso}
            validarPaso={validarPaso}
            onFinalizar={confirmarCambio}
            etiquetaFinal="Confirmar cambio"
            enviando={confirmando}
            totalProgreso={TOTAL_PASOS_PLAN}
          >
            {idPaso === 'elegir' ? (
              <ListaStagger
                className={
                  emp
                    ? 'flex flex-col gap-4 md:flex-row md:items-stretch md:gap-5'
                    : 'flex flex-col gap-4'
                }
              >
                {planes.map((plan) => (
                  <ItemListaStagger key={String(plan.id)} className={emp ? 'flex-1' : undefined}>
                    <TarjetaPlan
                      plan={plan}
                      actual={plan.nombreApi === planActualApi}
                      seleccionado={planElegido?.id === plan.id}
                      onSelect={() => setPlanElegido(plan)}
                      emp={emp}
                      trialTexto={plan.nombreApi === 'EMPRENDEDOR' ? trialEmprendedor : null}
                    />
                  </ItemListaStagger>
                ))}
              </ListaStagger>
            ) : null}
            {idPaso === 'confirmar' && planElegido ? (
              <ResumenPlan plan={planElegido} />
            ) : null}
          </FormularioPorPasos>
        )}
      </>
    ),
  })
}

/** «Primer mes gratis, luego …» + «Una vez por negocio.» si el backend ofrece días gratis para el plan. */
function PruebaGratisPlan({ plan }: { plan: PlanUi }) {
  const visibles = useDiasPrimerMes()
  // Con sesión, solo si el backend confirma que este negocio aún tiene su mes gratis.
  if (!plan.pruebaGratis || visibles(1) === 0) return null
  return (
    <div className="text-xs text-hc-muted">
      <p className="font-semibold text-hc-success">{plan.pruebaGratis}</p>
      <p>{NOTA_UNA_VEZ_POR_NEGOCIO}</p>
    </div>
  )
}

/** Trial de Emprendedor («2 meses gratis para los primeros 70»): solo en esa tarjeta y solo con cifras del servidor. */
function TrialEmprendedorPlan({ texto }: { texto: string | null }) {
  if (!texto) return null
  return <p className="text-xs font-semibold text-hc-success" data-testid="plan-trial-emprendedor">{texto}</p>
}

/** Lo que el plan no trae, aparte de los beneficios: sin la marca de incluido y con aviso para lectores de pantalla. */
function ItemsNoIncluye({ items, claseItem }: { items: readonly string[]; claseItem: string }) {
  return items.map((b) => (
    <li key={b} className={claseItem}>
      <span aria-hidden>–</span> <span className="sr-only">No incluye: </span>{b}
    </li>
  ))
}

function ResumenPlan({ plan }: { plan: PlanUi }) {
  return (
    <div className="space-y-4 rounded-xl border border-hc-border bg-hc-surface p-5">
      <div>
        <p className="font-display text-lg font-bold">{plan.nombre}</p>
        <p className="font-display text-[22px] font-bold text-hc-primary">{plan.precio}</p>
        <PruebaGratisPlan plan={plan} />
        {plan.rotuloPrecio ? <p className="text-xs text-hc-muted">{plan.rotuloPrecio}</p> : null}
      </div>
      <ul className="flex flex-col gap-2">
        {plan.beneficios.map((b) => (
          <li key={b} className="text-[13px] text-hc-muted">✓ {b}</li>
        ))}
        <ItemsNoIncluye items={plan.noIncluye} claseItem="text-[13px] text-hc-muted opacity-80" />
      </ul>
      <p className="text-xs text-hc-muted">
        Al confirmar, aplicamos el cambio de plan. Si el plan es de pago, completás el cobro en el siguiente paso.
      </p>
    </div>
  )
}

function TarjetaPlan({
  plan,
  actual,
  seleccionado,
  onSelect,
  emp,
  trialTexto,
}: {
  plan: PlanUi
  actual: boolean
  seleccionado: boolean
  onSelect: () => void
  emp: boolean
  trialTexto: string | null
}) {
  if (emp) {
    const borde = actual || seleccionado
      ? 'border-2 border-hc-primary bg-hc-surface'
      : 'border border-hc-border bg-hc-surface'
    return (
      <article className={`flex flex-1 flex-col gap-3 rounded-xl p-5 md:px-5 md:py-6 ${borde}`}>
        <p className="font-display text-base font-bold md:text-lg">{plan.nombre}</p>
        <p className="font-display text-lg font-bold text-hc-primary md:text-[22px]">{plan.precio}</p>
        <PruebaGratisPlan plan={plan} />
        <TrialEmprendedorPlan texto={trialTexto} />
        {plan.rotuloPrecio ? <p className="-mt-2 text-[11px] text-hc-muted">{plan.rotuloPrecio}</p> : null}
        <ul className="flex flex-col gap-2">
          {plan.beneficios.map((b) => (
            <li key={b} className="text-[11px] text-hc-muted md:text-[13px]">✓ {b}</li>
          ))}
          <ItemsNoIncluye items={plan.noIncluye} claseItem="text-[11px] text-hc-muted opacity-80 md:text-[13px]" />
        </ul>
        <div className="mt-auto pt-2">
          {actual ? (
            <span className="flex min-h-11 w-full items-center justify-center rounded-[10px] border border-hc-border text-[15px] font-bold text-hc-text">
              TU PLAN ACTUAL
            </span>
          ) : (
            <button
              type="button"
              onClick={onSelect}
              className={`flex min-h-11 w-full items-center justify-center rounded-[10px] text-[15px] font-bold ${
                seleccionado
                  ? 'border-2 border-hc-primary bg-[var(--hc-danger-bg)] text-hc-primary'
                  : 'bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-white'
              }`}
            >
              {seleccionado ? 'Seleccionado' : plan.cta}
            </button>
          )}
        </div>
      </article>
    )
  }

  const borde = actual || seleccionado
    ? 'border-2 border-hc-primary'
    : 'border border-hc-border'

  return (
    <article className={`rounded-xl p-4 ${borde}`}>
      <div className="mb-3 flex items-start justify-between gap-2">
        <div>
          <p className="font-display text-lg font-bold">{plan.nombre}</p>
          <p className="text-sm text-hc-muted">{plan.precio}</p>
          <PruebaGratisPlan plan={plan} />
          <TrialEmprendedorPlan texto={trialTexto} />
          {plan.rotuloPrecio ? <p className="text-xs text-hc-muted">{plan.rotuloPrecio}</p> : null}
        </div>
        {actual ? (
          <span
            className="rounded-full px-2.5 py-1 text-[10px] font-bold"
            style={{ background: 'var(--hc-info-bg)', color: 'var(--hc-info)' }}
          >
            TU PLAN ACTUAL
          </span>
        ) : null}
      </div>
      <ul className="space-y-2 text-sm">
        {plan.beneficios.map((punto) => (
          <li key={punto} className="flex gap-2">
            <span className="text-hc-success" aria-hidden>✓</span>
            {punto}
          </li>
        ))}
        <ItemsNoIncluye items={plan.noIncluye} claseItem="flex gap-2 text-hc-muted" />
      </ul>
      {!actual ? (
        <div className="mt-4">
          <button
            type="button"
            onClick={onSelect}
            className={`flex min-h-11 w-full items-center justify-center rounded-[10px] text-[15px] font-bold ${
              seleccionado
                ? 'border-2 border-hc-primary bg-[var(--hc-danger-bg)] text-hc-primary'
                : 'bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-white'
            }`}
          >
            {seleccionado ? 'Seleccionado' : plan.cta}
          </button>
        </div>
      ) : null}
    </article>
  )
}
