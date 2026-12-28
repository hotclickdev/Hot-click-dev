import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { PackagePlaceholder } from '@/pages/carrito/cartIcons'
import { formatPrice } from '@/utils/format'
import despachoCheck from '@/assets/figma/pago/despacho-check.svg'
import despachoUbicacion from '@/assets/figma/pago/despacho-ubicacion.svg'
import { entregaEnTienda, puedeDespachar, puedeMarcarEntregado } from '@/prototipo/compartido/estadoPedidoVendedor'
import MarcarEntregadoNegocio from '@/prototipo/compartido/MarcarEntregadoNegocio'
import ConfirmarAccionPedido from '@/prototipo/compartido/ConfirmarAccionPedido'
import CampoGuiaCorreos from '@/prototipo/compartido/CampoGuiaCorreos'
import PasoSiguientePedido from '@/prototipo/compartido/PasoSiguientePedido'
import { etapaEntrega, modoEntrega, puedePedirHotclick } from '@/prototipo/compartido/entregasPasos'
import { entregasPasosActivo } from '@/config/featureFlags'
import { RUTA_EMPRENDEDOR } from '../constants'
import type { PedidoEmprendedor } from '../types'

type DespacharPedidoVistaProps = {
  pedido: PedidoEmprendedor
  guia: string
  onGuia: (valor: string) => void
  marcando: boolean
  error: string | null
  onMarcar: () => void
  /** Efectivo con retiro: entregar (el backend registra el cobro). */
  onEntregar?: () => void
  /** NP-18: pedido sin pago confirmado. */
  onCancelar?: () => void
  onConfirmarPago?: () => void
  /** R-002: tras «Marcar como entregado» (retiro o entrega propia) con éxito. */
  onEntregado?: () => void
}

/**
 * Despachar un pedido: Figma `37:1780` (móvil). Muestra los productos, la dirección de envío y el número de
 * guía de Correos; con guía, el backend notifica al cliente con el seguimiento. Sin datos de paquetes del pedido
 * ni de liquidación al vendedor, los bloques "Paquete 1 de N" y "Tu pago por este paquete" quedan pendientes.
 * Sin pago confirmado ('Esperando pago') no se ofrece despachar: el backend respondería 409.
 * Retiro en tienda no se despacha: se ofrece «Pedido recibido por el cliente» (ENTREGADO); si era efectivo sin
 * cobrar (`pagaAlRetirar`), el backend además registra el cobro.
 */
