import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import CampoGuiaCorreos from './CampoGuiaCorreos'
import { crearAccionConDeshacer } from './accionConDeshacer'
import { avanzaSolo, pasoPrincipal, pasoSaltar, registraCobro, type Paso, type PedidoParaPasos } from './entregasPasos'
import { mensajeErrorDespacho } from './estadoPedidoVendedor'
import { ejecutarPaso } from './pedidosVendedorApi'

/** Tiempo para tocar «Deshacer» antes de que el cambio se guarde (y el cliente reciba el correo, si corresponde). */
export const MS_PARA_DESHACER = 5000

type PedidoPaso = PedidoParaPasos & Readonly<{ id: string }>

type Props = Readonly<{
  pedido: PedidoPaso
  /** Se llama cuando el servidor confirmó el paso (la pantalla recarga la lista o vuelve a ella). */
  onHecho: () => void
  /** Enlace a «HotClick lo lleva» con este pedido (solo se muestra si viene). */
  hrefHotclick?: string
}>

/**
 * Un solo botón por pedido (el siguiente paso): al tocarlo aparece «Deshacer» unos segundos y recién después se
 * guarda. Si el negocio se va de la pantalla en ese rato, el paso se cancela: nada se guarda con otra sesión.
 * El paso que registra un cobro en efectivo no usa «Deshacer»: pide confirmar que ya se cobró.
 *
 * Usalo con `key={pedido.id}`: así, al pasar a otro pedido, lo pendiente del anterior también se cancela.
 */
export default function PasoSiguientePedido({ pedido, onHecho, hrefHotclick }: Props) {
  const { t } = useTranslation()
  const [elegido, setElegido] = useState<Paso | null>(null)
  const [guia, setGuia] = useState('')
  const [programado, setProgramado] = useState(false)
  const [confirmandoCobro, setConfirmandoCobro] = useState(false)
  const [guardando, setGuardando] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [accion] = useState(crearAccionConDeshacer)
  const onHechoRef = useRef(onHecho)
  useEffect(() => {
    onHechoRef.current = onHecho
  }, [onHecho])

  useEffect(() => () => accion.cancelar(), [accion])

  const principal = pasoPrincipal(pedido)
  const saltar = pasoSaltar(pedido)
  const activo = elegido ?? principal
  const solo = avanzaSolo(pedido)

  async function guardar(paso: Paso) {
    setProgramado(false)
    setConfirmandoCobro(false)
    setGuardando(true)
    setError(null)
    try {
      await ejecutarPaso(paso.accion, pedido, guia.trim() || null)
      onHechoRef.current()
    } catch (err: unknown) {
      console.error('[PasoSiguientePedido]', err)
      setError(mensajeErrorDespacho(err, t('entregas.estado.error')))
    } finally {
      setGuardando(false)
    }
  }

  function tocar(paso: Paso) {
    if (registraCobro(pedido, paso)) {
      setError(null)
      setConfirmandoCobro(true)
      return
    }
    if (!accion.programar(() => guardar(paso), MS_PARA_DESHACER)) return
    setError(null)
    setProgramado(true)
  }

  function deshacer() {
    accion.cancelar()
    setProgramado(false)
  }

  if (!activo && !solo && !hrefHotclick) return null

  return (
    <div className="flex flex-col gap-2" data-mm="entregas-paso">
      {activo?.guia && !programado ? (
        <div className="flex flex-col gap-2">
          <CampoGuiaCorreos guia={guia} onGuia={setGuia} id={`guia-correos-${pedido.id}`} />
        </div>
      ) : null}
      {solo ? <p className="text-xs text-hc-muted">{t('entregas.estado.correosAuto')}</p> : null}
      {error ? <p role="alert" className="text-sm text-hc-danger">{error}</p> : null}
      {programado ? (
        <div role="status" className="flex min-h-11 items-center justify-between gap-3 rounded-[14px] border border-hc-border bg-hc-surface-2 px-4 py-2">
          <span className="text-sm text-hc-text">{t('entregas.estado.porGuardar')}</span>
          <button
            type="button"
            onClick={deshacer}
            className="min-h-11 rounded-full px-3 text-sm font-bold text-hc-primary-text underline"
          >
            {t('entregas.estado.deshacer')}
          </button>
        </div>
      ) : activo && confirmandoCobro ? (
        <fieldset className="flex flex-col gap-2 rounded-[14px] border border-hc-border bg-hc-surface-2 px-4 py-3">
          <legend className="sr-only">{t('entregas.estado.confirmarCobro')}</legend>
          <p role="status" className="text-sm font-semibold text-hc-text">{t('entregas.estado.confirmarCobro')}</p>
          <button
            type="button"
            onClick={() => accion.ejecutar(() => guardar(activo))}
            className="flex min-h-11 w-full items-center justify-center rounded-[14px] bg-hc-primary-boton px-4 py-3 text-sm font-bold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
          >
            {t('entregas.estado.confirmarCobroSi')}
          </button>
          <button
            type="button"
            onClick={() => setConfirmandoCobro(false)}
            className="min-h-11 text-sm font-medium text-hc-muted underline"
          >
            {t('entregas.estado.confirmarCobroNo')}
          </button>
        </fieldset>
      ) : activo ? (
        <button
          type="button"
          disabled={guardando}
          onClick={() => tocar(activo)}
          className="flex min-h-11 w-full items-center justify-center rounded-[14px] bg-hc-primary-boton px-4 py-3 text-sm font-bold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:pointer-events-none disabled:bg-hc-primary-boton-inactivo"
        >
          {guardando ? t('entregas.estado.guardando') : error ? t('entregas.estado.reintentar') : t(activo.texto)}
        </button>
      ) : null}
      {!programado && !guardando ? (
        <div className="flex flex-wrap items-center gap-x-3">
          {saltar && !elegido ? (
            <button
              type="button"
              onClick={() => (saltar.guia ? setElegido(saltar) : tocar(saltar))}
              className="min-h-11 text-xs font-medium text-hc-muted underline"
            >
              {t('entregas.accion.saltar', { accion: t(saltar.texto) })}
            </button>
          ) : null}
          {hrefHotclick ? (
            <Link to={hrefHotclick} className="inline-flex min-h-11 items-center text-xs font-medium text-hc-muted underline">
              {t('entregas.accion.hotclick')}
            </Link>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}
