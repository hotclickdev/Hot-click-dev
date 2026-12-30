import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import useAuthStore from '@/store/authStore'
import { BotonPago, MarcoPago } from '@/pages/pago/PiezasPago'
import { formatPrice } from '@/utils/format'
import { formatTelefonoCR } from '@/utils/telefono'
import { ICONOS_CHECKOUT } from './iconosCheckout'
import { copiarNumeroSinpe, destinoSinpeVisible } from './checkoutHelpers'
import { paymentService } from '@/services/paymentService'
import {
  INTERVALO_ESTADO_SINPE_MS, esEstadoFinal, estadoSinpeDesde, horaPlazo, minutosRestantes, plazoSinpeMs,
  type EstadoSinpe,
} from './sinpeEspera'

type PagoDataSinpe = {
  numeroPedido?: string
  proveedor?: string
  /** Monto exacto del cobro creado por el servidor. */
  total?: number
  /** Destino SINPE de ONVO desde la config del servidor. */
  sinpeDestino?: string | null
  /** Plazo interno para transferir (LocalDateTime de Costa Rica, sin zona). */
  plazoInterno?: string | null
}

type CheckoutSinpePendingProps = {
  pagoData: PagoDataSinpe | null
  totalFinal: number
  sinpeNombre: string
  sinpeCedula: string
  sinpeTelefono: string
  onSinpeWhatsApp: () => void
  rutaPedidos?: string
}

function FilaDato({ etiqueta, valor, mono = false }: { etiqueta: string; valor: string; mono?: boolean }) {
  return (
    <div className="flex items-start justify-between gap-3 text-[13px] leading-[normal]">
      <span className="text-hc-n-600">{etiqueta}</span>
      <span className={`text-right font-semibold text-hc-n-900 ${mono ? 'font-mono' : ''}`}>{valor}</span>
    </div>
  )
}

/**
 * Refresca solo el estado del pago SINPE (GET /payments/status; invitados usan el cancelToken guardado).
 * Se detiene al quedar pagado o cerrado. Un error de red no corta el sondeo.
 */
function useEstadoSinpe(numeroPedido: string | undefined, activo: boolean): EstadoSinpe {
  const [estado, setEstado] = useState<EstadoSinpe>('pendiente')
  useEffect(() => {
    if (!activo || !numeroPedido) return undefined
    let cancelado = false
    let timer: ReturnType<typeof setTimeout> | null = null
    const tick = async () => {
      let siguiente: EstadoSinpe = 'pendiente'
      try {
        const { data } = await paymentService.consultarEstado(numeroPedido)
        siguiente = estadoSinpeDesde(data)
        if (!cancelado) setEstado(siguiente)
      } catch {
        // red lenta o error transitorio: seguir intentando
      }
      if (!cancelado && !esEstadoFinal(siguiente)) timer = setTimeout(tick, INTERVALO_ESTADO_SINPE_MS)
    }
    timer = setTimeout(tick, INTERVALO_ESTADO_SINPE_MS)
    return () => {
      cancelado = true
      if (timer) clearTimeout(timer)
    }
  }, [numeroPedido, activo])
  return estado
}

/** Reloj de pantalla para la cuenta regresiva (cada 30 s basta: se muestran minutos). */
function useAhora(activo: boolean): number {
  const [ahora, setAhora] = useState(() => Date.now())
  useEffect(() => {
    if (!activo) return undefined
    const id = setInterval(() => setAhora(Date.now()), 30_000)
    return () => clearInterval(id)
  }, [activo])
  return ahora
}

/** Pedido por efectivo: se paga al recibir; no hay comprobante. */
function PedidoEfectivo({ pagoData, totalFinal, onSinpeWhatsApp, token }: Pick<CheckoutSinpePendingProps, 'pagoData' | 'totalFinal' | 'onSinpeWhatsApp'> & { token: string | null }) {
  const { t } = useTranslation()
  return (
    <MarcoPago>
      <div className="flex flex-col gap-[14px] px-4 pb-6 pt-8 leading-[normal]">
        <div className="flex flex-col items-center gap-[10px] text-center">
          <h1 className="font-display text-[19px] font-bold tracking-normal text-hc-n-900">{t('payment.sinpe.efectivoTitulo')}</h1>
          <p className="text-[14px] leading-5 text-hc-n-600">{t('payment.sinpe.efectivoSub')}</p>
        </div>
        <section className="flex flex-col gap-2 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4">
          <FilaDato etiqueta={t('payment.sinpe.metodo')} valor={t('payment.sinpe.efectivoMetodo')} />
          {pagoData?.numeroPedido && <FilaDato etiqueta={t('payment.exito.pedido')} valor={pagoData.numeroPedido} mono />}
          <div className="flex items-center justify-between border-t border-hc-n-200 pt-3">
            <span className="text-[14px] font-semibold text-hc-n-600">{t('payment.sinpe.montoExacto')}</span>
            <span className="font-display text-[20px] font-bold text-hc-n-900">{formatPrice(totalFinal)}</span>
          </div>
        </section>
        <p className="rounded-[10px] bg-hc-warning-bg p-3 text-[12px] leading-4 text-hc-warning">{t('payment.sinpe.efectivoAviso')}</p>
        <BotonPago to={token ? '/mis-pedidos' : '/categorias'} variante="primario">{token ? t('payment.revision.verPedidos') : t('payment.revision.seguir')}</BotonPago>
        <BotonPago onClick={onSinpeWhatsApp} variante="secundario">{t('payment.sinpe.avisarWhatsapp')}</BotonPago>
      </div>
    </MarcoPago>
  )
}

