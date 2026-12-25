import type { Id } from '@/types/api'
import { formatMiles } from '@/utils/format'
import { MAX_LINEAS_CARRITO, MENSAJE_MAX_LINEAS_CARRITO } from '@/store/cartStore'

export type DenominacionPos = {
  v: number
  label: string
  /** Color del billete: solo borde y fondo. Como texto no llega a AA (₡100 daba 1,38:1). */
  color: string
  bg: string
}

export const DENOM: DenominacionPos[] = [
  { v: 50000, label: '₡50.000', color: '#c0392b', bg: 'rgba(192,57,43,0.15)' },
  { v: 20000, label: '₡20.000', color: '#27ae60', bg: 'rgba(39,174,96,0.15)'  },
  { v: 10000, label: '₡10.000', color: '#e67e22', bg: 'rgba(230,126,34,0.15)' },
  { v:  5000, label: '₡5.000',  color: '#2980b9', bg: 'rgba(41,128,185,0.15)' },
  { v:  2000, label: '₡2.000',  color: '#8e44ad', bg: 'rgba(142,68,173,0.15)' },
  { v:  1000, label: '₡1.000',  color: '#795548', bg: 'rgba(121,85,72,0.15)'  },
  { v:   500, label: '₡500',    color: '#9e9e9e', bg: 'rgba(158,158,158,0.15)'},
  { v:   100, label: '₡100',    color: '#ffc107', bg: 'rgba(255,193,7,0.15)'  },
  { v:    50, label: '₡50',     color: '#ffc107', bg: 'rgba(255,193,7,0.12)'  },
]

export const METODOS = [
  { id: 'EFECTIVO', label: 'Efectivo',    iconId: 'efectivo', color: '#34d399', desc: 'Pago en mano' },
  { id: 'SINPE',    label: 'SINPE Móvil', iconId: 'sinpe',    color: '#6490EA', desc: 'Pago instantáneo' },
  { id: 'TARJETA',  label: 'Tarjeta',     iconId: 'tarjeta',  color: '#7aa3ff', desc: 'QR a la pasarela' },
]

export type PosStep = 'loading' | 'apertura' | 'venta' | 'cobro' | 'qr' | 'recibo'

export type ItemCarritoPos = {
  id: Id | undefined
  nombre: string | undefined
  imagen: string | null
  precio: number | undefined
  precioOriginal: number | undefined
  stockActual: number
  cantidad: number
}

/** Producto que entra al carrito POS (API cruda o `Producto` normalizado). */
export type ProductoEntradaCarrito = {
  id?: Id
  idProducto?: Id
  nombreProducto?: string
  nombre?: string
  imagenPrincipalUrl?: string | null
  precioEfectivo?: number
  precioVenta?: number
  stockActual?: number
}

export type ClientePos = {
  id: Id
  nombre?: string
  correo?: string
  apellidoPaterno?: string
  telefono?: string
  segmento?: string
  puntosFidelidad?: number
}

export type ClienteSeleccionadoPos = {
  id: Id
  nombre: string
} | null

export type PosTurno = {
  id?: Id
  montoInicial?: number
  totalEfectivo?: number
  totalSinpe?: number
  totalTarjeta?: number
  totalTransferencia?: number
  numTransacciones?: number
  data?: PosTurno | null
}

export type PosCierre = {
  diferencia?: number
  montoDeclarado?: number
  data?: PosCierre
}

export type PosQrData = {
  token: string
  metodoPago: string
  /** Métodos entre los que elige el cliente al escanear (V147); uno solo = fijo. */
  metodosHabilitados: string[]
  total: number
  sinpeNumero: string
}

function registroQr(data: unknown): Record<string, unknown> | null {
  if (!data || typeof data !== 'object') return null
  const obj = data as Record<string, unknown>
  if (typeof obj.token === 'string' && obj.token) return obj
  const inner = obj.data
  if (inner && typeof inner === 'object') {
    const nested = inner as Record<string, unknown>
    if (typeof nested.token === 'string' && nested.token) return nested
  }
  return null
}

/**
 * El interceptor de Axios suele unwrappear ResponseDTO; si no, el token viene en data.data.
 */
export function qrDataDesdeRespuesta(data: unknown, totalFallback: number): PosQrData | null {
  const inner = registroQr(data)
  if (!inner) return null
  const totalRaw = inner.total
  const total = typeof totalRaw === 'number' ? totalRaw : totalFallback
  return {
    token: inner.token as string,
    metodoPago: typeof inner.metodoPago === 'string' ? inner.metodoPago : 'TARJETA',
    metodosHabilitados: Array.isArray(inner.metodosHabilitados)
      ? inner.metodosHabilitados.filter((m): m is string => typeof m === 'string')
      : [],
    total,
    sinpeNumero: typeof inner.sinpeNumero === 'string' ? inner.sinpeNumero : '',
  }
}

