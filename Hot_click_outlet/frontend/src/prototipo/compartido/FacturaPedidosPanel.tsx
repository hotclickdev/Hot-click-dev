import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { facturaPedidoService, resumenFacturaPedidos, type ObligacionNegocio, type ResumenFacturaPedidos } from '@/services/facturaPedidoService'
import { etiquetaEstadoPedido, textoPlazo, tonoEstadoPedido } from '@/utils/facturaPedido'
import { formatPrice } from '@/utils/format'

const TARJETA = 'rounded-[14px] border border-hc-n-200 bg-hc-surface p-4'
const BOTON = 'inline-flex h-11 items-center justify-center rounded-xl bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-4 text-sm font-semibold text-white disabled:bg-hc-primary-boton-inactivo'
const TONO = { ok: 'bg-hc-success-bg text-hc-success-text', aviso: 'bg-hc-blue-50 text-hc-blue-600', alerta: 'bg-hc-danger-bg text-hc-primary-text', neutro: 'bg-hc-n-100 text-hc-n-600' } as const

function mensajeDe(err: unknown, porDefecto: string): string {
  return (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? porDefecto
}

export function Fila({ o, onSubido }: Readonly<{ o: ObligacionNegocio; onSubido: () => void }>) {
  const { t } = useTranslation()
  const input = useRef<HTMLInputElement>(null)
  const [subiendo, setSubiendo] = useState(false)
  const [mensaje, setMensaje] = useState<string | null>(null)

  const subir = async (archivo: File | undefined) => {
    if (!archivo) return
    setSubiendo(true)
    setMensaje(null)
    try {
      const r = await facturaPedidoService.subirXml(o.id, archivo)
      const d = (r as { data?: { aceptada?: boolean; errores?: string[] } }).data
      if (d?.aceptada === false) setMensaje((d.errores ?? []).join(' ') || 'Revisá el XML.')
      else onSubido()
    } catch (err) {
      setMensaje(mensajeDe(err, 'No se pudo subir la factura.'))
    } finally {
      setSubiendo(false)
      if (input.current) input.current.value = ''
    }
  }

  return (
    <li className={`${TARJETA} flex flex-col gap-2`}>
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-semibold text-hc-n-900">Pedido {o.numeroPedido ?? o.id}</span>
        <span className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${TONO[tonoEstadoPedido(o.estado)]}`}>{etiquetaEstadoPedido(o.estado)}</span>
      </div>
      {o.receptor && (
        <p className="text-sm text-hc-n-900">
          Emitila a nombre de <strong>{o.receptor.nombre}</strong>, cédula {o.receptor.cedula}, correo {o.receptor.correo}. El comprador aceptó compartir estos datos contigo solo para esta factura.
        </p>
      )}
      {o.estado === 'SOLICITADA' && (
        <p className="text-sm text-hc-n-600">Fecha límite: {new Date(o.fechaLimite).toLocaleDateString('es-CR')}. {textoPlazo(o.diasRestantes)}.</p>
      )}
      {o.estado === 'PENDIENTE_EMISION_HOTCLICK' && (
        <p className="text-sm text-hc-n-600">Tu negocio no emite factura electrónica: HotClick la emite por vos. No tenés que hacer nada.</p>
      )}
      {(o.estado === 'VENCIDA_RECARGO_POR_PAGAR' || o.estado === 'SUSPENDIDA') && (
        <div className="flex flex-col gap-2 text-sm text-hc-n-900">
          {o.recargoCrc == null ? (
            <p>Pasó el plazo para subir la factura. {t('facturaPedidosPanel.recargoSoloPropietario')}</p>
          ) : (
            <>
              <p>Pasó el plazo para subir la factura. El recargo es de <strong>{formatPrice(o.recargoCrc)}</strong> (13 % del pedido).</p>
              {o.enlaceUrl?.startsWith('https://')
                ? <a className={BOTON} href={o.enlaceUrl} target="_blank" rel="noopener noreferrer">Pagar {formatPrice(o.enlaceMontoCrc ?? o.recargoCrc)}</a>
                : <p className="text-hc-n-600">Estamos generando tu enlace de pago. Aparece acá y en tu panel en cuanto esté listo.</p>}
            </>
          )}
        </div>
      )}
      {o.puedeSubirXml && (
        <div className="flex flex-wrap items-center gap-3">
          <input ref={input} type="file" accept=".xml,text/xml,application/xml" className="sr-only" aria-label={`XML del pedido ${o.numeroPedido ?? o.id}`}
            onChange={(e) => subir(e.target.files?.[0])} />
          <button type="button" className={BOTON} disabled={subiendo} onClick={() => input.current?.click()}>
            {subiendo ? 'Subiendo…' : 'Subir XML de la factura'}
          </button>
        </div>
      )}
      {mensaje && <p role="alert" className="text-sm text-hc-primary-text">{mensaje}</p>}
    </li>
  )
}

/** Pestaña «Facturas de pedidos» de Mi dinero: compradores que pidieron factura, plazo y pago del recargo si venció. */
export default function FacturaPedidosPanel() {
  const [datos, setDatos] = useState<ResumenFacturaPedidos | null>(null)
  const [error, setError] = useState(false)

  const cargar = useCallback(() => {
    facturaPedidoService.resumen().then((r) => setDatos(resumenFacturaPedidos(r))).catch(() => setError(true))
  }, [])
  useEffect(() => { cargar() }, [cargar])

  if (error) return <p role="alert" className="text-sm text-hc-primary-text">No se pudieron cargar las facturas de pedidos.</p>
  if (!datos) return <p className="text-sm text-hc-n-600">Cargando…</p>
  return (
    <section aria-label="Facturas de pedidos" className="flex flex-col gap-3">
      <p className="text-sm text-hc-n-600">
        Cuando un comprador pide factura electrónica de un pedido entregado, tenés 15 días para subir el XML. Si no se sube, se cobra un recargo del 13 % del pedido con un enlace de pago.
      </p>
      {datos.suspendido && (
        <p role="alert" className="rounded-[14px] border border-hc-n-200 bg-hc-danger-bg p-4 text-sm font-semibold text-hc-primary-text">
          Tu tienda y tu caja están en pausa por un pago pendiente. Pagá el enlace y se reactivan solas. Podés seguir entregando pedidos en curso.
        </p>
      )}
      {datos.obligaciones.length === 0
        ? <p className="text-sm text-hc-n-600">{datos.activo ? 'Ningún comprador pidió factura por ahora.' : 'Esta función todavía no está activa.'}</p>
        : <ul className="flex flex-col gap-3">{datos.obligaciones.map((o) => <Fila key={o.id} o={o} onSubido={cargar} />)}</ul>}
    </section>
  )
}