/**
 * Pedido registrado por SINPE Móvil (intent ONVO) o efectivo. Para SINPE muestra el destino ONVO y el monto
 * exacto con la misma presentación que el paso de pago (`29:1370`); el pago se confirma solo por el webhook
 * de ONVO, sin comprobante.
 */
export default function CheckoutSinpePending(props: CheckoutSinpePendingProps) {
  const { pagoData, totalFinal, sinpeNombre, sinpeCedula, sinpeTelefono, onSinpeWhatsApp } = props
  const { t, i18n } = useTranslation()
  const token = useAuthStore((s) => s.token)
  const [copiado, setCopiado] = useState(false)
  const esSinpe = pagoData?.proveedor !== 'EFECTIVO'
  const plazoMs = esSinpe ? plazoSinpeMs(pagoData?.plazoInterno) : null
  const estadoPago = useEstadoSinpe(pagoData?.numeroPedido, esSinpe && !!(pagoData?.sinpeDestino ?? '').trim())
  const ahora = useAhora(esSinpe && plazoMs !== null && !esEstadoFinal(estadoPago))

  if (pagoData?.proveedor === 'EFECTIVO') {
    return <PedidoEfectivo pagoData={pagoData} totalFinal={totalFinal} onSinpeWhatsApp={onSinpeWhatsApp} token={token} />
  }

  // Monto y destino salen de la respuesta del servidor; sin ellos no se muestran datos de transferencia.
  const destino = (pagoData?.sinpeDestino ?? '').trim()
  const monto = typeof pagoData?.total === 'number' && pagoData.total > 0 ? pagoData.total : null
  if (!destino || monto === null) {
    return (
      <MarcoPago>
        <div className="flex flex-col gap-[14px] px-4 pb-6 pt-8 leading-[normal]">
          <p role="alert" className="rounded-[10px] bg-hc-danger-bg p-3 text-[13px] leading-5 text-hc-danger">{t('payment.sinpe.noDisponible')}</p>
          <BotonPago onClick={onSinpeWhatsApp} variante="secundario">{t('payment.sinpe.avisarWhatsapp')}</BotonPago>
        </div>
      </MarcoPago>
    )
  }

  const verPedidos = (
    <Link to={token ? '/mis-pedidos' : '/categorias'} className="text-center text-[13px] font-semibold text-hc-n-600">{token ? t('payment.revision.verPedidos') : t('payment.revision.seguir')}</Link>
  )

  if (estadoPago === 'pagado' || estadoPago === 'cerrado') {
    const pagado = estadoPago === 'pagado'
    return (
      <MarcoPago>
        <div className="flex flex-col gap-[14px] px-4 pb-6 pt-8 leading-[normal]">
          <p role="status" className={`rounded-[10px] p-3 text-[13px] leading-5 ${pagado ? 'bg-hc-success-bg text-hc-success-text' : 'bg-hc-danger-bg text-hc-danger'}`}>
            {pagado ? t('payment.sinpe.pagado') : t('payment.sinpe.cerrado')}
          </p>
          {pagoData?.numeroPedido && <FilaDato etiqueta={t('payment.exito.pedido')} valor={pagoData.numeroPedido} mono />}
          {!pagado && <BotonPago onClick={onSinpeWhatsApp} variante="secundario">{t('payment.sinpe.avisarWhatsapp')}</BotonPago>}
          {verPedidos}
        </div>
      </MarcoPago>
    )
  }

  const minutos = plazoMs === null ? null : minutosRestantes(plazoMs, ahora)

  async function copiar() {
    if (await copiarNumeroSinpe(destino)) {
      setCopiado(true)
      setTimeout(() => setCopiado(false), 1_800)
    }
  }

  return (
    <MarcoPago>
      <div className="flex flex-col gap-[14px] px-4 pb-6 pt-8 leading-[normal]">
        <div className="flex flex-col items-center gap-[10px] text-center">
          <h1 className="font-display text-[19px] font-bold tracking-normal text-hc-n-900">{t('payment.sinpe.titulo')}</h1>
          <p className="text-[14px] leading-5 text-hc-n-600">{t('payment.sinpe.sub')}</p>
        </div>

        <section className="flex flex-col gap-3 rounded-[14px] border-2 border-hc-blue-600 bg-hc-blue-50 p-[14px]">
          <div className="flex items-center gap-3">
            <IconoFigma src={ICONOS_CHECKOUT.pagoSinpe} size={20} className="text-hc-blue-600" />
            <h2 className="min-w-0 flex-1 font-sans text-[14px] font-semibold tracking-normal text-hc-n-900">{t('checkout.f.sinpe')}</h2>
          </div>
          <div className="flex flex-col gap-2 rounded-[10px] bg-hc-n-0 p-3">
            <div className="flex items-center justify-between gap-2">
              <span className="text-[13px] text-hc-n-600">{t('payment.sinpe.numero')}</span>
              <span className="flex items-center gap-2">
                <span className="font-display text-[15px] font-bold text-hc-n-900">{destinoSinpeVisible(destino)}</span>
                <button type="button" onClick={copiar} aria-label={t('checkout.f.copiarSinpe')} className="relative flex size-4 items-center justify-center text-hc-blue-600 after:absolute after:-inset-2">
                  <IconoFigma src={ICONOS_CHECKOUT.copiar} size={16} />
                </button>
                {copiado && <span role="status" className="text-[12px] font-semibold text-hc-success-text">{t('checkout.f.copiado')}</span>}
              </span>
            </div>
            <p className="text-[12px] leading-4 text-hc-n-600">{t('payment.sinpe.numeroOnvoNota')}</p>
            {pagoData?.numeroPedido && <FilaDato etiqueta={t('payment.exito.pedido')} valor={pagoData.numeroPedido} mono />}
            <div className="flex items-center justify-between border-t border-hc-n-200 pt-2">
              <span className="text-[13px] font-semibold text-hc-n-600">{t('payment.sinpe.montoExacto')}</span>
              <span className="font-display text-[17px] font-bold text-hc-n-900">{formatPrice(monto)}</span>
            </div>
          </div>

          {(sinpeNombre || sinpeCedula || sinpeTelefono) && (
            <div className="flex flex-col gap-1 rounded-[10px] bg-hc-n-0 p-3">
              <p className="text-[12px] font-semibold text-hc-n-600">{t('payment.sinpe.tusDatos')}</p>
              {sinpeNombre && <FilaDato etiqueta={t('checkout.f.nombre')} valor={sinpeNombre} />}
              {sinpeCedula && <FilaDato etiqueta={t('checkout.f.cedula')} valor={sinpeCedula} />}
              {sinpeTelefono && <FilaDato etiqueta={t('checkout.f.telefono')} valor={formatTelefonoCR(sinpeTelefono)} />}
            </div>
          )}

          <p className="text-[12px] leading-4 text-hc-n-900">{t('payment.sinpe.desdeTuCuenta')}</p>
        </section>

        {estadoPago === 'rechazado' && (
          <div className="flex flex-col gap-2">
            <p role="alert" className="rounded-[10px] bg-hc-danger-bg p-3 text-[13px] leading-5 text-hc-danger">{t('payment.sinpe.rechazado')}</p>
            <BotonPago onClick={onSinpeWhatsApp} variante="secundario">{t('payment.sinpe.avisarWhatsapp')}</BotonPago>
          </div>
        )}
        {plazoMs !== null && minutos !== null && (
          <p className="rounded-[10px] bg-hc-n-50 p-3 text-[12px] leading-4 text-hc-n-900">
            {minutos > 0
              ? t('payment.sinpe.plazo', { hora: horaPlazo(plazoMs, i18n.language), minutos })
              : t('payment.sinpe.plazoVencido')}
          </p>
        )}
        <p className="rounded-[10px] bg-hc-warning-bg p-3 text-[12px] leading-4 text-hc-warning">{t('payment.sinpe.verificacion')}</p>
        <p className="text-center text-[12px] text-hc-n-600">{t('payment.sinpe.refrescoAuto')}</p>
        {verPedidos}
      </div>
    </MarcoPago>
  )
}
