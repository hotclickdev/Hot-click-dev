import FacturaElectronicaCheck from '@/components/facturacion/FacturaElectronicaCheck'
import { useFacturaElectronica } from '@/components/facturacion/facturaElectronica'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import type { PaqueteCarrito } from '@/pages/carrito/cartHelpers'
import { formatPrice } from '@/utils/format'
import LineasResumen from './LineasResumen'
import { destinoSinpeVisible } from './checkoutHelpers'
import type { CheckoutFormState } from './useCheckoutForm'
import { type EstadoConfigPago, PAGO_EFECTIVO, PAGO_SINPE, metodoProximamente, metodoSeleccionable, muestraMasUsado, proveedorDe } from './pagoPrincipal'
import { metodosDisponibles } from './metodosPago'
import { TIPOS_IDENTIFICACION_SINPE } from '@/utils/sinpeOnvo'

type MetodosPagoProps = {
  form: CheckoutFormState
  token: string | null
  total: number
  escritorio: boolean
}

/** Métodos de pago: lista en móvil (Figma `29:1370`) y tres tarjetas en escritorio (`30:2473`). */
export function MetodosPago({ form, escritorio }: MetodosPagoProps) {
  const { t } = useTranslation()
  const rapido = Object.values(form.metodoEnvioPorPaquete).includes('ENVIO_RAPIDO')
  const METODOS = metodosDisponibles(!metodoProximamente(PAGO_SINPE, form.sinpeManualHabilitado, form.tarjetaOnvoHabilitada))
  const disponibles = METODOS.filter((m) => !(m.id === PAGO_EFECTIVO && rapido)).map((m) => m.id as string)
  const seleccionable = metodoSeleccionable(form.metodoPago, disponibles, form.sinpeManualHabilitado, form.tarjetaOnvoHabilitada)
  const { setMetodoPago } = form
  const configLista = form.configEstado === 'lista'
  useEffect(() => {
    if (configLista && seleccionable !== form.metodoPago) setMetodoPago(seleccionable)
  }, [configLista, seleccionable, form.metodoPago, setMetodoPago])

  if (!configLista) return <EstadoConfigPagoUi estado={form.configEstado} onReintentar={form.reintentarConfig} />

  if (escritorio) {
    return (
      <div className="flex flex-col gap-3">
        <div role="radiogroup" aria-label={t('checkout.paymentMethod')} className="flex items-start gap-3">
          {METODOS.map((metodo) => {
            const activo = form.metodoPago === metodo.id
            const proximamente = metodoProximamente(metodo.id, form.sinpeManualHabilitado, form.tarjetaOnvoHabilitada)
            const bloqueado = proximamente || (metodo.id === PAGO_EFECTIVO && rapido)
            return (
              <label key={metodo.id} className={`flex min-w-px flex-1 flex-col items-start gap-1 rounded-[12px] p-[14px] leading-[normal] ${bloqueado ? 'cursor-not-allowed opacity-45' : 'cursor-pointer'} ${activo ? 'border-2 border-hc-blue-600 bg-hc-blue-50' : 'border border-hc-n-200 bg-hc-n-0'}`}>
                <input type="radio" name="pago" value={metodo.id} checked={activo} disabled={bloqueado} onChange={() => form.setMetodoPago(metodo.id)} className="sr-only" />
                <IconoFigma src={metodo.icono} size={20} className={metodo.color} />
                <span className="text-[14px] font-semibold text-hc-n-900">{t(`checkout.f.${metodo.titulo}`)}</span>
                <span className="text-[12px] text-hc-n-600">{proximamente ? t('checkout.f.proximamente') : t(`checkout.f.${metodo.subtitulo}`, { numero: destinoSinpeVisible(form.sinpeDestino) })}</span>
              </label>
            )
          })}
        </div>
        {METODOS.length > 1 && bloqueadoAviso(rapido, t)}
        {form.metodoPago === PAGO_EFECTIVO && <NotaEfectivo />}
        <DatosSinpeOnvo form={form} />
      </div>
    )
  }

  return (
    <div role="radiogroup" aria-label={t('checkout.paymentMethod')} className="flex flex-col gap-3">
      {METODOS.map((metodo) => {
        const activo = form.metodoPago === metodo.id
        const proximamente = metodoProximamente(metodo.id, form.sinpeManualHabilitado, form.tarjetaOnvoHabilitada)
            const bloqueado = proximamente || (metodo.id === PAGO_EFECTIVO && rapido)
        const masUsado = muestraMasUsado(metodo.id, proximamente, METODOS.length)
        return (
          <div key={metodo.id} className={`flex flex-col gap-3 rounded-[14px] p-[14px] leading-[normal] ${activo ? 'border-2 border-hc-blue-600 bg-hc-blue-50' : 'border border-hc-n-200 bg-hc-n-0'} ${bloqueado ? 'opacity-45' : ''}`}>
            <label className={`-my-[5px] flex min-h-11 items-center gap-3 ${bloqueado ? 'cursor-not-allowed' : 'cursor-pointer'}`}>
              <input
                type="radio"
                name="pago"
                value={metodo.id}
                checked={activo}
                disabled={bloqueado}
                onChange={() => form.setMetodoPago(metodo.id)}
                className="size-[22px] shrink-0 appearance-none rounded-full border-[1.5px] border-hc-n-400 bg-hc-n-0 checked:border-[6px] checked:border-hc-blue-600 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600"
              />
              <IconoFigma src={metodo.icono} size={20} className={metodo.color} />
              <span className="flex min-w-0 flex-1 flex-col gap-[2px]">
                <span className="text-[14px] font-semibold text-hc-n-900">{t(`checkout.f.${metodo.titulo}`)}</span>
                <span className="text-[12px] text-hc-n-600">{proximamente ? t('checkout.f.proximamente') : t(`checkout.f.${metodo.subtitulo}`, { numero: destinoSinpeVisible(form.sinpeDestino) })}</span>
              </span>
              {masUsado && <span className="shrink-0 rounded-full bg-hc-success-bg px-[7px] py-[2px] text-[10px] font-semibold text-hc-success-text">{t('checkout.f.masUsado')}</span>}
            </label>
            {bloqueado && <p className="text-[12px] leading-4 text-hc-warning">{t('checkout.f.efectivoNoRapido')}</p>}
            {metodo.id === PAGO_EFECTIVO && activo && <NotaEfectivo />}
          </div>
        )
      })}
      <DatosSinpeOnvo form={form} />
    </div>
  )
}

