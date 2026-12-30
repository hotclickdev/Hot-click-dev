import { useState, useEffect, useCallback } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useRutaPanel from '@/app/useRutaPanel'
import { posService } from '@/services/posService'
import { campoFactura } from '@/components/facturacion/facturaElectronica'
import { normalizarCotizacion, resolverTotalCobro, type CotizacionPos } from './cotizacionPos'
import { limitarDescuentoPos } from './cobroPos'
import { reciboConMontoRecibido } from './reciboPos'
import { abrirTurnoAutomaticoPos } from './aperturaAutomaticaPos'
import { crmService } from '@/services/crmService'
import { puedeCrearClienteCrmPos, resolverClienteVentaPos } from './clienteVentaPos'
import {
  COMPROBANTE_POS_VACIO,
  clienteNuevoDesdeDatos,
  comprobanteListoPos,
  receptorFacturaPos,
  type DatosComprobantePos,
} from './datosClientePos'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import usePosStore from '@/store/posStore'
import type { Id, JsonBody } from '@/types/api'
import {
  agregarProductoAlCarrito,
  esLimitePlanPos,
  esTurnoRequeridoPos,
  excedeTopeLineasPos,
  rutaTuPlanPos,
  MENSAJE_MAX_LINEAS_POS,
  mensajeErrorPos,
  mensajeValidacionPos,
  qrDataDesdeRespuesta,
  statusErrorPos,
  turnoDeRespuesta,
  type ClienteSeleccionadoPos,
  type ItemCarritoPos,
  type PayloadCobroPos,
  type PosQrData,
  type PosStep,
  type PosTurno,
  type PosVenta,
  type ProductoEntradaCarrito,
} from './posHelpers'

function armarReceiptQr(
  qrData: PosQrData | null,
  cartItems: ItemCarritoPos[],
  autoConfirmed: boolean,
  numeroPedido = '—',
  metodoFinal?: string,
): PosVenta {
  return {
    totalPedido:  qrData?.total,
    // El cliente puede haber elegido otro método entre los habilitados.
    metodoPago:   autoConfirmed ? (metodoFinal ?? qrData?.metodoPago) : 'SINPE',
    numeroPedido,
    items: cartItems.map(i => ({
      producto: { nombreProducto: i.nombre },
      cantidad: i.cantidad,
      subtotalItem: Number(i.precio) * i.cantidad,
    })),
  }
}

export type ReportePendientePos = { mensaje: string }

/** Si el turno ya estaba abierto, lo devuelve para seguir a la venta. */
async function turnoYaAbierto(err: unknown): Promise<PosTurno | null> {
  const msg = mensajeErrorPos(err).toLowerCase()
  const yaAbierto = msg.includes('turno') || msg.includes('caja') || statusErrorPos(err) === 409
  if (!yaAbierto) return null
  try {
    return turnoDeRespuesta(await posService.getCajaActiva())
  } catch (recoverErr: unknown) {
    console.error(recoverErr)
    return null
  }
}

/**
 * Estado y handlers del POS — bit-idéntico al orquestador original.
 */