/** M1 (PR 927): el servidor marcó un cobro recibido sin venta (fuera de plazo o sin stock): hay que devolverlo. */
export function hayReembolsoPendiente(res: { estado?: string; reembolsoPendiente?: boolean } | undefined): boolean {
  return res?.reembolsoPendiente === true || res?.estado === 'REEMBOLSO_PENDIENTE'
}

export function enlacePagoPosQr(token: string) {
  // Preferir URL pública (celular no puede abrir localhost del cajero).
  const publica = (import.meta.env.VITE_PUBLIC_APP_URL as string | undefined)?.replace(/\/$/, '')
  const base = publica && /^https?:\/\//.test(publica)
    ? publica
    : globalThis.location.origin
  return `${base}/pos/pago/${token}`
}

export type PosVentaItem = {
  producto?: { nombreProducto?: string }
  nombre?: string
  cantidad?: number
  subtotalItem?: number
}

export type PosVenta = {
  id?: Id
  numeroPedido?: string
  fechaPedido?: string
  metodoPago?: string
  totalPedido?: number
  descuentoTotal?: number
  /** IVA que sumó el servidor (factura en régimen simplificado). */
  aplicaImpuesto?: boolean
  montoImpuesto?: number
  /** Efectivo que entregó el cliente: no viene del servidor, lo agrega la caja al registrar la venta. */
  montoRecibido?: number | null
  items?: PosVentaItem[]
  usuarioFinal?: { id?: number; nombre?: string }
  data?: PosVenta[] | PosVenta
}

export type PayloadCobroPos = {
  metodoPago: string
  montoRecibido: number | null
}

type AxiosErrorBody = {
  response?: { data?: { message?: unknown; error?: unknown; data?: unknown }; status?: number }
}

/** Código estable que el backend manda cuando se vende sin un turno de caja abierto. */
export const CODIGO_POS_TURNO_REQUERIDO = 'POS_TURNO_REQUERIDO'

/**
 * El backend responde siempre con el sobre `{ success, message, data }`; `posService` solo quita el de axios.
 * Devuelve el turno real (`data`) o null si no hay turno abierto. Un sobre con `data: null` NO es un turno.
 */
export function turnoDeRespuesta(res: unknown): PosTurno | null {
  if (!res || typeof res !== 'object') return null
  const sobre = res as { data?: unknown; success?: unknown; id?: unknown }
  if ('data' in sobre || 'success' in sobre) {
    const interno = sobre.data
    return interno && typeof interno === 'object' && (interno as PosTurno).id != null ? (interno as PosTurno) : null
  }
  return sobre.id != null ? (res as PosTurno) : null
}

/** true si el error de una venta/QR significa "no hay turno abierto": hay que mandar a abrir caja. */
export function esTurnoRequeridoPos(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const body = (err as AxiosErrorBody).response?.data
  const inner = body?.data
  if (inner && typeof inner === 'object' && (inner as { codigo?: unknown }).codigo === CODIGO_POS_TURNO_REQUERIDO) return true
  return typeof body?.message === 'string' && body.message.startsWith('Abrí caja antes de vender')
}

/**
 * Formatea un monto POS sin prefijo ₡ (para inputs y plantillas que ya ponen ₡).
 */
export function formatMontoPos(n: number | null | undefined) {
  return formatMiles(Math.round(n ?? 0))
}

/** Exacto primero, luego billetes redondeados hacia arriba (máx. 4 extra). */
export function sugerirMontos(total: number) {
  const exacto = Math.round(total)
  const bases = [1000, 2000, 5000, 10000, 20000, 50000]
  const out: number[] = [exacto]
  for (const b of bases) {
    const s = Math.ceil(exacto / b) * b
    if (s >= exacto && !out.includes(s) && out.length < 5) out.push(s)
  }
  return out
}

export function descomponer(monto: number) {
  const r: (DenominacionPos & { q: number })[] = []; let rest = Math.round(monto)
  for (const d of DENOM) {
    if (rest >= d.v) { const q = Math.floor(rest / d.v); r.push({ ...d, q }); rest -= q * d.v }
  }
  return r
}

/** Tope del POS: alias de las constantes compartidas del carrito web (PaymentCheckoutRequest.MAX_ITEMS en backend). */
export const MAX_LINEAS_POS = MAX_LINEAS_CARRITO
export const MENSAJE_MAX_LINEAS_POS = MENSAJE_MAX_LINEAS_CARRITO