/** F1-005: esqueleto mientras carga la config de pago; si falla, aviso claro con «Reintentar». */
function EstadoConfigPagoUi({ estado, onReintentar }: Readonly<{ estado: EstadoConfigPago; onReintentar: () => void }>) {
  const { t } = useTranslation()
  if (estado === 'error') {
    return (
      <div role="alert" className="flex flex-col items-start gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px] leading-[normal]">
        <p className="text-[13px] text-hc-n-900">{t('checkout.f.configPagoError')}</p>
        <button type="button" onClick={onReintentar} className="min-h-11 rounded-[12px] border border-hc-blue-600 px-4 py-2 text-[13px] font-semibold text-hc-blue-600">{t('checkout.f.configPagoReintentar')}</button>
      </div>
    )
  }
  return (
    <div role="status" aria-busy="true" aria-live="polite" className="flex flex-col gap-3">
      <span className="sr-only">{t('checkout.f.configPagoCargando')}</span>
      {[0, 1].map((i) => <div key={i} aria-hidden="true" className="h-[62px] animate-pulse rounded-[14px] border border-hc-n-200 bg-hc-n-100" />)}
    </div>
  )
}

/** SINPE por ONVO: identificación (formato según tipo), tipo ONVO y SINPE del comprador. */
function DatosSinpeOnvo({ form }: Readonly<{ form: CheckoutFormState }>) {
  const { t } = useTranslation()
  if (form.metodoPago !== PAGO_SINPE) return null
  if (proveedorDe(form.metodoPago, form.sinpeManualHabilitado, form.tarjetaOnvoHabilitada) !== 'SINPE') return null
  const limpiarError = () => { if (form.sinpeCedulaErr) form.setSinpeCedulaErr('') }
  const clase = 'w-full rounded-[12px] border border-hc-n-200 bg-hc-n-50 px-3 py-[10px] text-[14px] text-hc-n-900'
  return (
    <div className="flex flex-col gap-2 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
      <label htmlFor="checkout-sinpe-tipo" className="text-[12px] text-hc-n-600">{t('pos.pago.sinpeTipoId')}</label>
      <select
        id="checkout-sinpe-tipo"
        value={form.sinpeTipoIdentificacion}
        onChange={(e) => { form.setSinpeTipoIdentificacion(Number(e.target.value)); limpiarError() }}
        className={clase}
      >
        {TIPOS_IDENTIFICACION_SINPE.map((o) => <option key={o.valor} value={o.valor}>{t(o.clave)}</option>)}
      </select>
      <label htmlFor="checkout-sinpe-cedula" className="text-[12px] text-hc-n-600">{t('pos.pago.sinpeCedula')}</label>
      <input id="checkout-sinpe-cedula" value={form.sinpeCedula} onChange={(e) => { form.setSinpeCedula(e.target.value); limpiarError() }} className={clase} />
      <p className="text-[12px] leading-4 text-hc-n-600">{t('pos.pago.sinpeCedulaAyuda')}</p>
      <label htmlFor="checkout-sinpe-telefono" className="text-[12px] text-hc-n-600">{t('pos.pago.sinpeTelefono')}</label>
      <input id="checkout-sinpe-telefono" inputMode="tel" value={form.sinpeTelefono} onChange={(e) => { form.setSinpeTelefono(e.target.value); limpiarError() }} className={clase} />
      {form.sinpeCedulaErr ? <p role="alert" className="text-[12px] leading-4 text-hc-red-600">{t('pos.pago.sinpeDatosInvalidos')}</p> : null}
    </div>
  )
}

function bloqueadoAviso(rapido: boolean, t: (clave: string) => string) {
  if (!rapido) return null
  return <p className="text-[12px] leading-4 text-hc-warning">{t('checkout.f.efectivoNoRapido')}</p>
}