export default function DespacharPedidoVista({ pedido, guia, onGuia, marcando, error, onMarcar, onEntregar, onCancelar, onConfirmarPago, onEntregado }: DespacharPedidoVistaProps) {
  const { t } = useTranslation()
  const entregar = entregaEnTienda(pedido.estado, pedido)
  const retiro = modoEntrega(pedido) === 'retiro'
  const pendiente = puedeDespachar(pedido.estado) && !entregar
  const esperandoPago = pedido.estado === 'Esperando pago'
  const pasos = entregasPasosActivo()
  const [porConfirmar, setPorConfirmar] = useState<'pago' | 'cancelar' | 'entrega' | null>(null)
  const volver = () => setPorConfirmar(null)
  const confirmar = (accion?: () => void) => { setPorConfirmar(null); accion?.() }
  const textoEstado = pasos && !esperandoPago && pedido.estado !== 'Cancelado'
    ? t(`entregas.etapa.${etapaEntrega(pedido)}`)
    : entregar ? t('adminOrders.statusPENDIENTE') : etiquetaEstado(pedido.estado, t)
  return (
    <div className="flex flex-col gap-[14px] leading-[normal]">
      <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
        <div className="flex items-center justify-between gap-2">
          <p className="font-mono text-[11px] font-medium text-hc-n-500">{t('despacho.pedido', { id: pedido.id })}</p>
          <span className={`rounded-full px-2 py-[3px] text-[11px] font-semibold ${claseEstado(pedido.estado)}`}>
            {textoEstado}
          </span>
        </div>
        <h2 className="font-sans text-[15px] font-semibold tracking-normal text-hc-n-900">{t('despacho.tusProductos')}</h2>
        {pedido.productos.map((producto) => (
          <div key={producto.id} className="flex items-center gap-[10px]">
            <span className="flex size-11 shrink-0 items-center justify-center rounded-[8px] bg-hc-n-100"><PackagePlaceholder /></span>
            <p className="min-w-0 flex-1 truncate text-[13px] text-hc-n-900">{`${producto.nombre} · ${t('despacho.unidades', { count: producto.cantidad })}`}</p>
            <p className="shrink-0 font-display text-[13px] font-semibold text-hc-n-900">{formatPrice(producto.precio * producto.cantidad)}</p>
          </div>
        ))}
        <div className="flex items-center justify-between border-t border-hc-n-200 pt-[10px] text-hc-n-900">
          <p className="text-[13px] font-semibold">{t('despacho.total')}</p>
          <p className="font-display text-[15px] font-bold">{formatPrice(pedido.total)}</p>
        </div>
      </section>

      <section className="flex flex-col gap-2 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
        <h2 className="font-sans text-[14px] font-semibold tracking-normal text-hc-n-900">{t(retiro ? 'retiroTienda.titulo' : 'despacho.enviarA')}</h2>
        <div className="flex items-start gap-2">
          <IconoFigma src={despachoUbicacion} size={16} className="text-hc-n-600" />
          <div className="flex min-w-0 flex-1 flex-col gap-[2px]">
            <p className="text-[13px] font-medium text-hc-n-900">{pedido.cliente}</p>
            <p className="text-[12px] leading-4 text-hc-n-600">{retiro ? t('retiroTienda.clienteRetira') : pedido.direccion || '—'}</p>
            {pedido.telefono || pedido.correo ? (
              <p className="text-[12px] leading-4 text-hc-n-600">{[pedido.telefono, pedido.correo].filter(Boolean).join(' · ')}</p>
            ) : null}
          </div>
        </div>
      </section>

      {esperandoPago && (
        <p role="status" className="rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px] text-[13px] leading-[18px] text-hc-n-600">
          {t('despacho.esperandoPagoAyuda')}
        </p>
      )}

      {esperandoPago && (onCancelar || onConfirmarPago) && (
        <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
          {error && <p role="alert" className="text-[12px] leading-4 text-hc-danger">{error}</p>}
          {porConfirmar === 'pago' || porConfirmar === 'cancelar' ? (
            <ConfirmarAccionPedido
              accion={porConfirmar}
              monto={pedido.total}
              ocupado={marcando}
              onConfirmar={() => confirmar(porConfirmar === 'pago' ? onConfirmarPago : onCancelar)}
              onVolver={volver}
            />
          ) : (
            <>
              {pedido.confirmaPago && onConfirmarPago && (
                <button type="button" disabled={marcando} onClick={() => setPorConfirmar('pago')} className="flex min-h-11 items-center justify-center rounded-[12px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-4 text-[14px] font-semibold text-hc-n-0 disabled:bg-hc-primary-boton-inactivo">
                  {t('despacho.confirmarPago')}
                </button>
              )}
              {onCancelar && (
                <button type="button" disabled={marcando} onClick={() => setPorConfirmar('cancelar')} className="mt-3 flex min-h-11 items-center justify-center border-t border-hc-n-200 px-4 pt-3 text-[13px] font-medium text-hc-n-600 underline disabled:opacity-40">
                  {t('despacho.cancelarPedido')}
                </button>
              )}
            </>
          )}
        </section>
      )}

      {pasos && (
        <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
          <PasoSiguientePedido
            key={pedido.id}
            pedido={pedido}
            onHecho={() => onEntregado?.()}
            hrefHotclick={puedePedirHotclick(pedido) ? `${RUTA_EMPRENDEDOR}/recoleccion?pedido=${encodeURIComponent(pedido.id)}` : undefined}
          />
        </section>
      )}

      {!pasos && entregar && (
        <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
          {error && <p role="alert" className="text-[12px] leading-4 text-hc-danger">{error}</p>}
          {porConfirmar === 'entrega' ? (
            <ConfirmarAccionPedido
              accion={pedido.pagaAlRetirar ? 'cobro' : 'entrega'}
              monto={pedido.total}
              ocupado={marcando}
              onConfirmar={() => confirmar(onEntregar)}
              onVolver={volver}
            />
          ) : (
            <button
              type="button"
              onClick={() => setPorConfirmar('entrega')}
              disabled={marcando || !onEntregar}
              className="flex items-center justify-center gap-2 rounded-[12px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press py-[14px] text-[15px] font-semibold leading-[18px] text-hc-n-0 disabled:bg-hc-primary-boton-inactivo"
            >
              <IconoFigma src={despachoCheck} size={18} />
              {t('retiroTienda.recibidoPorCliente')}
            </button>
          )}
        </section>
      )}

      {!pasos && !entregar && onEntregado && puedeMarcarEntregado(pedido) && (
        <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
          <MarcarEntregadoNegocio pedidoId={pedido.id} onListo={onEntregado} />
        </section>
      )}

      {!pasos && pendiente && (
        <section className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px]">
          {pedido.entregaPropia ? null : <CampoGuiaCorreos guia={guia} onGuia={onGuia} />}
          {error && <p role="alert" className="text-[12px] leading-4 text-hc-danger">{error}</p>}
          <button
            type="button"
            onClick={onMarcar}
            disabled={marcando}
            className="flex items-center justify-center gap-2 rounded-[12px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press py-[14px] text-[15px] font-semibold leading-[18px] text-hc-n-0 disabled:bg-hc-primary-boton-inactivo"
          >
            <IconoFigma src={despachoCheck} size={18} />
            {marcando ? t('despacho.guardando') : t('despacho.marcar')}
          </button>
        </section>
      )}
    </div>
  )
}

function etiquetaEstado(estado: PedidoEmprendedor['estado'], t: (clave: string) => string): string {
  if (estado === 'Pendiente') return t('despacho.porDespachar')
  if (estado === 'Esperando pago') return t('despacho.esperandoPago')
  return estado
}

function claseEstado(estado: PedidoEmprendedor['estado']): string {
  if (estado === 'Pendiente' || estado === 'Esperando pago') return 'bg-hc-warning-bg text-hc-warning'
  if (estado === 'Cancelado') return 'bg-[var(--hc-danger-bg)] text-hc-danger'
  return 'bg-[var(--hc-success-bg)] text-hc-success'
}