export function useAdminPOS() {
  const toast = useToast()
  const { showToast } = toast
  const navigate = useNavigate()
  const { t } = useTranslation()
  const rutaTuPlan = rutaTuPlanPos(useRutaPanel())
  const userName = useAuthStore(s => s.userName)
  const userRole = useAuthStore(s => s.userRole)
  const impersonando = useAuthStore(s => s.impersonando)
  const impersonacionModo = useAuthStore(s => s.impersonacionModo)
  const soloLecturaSoporte = impersonando && impersonacionModo !== 'ESCRITURA'
  const { bodegaId } = usePosStore()

  const [step, setStep]   = useState<PosStep>('loading')
  const [turno, setTurno] = useState<PosTurno | null>(null)
  const [saving, setSaving] = useState(false)

  const [cartItems, setCartItems]   = useState<ItemCarritoPos[]>([])
  const [descuentoPedido, setDescuento] = useState(0)
  // M4: factura electrónica para el cliente (en régimen simplificado suma el IVA al cobro).
  const [facturaElectronica, setFacturaElectronica] = useState(false)
  const [cliente, setCliente]       = useState<ClienteSeleccionadoPos>(null) // { id, nombre } | null = mostrador
  // Datos del cliente: sin datos (por defecto), con datos opcionales, o factura electrónica con receptor.
  const [comprobante, setComprobanteEstado] = useState<DatosComprobantePos>(COMPROBANTE_POS_VACIO)
  const setComprobante = (siguiente: DatosComprobantePos) => {
    setComprobanteEstado(siguiente)
    setFacturaElectronica(siguiente.modo === 'factura')
  }
  const limpiarComprobante = () => {
    setComprobanteEstado(COMPROBANTE_POS_VACIO)
    setFacturaElectronica(false)
  }
  const [receipt, setReceipt]       = useState<PosVenta | null>(null)
  const [qrData, setQrData]         = useState<PosQrData | null>(null)
  const [loadingVenta, setLoadingVenta]     = useState(false)
  const [loadingConfirm] = useState(false)
  const [reportePendiente, setReportePendiente] = useState<ReportePendientePos | null>(null)

  const toastErrorConReporte = (mensaje: string) => {
    showToast(mensaje, 'error')
    setReportePendiente({ mensaje })
  }

  const limpiarReportePendiente = () => setReportePendiente(null)

  const agregarProducto = useCallback((producto: ProductoEntradaCarrito) => {
    if (excedeTopeLineasPos(cartItems, producto)) {
      showToast(MENSAJE_MAX_LINEAS_POS, 'error')
      return
    }
    setCartItems(prev => agregarProductoAlCarrito(prev, producto))
  }, [cartItems, showToast])

  const setCantidad = (id: Id | undefined, val: string | number) => {
    const n = Math.max(1, Number.parseInt(String(val)) || 1)
    setCartItems(prev => prev.map(i => i.id === id ? { ...i, cantidad: n } : i))
  }

  const quitarItem = (id: Id | undefined) => setCartItems(prev => prev.filter(i => i.id !== id))

  const nuevaVenta = () => {
    setCartItems([])
    setDescuento(0)
    limpiarComprobante()
    setCliente(null)
    setReceipt(null)
    setQrData(null)
    setStep('venta')
  }

  const subtotal = cartItems.reduce((s, i) => s + Number(i.precio) * i.cantidad, 0)
  // H-47: el descuento nunca pasa del subtotal (si se quitan productos, baja solo).
  const descuento = limitarDescuentoPos(descuentoPedido, subtotal)
  const totalLocal = Math.max(0, subtotal - descuento)

  // M4: con factura se cobra lo que cotiza el backend (IVA según régimen). Fail-closed si falla.
  // La cotización vale solo para el carrito/descuento con que se pidió (firma).
  const [cotizado, setCotizado] = useState<{ firma: string; cotizacion: CotizacionPos | null } | null>(null)
  const firmaCotizacion = JSON.stringify([descuento, cartItems.map(i => [i.id, i.cantidad])])
  const debeCotizar = facturaElectronica && step === 'cobro' && cartItems.length > 0
  useEffect(() => {
    if (!debeCotizar) return
    let vigente = true
    const firma = firmaCotizacion
    posService.cotizarVenta({
      descuentoGlobal: descuento,
      ...campoFactura(true),
      items: cartItems.map(i => ({ productoId: i.id, cantidad: i.cantidad, precioUnitario: i.precio })),
    } as JsonBody)
      .then(data => { if (vigente) setCotizado({ firma, cotizacion: normalizarCotizacion(data) }) })
      .catch(() => { if (vigente) setCotizado({ firma, cotizacion: null }) })
    return () => { vigente = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [debeCotizar, firmaCotizacion])
  const cotizacion = cotizado?.firma === firmaCotizacion ? cotizado.cotizacion : null
  const cobro = resolverTotalCobro(totalLocal, facturaElectronica, cotizacion)
  const total = cobro.total

  /** Abre el turno sin diálogo (monto 0). Devuelve true si quedó abierto. */
  const handleAbrir = async (): Promise<boolean> => {
    if (soloLecturaSoporte) {
      showToast('Modo solo lectura: habilitá el modo escritura para abrir la caja.', 'info')
      return false
    }
    setSaving(true)
    try {
      const turnoData = await abrirTurnoAutomaticoPos(posService)
      if (!turnoData) {
        toastErrorConReporte('No se pudo abrir la caja. Intentá de nuevo.')
        return false
      }
      setTurno(turnoData)
      setStep('venta')
      return true
    } catch (err: unknown) {
      if (esLimitePlanPos(err)) {
        // H-36: todas las cajas del plan ya están abiertas. Aviso con enlace a «Tu plan» (si administra el plan).
        toast({
          message: mensajeErrorPos(err, 'Ya usas todas las cajas de tu plan.'),
          type: 'warning',
          accion: rutaTuPlan ? { label: 'Ver tu plan', onClick: () => navigate(rutaTuPlan) } : undefined,
        })
        return false
      }
      const recuperado = await turnoYaAbierto(err)
      if (recuperado) { setTurno(recuperado); setStep('venta'); return true }
      toastErrorConReporte(mensajeValidacionPos(err, t) || 'Error al abrir turno')
      return false
    } finally {
      setSaving(false)
    }
  }

  // La insignia "Turno activo" solo sale si el backend devolvió un turno real. La caja se abre sola al entrar
  // (sin preguntar con cuánto): solo si eso falla se muestra la pantalla de reintento.
  useEffect(() => {
    let vivo = true
    const init = async () => {
      try {
        const t = turnoDeRespuesta(await posService.getCajaActiva())
        if (!vivo) return
        if (t) { setTurno(t); setStep('venta'); return }
      } catch (err: unknown) {
        if (!vivo) return
        toastErrorConReporte(mensajeErrorPos(err) || 'No se pudo consultar el turno de caja')
        setStep('apertura')
        return
      }
      if (soloLecturaSoporte) { setStep('apertura'); return }
      const abierto = await handleAbrir()
      if (vivo && !abierto) setStep('apertura')
    }
    void init()
    return () => { vivo = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  /**
   * El turno se cerró desde el cierre de turno: queda «sin turno». La siguiente venta abre uno nuevo
   * sola con monto 0 (mismo camino que cuando el servidor dice que falta turno).
   */
  const turnoCerrado = () => setTurno(null)

  /** La venta o el QR dijeron "no hay turno": se vuelve a abrir solo; si no se puede, pantalla de reintento. */
  const volverAApertura = async () => {
    setTurno(null)
    const abierto = await handleAbrir()
    if (!abierto) setStep('apertura')
  }

  /** Cliente de la venta: el elegido, o el que se registra con los datos escritos (solo si escribieron algo). */
  const resolverClienteId = async (): Promise<Id | null> => {
    const r = await resolverClienteVentaPos({
      clienteElegidoId: cliente?.id,
      nuevo: clienteNuevoDesdeDatos(comprobante),
      puedeCrear: puedeCrearClienteCrmPos(userRole),
      crear: nuevo => crmService.crearCliente(nuevo as JsonBody) as Promise<{ id?: Id; nombre?: string } | null>,
    })
    if (r.creado) setCliente(r.creado)
    return r.clienteId
  }

  /** Receptor de la factura (solo con factura y datos completos); lo valida y guarda el backend (#1008). */
  const campoReceptor = () => {
    const receptor = receptorFacturaPos(comprobante)
    return receptor ? { receptorFactura: receptor } : {}
  }

  const handleQrCliente = async () => {
    if (cartItems.length === 0) return
    // QR para el cliente: SINPE; la tarjeta sale del método «Tarjeta» del cobro.
    await crearSesionQr('SINPE', ['SINPE'])
  }

  const handleConfirmarPago = async (payload: PayloadCobroPos) => {
    // SINPE y tarjeta se cobran por QR (el cliente paga en ONVO); solo el efectivo se registra directo.
    if (payload.metodoPago === 'SINPE' || payload.metodoPago === 'TARJETA') {
      await crearSesionQr(payload.metodoPago)
      return
    }

    setLoadingVenta(true)
    try {
      const ventaData = await posService.crearVenta({
        ...payload,
        descuentoGlobal: descuento,
        ...campoFactura(facturaElectronica),
        ...campoReceptor(),
        bodegaId,
        clienteId: await resolverClienteId(),
        items: cartItems.map(i => ({ productoId: i.id, cantidad: i.cantidad, precioUnitario: i.precio })),
      } as JsonBody) as PosVenta
      // Se anota lo recibido para que el ticket muestre Recibido y Vuelto (el servidor no lo devuelve).
      setReceipt(reciboConMontoRecibido(ventaData, payload))
      setCartItems([])
      setDescuento(0)
      limpiarComprobante()
      setCliente(null)
      setStep('recibo')
      showToast('Venta registrada', 'success')
    } catch (err: unknown) {
      if (esTurnoRequeridoPos(err)) { showToast(t('pos.apertura.reabierta'), 'info'); void volverAApertura(); return }
      toastErrorConReporte(mensajeValidacionPos(err, t, 'Error al procesar la venta'))
    } finally {
      setLoadingVenta(false)
    }
  }

  const crearSesionQr = async (metodoPago: string, metodosPago: string[] = [metodoPago]) => {
    // US-02: el cobro por QR no aplica el descuento (se le cobraría completo al cliente): ni se pide.
    if (descuento > 0) { showToast(t('pos.validacion.POS_QR_CON_DESCUENTO'), 'warning'); return }
    setLoadingVenta(true)
    try {
      const data = await posService.crearQrSesion({
        metodoPago,
        metodosPago,
        descuentoGlobal: descuento, // siempre 0 acá; el servidor responde 409 si llegara otra cosa
        ...campoFactura(facturaElectronica),
        ...campoReceptor(),
        bodegaId,
        clienteId: await resolverClienteId(),
        items: cartItems.map(i => ({
          productoId: i.id,
          cantidad: i.cantidad,
          precioUnitario: i.precio,
          nombre: i.nombre,
          imagen: i.imagen,
        })),
      } as JsonBody)
      const qr = qrDataDesdeRespuesta(data, total)
      if (!qr) {
        toastErrorConReporte('El servidor no devolvió el token del QR')
        return
      }
      setQrData(qr)
      setStep('qr')
    } catch (err: unknown) {
      if (esTurnoRequeridoPos(err)) { showToast(t('pos.apertura.reabierta'), 'info'); void volverAApertura(); return }
      toastErrorConReporte(mensajeValidacionPos(err, t, 'Error al generar QR'))
    } finally {
      setLoadingVenta(false)
    }
  }

  const handleQrConfirmSinpe = async (
    token: string | null,
    autoConfirmed: boolean,
    numeroPedido = '—',
    metodoFinal?: string,
  ) => {
    const receiptBase = armarReceiptQr(qrData, cartItems, autoConfirmed, numeroPedido, metodoFinal)

    if (autoConfirmed) {
      setReceipt(receiptBase)
      setQrData(null)
      setCartItems([])
      setDescuento(0)
      limpiarComprobante()
      setStep('recibo')
      const metodo = metodoFinal ?? qrData?.metodoPago
      showToast(
        metodo === 'SINPE' ? 'SINPE confirmado' : 'Pago con tarjeta confirmado',
        'success',
      )
      return
    }

    // P-01: SINPE solo se confirma por el webhook ONVO (succeeded + GET). La caja no confirma a mano;
    // el QR se actualiza solo cuando el backend marca la sesión como pagada.
    if (token) showToast('El pago SINPE se confirma solo cuando ONVO lo acredita', 'info')
  }

  const handleQrCancelar = async () => {
    if (qrData?.token) {
      try { await posService.cancelarQrSesion(qrData.token) } catch (err: unknown) { console.error(err) /* best-effort cleanup */ }
    }
    setQrData(null)
    setStep('cobro')
  }

  return {
    userName,
    userRole,
    step,
    setStep,
    turno,
    saving,
    cartItems,
    descuento,
    setDescuento,
    facturaElectronica,
    setFacturaElectronica,
    cliente,
    setCliente,
    comprobante,
    setComprobante,
    comprobanteListo: comprobanteListoPos(comprobante),
    receipt,
    qrData,
    loadingVenta,
    loadingConfirm,
    reportePendiente,
    limpiarReportePendiente,
    subtotal,
    total,
    impuestoCobro: cobro.impuesto,
    cotizacionPendiente: cobro.pendiente,
    agregarProducto,
    setCantidad,
    quitarItem,
    nuevaVenta,
    handleAbrir,
    turnoCerrado,
    handleQrCliente,
    handleConfirmarPago,
    handleQrConfirmSinpe,
    handleQrCancelar,
  }
}

export type AdminPOSController = ReturnType<typeof useAdminPOS>