function NotaEfectivo() {
  const { t } = useTranslation()
  return <p className="rounded-[8px] bg-hc-warning-bg px-3 py-2 text-[12px] leading-4 text-hc-warning">{t('checkout.f.efectivoNota')}</p>
}

type ResumenPagoMovilProps = {
  paquetes: PaqueteCarrito[]
  unidades: number
  subtotal: number
  envio: number
  envioVaria: boolean
  /** VITE_FF_COMPRA_RAPIDA: nombra cada producto de cada paquete. */
  conProductos?: boolean
}

/** "Resumen · 4 productos en 3 paquetes" (Figma `29:1408`). */
export function ResumenPagoMovil({ paquetes, unidades, subtotal, envio, envioVaria, conProductos = false }: ResumenPagoMovilProps) {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(true)
  return (
    <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px] leading-[normal]">
      <div className="flex items-center gap-2 font-semibold">
        <h2 className="min-w-0 flex-1 font-sans text-[14px] tracking-normal text-hc-n-900">
          {t('checkout.f.resumenTitulo', { productos: t('checkout.f.productosN', { count: unidades }), paquetes: t('checkout.f.paquetesN', { count: paquetes.length }) })}
        </h2>
        <button type="button" onClick={() => setAbierto((v) => !v)} aria-expanded={abierto} className="relative shrink-0 text-[12px] text-hc-blue-600 after:absolute after:right-0 after:top-1/2 after:h-11 after:w-full after:min-w-11 after:-translate-y-1/2">
          {abierto ? t('checkout.f.ocultar') : t('checkout.f.ver')}
        </button>
      </div>
      {abierto && paquetes.map((paquete) => (
        <div key={paquete.clave} className="flex flex-col gap-[2px]">
          <div className="flex items-start justify-between text-[13px] font-semibold text-hc-n-900">
            <p>{paquete.negocio}</p>
            <p>{formatPrice(paquete.subtotal)}</p>
          </div>
          {conProductos && <LineasResumen items={paquete.items} />}
          <div className="flex items-start justify-between gap-2 text-[12px] text-hc-n-600">
            <p>{t('cart.paqueteProductos', { count: paquete.items.length })}{paquete.metodo ? ` · ${t(`checkout.f.metodoResumen.${paquete.metodo}`)}` : ''}</p>
            <p className="shrink-0">{paquete.envioVaria ? t('checkout.f.envioVariaLinea') : t('cart.envioDe', { precio: formatPrice(paquete.envio) })}</p>
          </div>
        </div>
      ))}
      <div className="h-px bg-hc-n-200" />
      <div className="flex items-start justify-between text-[13px]">
        <p className="font-medium text-hc-n-600">{t('checkout.f.productosResumen')}</p>
        <p className="font-semibold text-hc-n-900">{formatPrice(subtotal)}</p>
      </div>
      <div className="flex items-start justify-between text-[13px]">
        <p className="font-medium text-hc-n-600">{t('cart.envioLinea', { count: paquetes.length })}</p>
        <p className="font-semibold text-hc-n-900">{envioVaria && envio === 0 ? t('checkout.f.varia') : formatPrice(envio)}</p>
      </div>
      <p className="text-[11px] leading-[15px] text-hc-n-600">{t('cart.notaResumenEscritorio')}</p>
    </section>
  )
}

/** Consentimiento de tratamiento de datos (Ley 8968). Obligatorio; Figma no lo dibuja. */
/** M4: casilla de factura electrónica del checkout (estado compartido con el payload del pago). */
export function FacturaElectronicaCheckout() {
  const [marcado, cambiar] = useFacturaElectronica()
  return <FacturaElectronicaCheck marcado={marcado} onCambiar={cambiar} contexto="checkout" />
}

export function ConsentimientoDatos({ marcado, onCambiar, error }: { marcado: boolean; onCambiar: (valor: boolean) => void; error?: boolean }) {
  const { t } = useTranslation()
  return (
    <label className={`flex cursor-pointer items-start gap-2 rounded-[12px] border p-3 leading-[normal] ${error && !marcado ? 'border-hc-danger' : 'border-hc-n-200'} bg-hc-n-0`}>
      <input type="checkbox" checked={marcado} onChange={(e) => onCambiar(e.target.checked)} aria-invalid={error && !marcado ? true : undefined} aria-describedby={error && !marcado ? 'consentimiento-error' : undefined} className="mt-[2px] size-4 shrink-0 accent-hc-blue-600" />
      <span className="text-[11px] leading-[15px] text-hc-n-600">
        {t('checkout.f.consentimiento')}{' '}
        <Link to="/privacidad" target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">{t('checkout.f.politicaPrivacidad')}</Link>
        {' '}{t('checkout.f.consentimientoY')}{' '}
        <Link to="/cookies" target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">{t('checkout.f.politicaCookies')}</Link>.
        {error && !marcado && <span id="consentimiento-error" role="alert" className="mt-1 block font-semibold text-hc-danger">{t('checkout.f.consentimientoRequerido')}</span>}
      </span>
    </label>
  )
}