/** true si agregar este producto crearía una línea nueva por encima del tope. */
export function excedeTopeLineasPos(prev: ItemCarritoPos[], producto: ProductoEntradaCarrito): boolean {
  const id = producto.id ?? producto.idProducto
  return !prev.some(i => i.id === id) && prev.length >= MAX_LINEAS_POS
}

/**
 * Agrega un producto al carrito POS o incrementa cantidad si ya está.
 * Si es una línea nueva y ya hay MAX_LINEAS_POS, devuelve el carrito sin cambios.
 */
export function agregarProductoAlCarrito(prev: ItemCarritoPos[], producto: ProductoEntradaCarrito): ItemCarritoPos[] {
  const id = producto.id ?? producto.idProducto
  const ex = prev.find(i => i.id === id)
  if (ex) return prev.map(i => i.id === id ? { ...i, cantidad: i.cantidad + 1 } : i)
  if (excedeTopeLineasPos(prev, producto)) return prev
  return [...prev, {
    id,
    nombre:        producto.nombreProducto ?? producto.nombre,
    imagen:        producto.imagenPrincipalUrl ?? null,
    precio:        producto.precioEfectivo ?? producto.precioVenta,
    precioOriginal: producto.precioEfectivo ?? producto.precioVenta,
    stockActual:   producto.stockActual ?? 0,
    cantidad:      1,
  }]
}

export function mensajeErrorPos(err: unknown, fallback = ''): string {
  if (!err || typeof err !== 'object') return fallback
  const body = (err as AxiosErrorBody).response?.data
  const message = body?.message
  if (typeof message === 'string' && message) return message
  const error = body?.error
  if (typeof error === 'string' && error) return error
  return fallback
}

/** Códigos de validación de entradas de la caja (F2-03/04/05/07). El servidor manda `data.codigo`; el texto sale de i18n. */
export const CODIGOS_VALIDACION_POS = [
  'POS_MONTO_INICIAL_INVALIDO',
  'POS_MONTO_DECLARADO_INVALIDO',
  'POS_MONTO_RECIBIDO_INVALIDO',
  'POS_MONTO_RECIBIDO_INSUFICIENTE',
  'POS_DESCUENTO_INVALIDO',
  'POS_NOTAS_INVALIDAS',
  'POS_CLIENTE_INVALIDO',
  'POS_CLIENTE_TELEFONO_INVALIDO',
  'POS_CLIENTE_CORREO_INVALIDO',
] as const

export function codigoValidacionPos(err: unknown): string | null {
  if (!err || typeof err !== 'object') return null
  const inner = (err as AxiosErrorBody).response?.data?.data
  const codigo = inner && typeof inner === 'object' ? (inner as { codigo?: unknown }).codigo : undefined
  return typeof codigo === 'string' && (CODIGOS_VALIDACION_POS as readonly string[]).includes(codigo) ? codigo : null
}

/**
 * Mensaje claro y traducido (es/en/pt) de un rechazo de validación del servidor; si el error no trae un código
 * conocido, cae al texto del servidor o al respaldo.
 */
export function mensajeValidacionPos(
  err: unknown,
  t: (clave: string, opciones?: Record<string, unknown>) => string,
  fallback = '',
): string {
  const codigo = codigoValidacionPos(err)
  if (!codigo) return mensajeErrorPos(err, fallback)
  const datos = ((err as AxiosErrorBody).response?.data?.data ?? {}) as Record<string, unknown>
  const num = (v: unknown) => (typeof v === 'number' ? formatMiles(v) : '')
  return t(`pos.validacion.${codigo}`, {
    maxFondo: formatMiles(10_000_000),
    maxDeclarado: formatMiles(1_000_000_000),
    recibido: num(datos.recibido),
    total: num(datos.total),
  })
}

export function statusErrorPos(err: unknown): number | undefined {
  if (!err || typeof err !== 'object' || !('response' in err)) return undefined
  return (err as AxiosErrorBody).response?.status
}

/** H-36: el servidor rechazó por un límite del plan (p. ej. todas las cajas del plan ya están abiertas). */
export function esLimitePlanPos(err: unknown): boolean {
  if (statusErrorPos(err) !== 403) return false
  return (err as AxiosErrorBody).response?.data?.error === 'LIMIT_REACHED'
}

const PANELES_CON_PLAN = new Set(['/emprendedor', '/pyme', '/negocio-plus'])

/**
 * «Tu plan» del panel del negocio (`/pyme/plan`, `/negocio-plus/plan`, `/emprendedor/plan`).
 * Sin enlace para quien no administra el plan (cajero en `/caja`, plataforma en `/admin`).
 */
export function rutaTuPlanPos(rutaPanel: string): string | null {
  return PANELES_CON_PLAN.has(rutaPanel) ? `${rutaPanel}/plan` : null
}
