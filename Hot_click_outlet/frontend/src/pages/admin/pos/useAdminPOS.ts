import { useState, useEffect, useCallback } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useRutaPanel from '@/app/useRutaPanel'
import { posService } from '@/services/posService'
import { campoFactura } from '@/components/facturacion/facturaElectronica'
import { normalizarCotizacion, resolverTotalCobro, type CotizacionPos } from './cotizacionPos'
import { limitarDescuentoPos } from './cobroPos'
import { reciboConMontoRecibido } from './reciboPos'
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
  const { bodegaId } = usePosStore()

  const [step, setStep]   = useState<PosStep>('loading')
  const [turno, setTurno] = useState<PosTurno | null>(null)
  const [saving, setSaving] = useState(false)

  const [cartItems, setCartItems]   = useState<ItemCarritoPos[]>([])
  const [descuentoPedido, setDescuento] = useState(0)
  // M4: factura electrónica para el cliente (en régimen simplificado suma el IVA al cobro).
  const [facturaElectronica, setFacturaElectronica] = useState(false)
  const [cliente, setCliente]       = useState<ClienteSeleccionadoPos>(null) // { id, nombre } | null = mostrador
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

  // La insignia "Turno activo" solo sale si el backend devolvió un turno real. Sin turno se pide abrir caja
  // con monto inicial: no se abre solo (antes un sobre con data null contaba como turno y la venta daba 400).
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
      }
      if (vivo) setStep('apertura')
    }
    void init()
    return () => { vivo = false }
  }, [])

  /** La venta o el QR dijeron "no hay turno": se suelta el turno local y se vuelve a pedir la apertura. */
  const volverAApertura = () => {
    setTurno(null)
    setStep('apertura')
  }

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

  const setPrecio = (id: Id | undefined, val: string) => {
    const n = Number.parseInt(String(val).replace(/\D/g, ''))
    if (!Number.isNaN(n)) setCartItems(prev => prev.map(i => i.id === id ? { ...i, precio: n } : i))
  }

  const quitarItem = (id: Id | undefined) => setCartItems(prev => prev.filter(i => i.id !== id))

  const nuevaVenta = () => {
    setCartItems([])
    setDescuento(0)
    setFacturaElectronica(false)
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

  const handleAbrir = async (montoInicial: number) => {
    setSaving(true)
    try {
      // posService ya hace .then(r => r.data)
      const turnoData = turnoDeRespuesta(await posService.abrirCaja({ montoInicial } as JsonBody))
      if (!turnoData) {
        toastErrorConReporte('No se pudo abrir la caja. Intentá de nuevo.')
        return
      }
      setTurno(turnoData)
      setStep('venta')
    } catch (err: unknown) {
      if (esLimitePlanPos(err)) {
        // H-36: todas las cajas del plan ya están abiertas. Aviso con enlace a «Tu plan» (si administra el plan).
        toast({
          message: mensajeErrorPos(err, 'Ya usas todas las cajas de tu plan.'),
          type: 'warning',
          accion: rutaTuPlan ? { label: 'Ver tu plan', onClick: () => navigate(rutaTuPlan) } : undefined,
        })
        return
      }
      const recuperado = await turnoYaAbierto(err)
      if (recuperado) { setTurno(recuperado); setStep('venta'); return }
      toastErrorConReporte(mensajeValidacionPos(err, t) || 'Error al abrir turno')
    } finally {
      setSaving(false)
    }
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
        bodegaId,
        clienteId: cliente?.id ?? null,
        items: cartItems.map(i => ({ productoId: i.id, cantidad: i.cantidad, precioUnitario: i.precio })),
      } as JsonBody) as PosVenta
      // Se anota lo recibido para que el ticket muestre Recibido y Vuelto (el servidor no lo devuelve).
      setReceipt(reciboConMontoRecibido(ventaData, payload))
      setCartItems([])
      setDescuento(0)
      setFacturaElectronica(false)
      setCliente(null)
      setStep('recibo')
      showToast('Venta registrada', 'success')
    } catch (err: unknown) {
      if (esTurnoRequeridoPos(err)) { showToast(mensajeErrorPos(err), 'error'); volverAApertura(); return }
      toastErrorConReporte(mensajeValidacionPos(err, t, 'Error al procesar la venta'))
    } finally {
      setLoadingVenta(false)
    }
  }

  const crearSesionQr = async (metodoPago: string, metodosPago: string[] = [metodoPago]) => {
    setLoadingVenta(true)
    try {
      const data = await posService.crearQrSesion({
        metodoPago,
        metodosPago,
        ...campoFactura(facturaElectronica),
        bodegaId,
        clienteId: cliente?.id ?? null,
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
      if (esTurnoRequeridoPos(err)) { showToast(mensajeErrorPos(err), 'error'); volverAApertura(); return }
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
      setFacturaElectronica(false)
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
    setPrecio,
    quitarItem,
    nuevaVenta,
    handleAbrir,
    handleQrCliente,
    handleConfirmarPago,
    handleQrConfirmSinpe,
    handleQrCancelar,
  }
}

export type AdminPOSController = ReturnType<typeof useAdminPOS>
