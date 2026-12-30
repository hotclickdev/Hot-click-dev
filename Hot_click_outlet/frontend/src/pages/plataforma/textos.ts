import { formatDateTime, formatMiles, formatPrice } from '@/utils/format'
import { montoPlanVisible } from '@/features/billing/montoPlan'
import { texto, type Fila } from './normalizar'
import type { TonoChip } from './piezas'

/* Textos de presentación de la consola: no cambian el dato, solo cómo se lee. */

export function cifra(valor: number | null | undefined): string {
  if (valor == null) return '—'
  return formatMiles(valor)
}

/** Texto y tono del chip para el estado de un negocio (solo presentación: el valor no cambia). */
export function estadoNegocio(estado: string): { texto: string; tono: TonoChip } {
  const clave = estado.trim().toUpperCase()
  if (clave === 'ACTIVO') return { texto: 'Activo', tono: 'ok' }
  if (clave === 'PENDIENTE_APROBACION' || clave === 'PENDIENTE') return { texto: 'Pendiente', tono: 'aviso' }
  if (clave === 'SUSPENDIDO') return { texto: 'Suspendido', tono: 'alerta' }
  if (clave === 'INACTIVO') return { texto: 'Inactivo', tono: 'alerta' }
  if (clave === 'RECHAZADO') return { texto: 'Rechazado', tono: 'alerta' }
  if (clave === 'TEMPORAL') return { texto: 'Temporal', tono: 'azul' }
  if (!clave) return { texto: '—', tono: 'neutro' }
  const legible = clave.split('_').join(' ').toLowerCase()
  return { texto: legible.charAt(0).toUpperCase() + legible.slice(1), tono: 'neutro' }
}

/** Catálogo de un negocio: visible, oculto por HotClick (el dueño no lo puede publicar) u oculto sin ese bloqueo (S-984-1). */
export function estadoCatalogo(fila: Fila): { texto: string; tono: TonoChip; ayuda: string } {
  if (fila.visibilidadPublica === true) {
    return { texto: 'Visible', tono: 'ok', ayuda: 'Si lo ocultás, el dueño no lo puede volver a publicar.' }
  }
  if (fila.ocultaPorPlataforma === true) {
    return { texto: 'Oculto por HotClick', tono: 'alerta', ayuda: 'El dueño no lo puede publicar hasta que lo mostrés.' }
  }
  return { texto: 'Oculto', tono: 'neutro', ayuda: 'El dueño lo puede publicar si su cuenta está activa y sin sanción.' }
}

/** Código en MAYÚSCULAS_CON_GUION como frase («LISTO_RETIRO» → «Listo retiro»); vacío → «—». */
function frase(codigo: string): string {
  const legible = codigo.trim().split('_').join(' ').toLowerCase()
  return legible ? legible.charAt(0).toUpperCase() + legible.slice(1) : '—'
}

const ESTADOS_PEDIDO: Record<string, string> = {
  PENDIENTE: 'Pago pendiente',
  PAGADO: 'Pagado',
  EN_PREPARACION: 'En preparación',
  LISTO_RETIRO: 'Listo para retirar',
  ENVIADO: 'Enviado',
  ENTREGADO: 'Entregado',
  CANCELADO: 'Cancelado',
}

/** Estado de un pedido en español (QA C-19: la consola mostraba «PENDIENTE», «LISTO_RETIRO»). */
export function estadoPedido(estado: string): string {
  return ESTADOS_PEDIDO[estado.trim().toUpperCase()] ?? frase(estado)
}

const EVENTOS_ACCESO: Record<string, string> = {
  LOGIN_SUCCESS: 'Inicio de sesión',
  LOGIN_FAILED: 'Inicio de sesión fallido',
  LOGIN_BLOCKED: 'Inicio de sesión bloqueado',
  LOGOUT: 'Cierre de sesión',
  PASSWORD_RESET_REQUEST: 'Pidió cambiar la contraseña',
  PASSWORD_RESET_SUCCESS: 'Contraseña restablecida',
  PASSWORD_CHANGED: 'Contraseña cambiada',
  TWO_FA_FAILED: 'Código de dos pasos fallido',
  OTP_SENT: 'Código enviado',
  OTP_VERIFIED: 'Código verificado',
  TOKEN_REJECTED: 'Sesión rechazada',
  TOKEN_EXPIRED: 'Sesión vencida',
  TOKEN_REFRESH: 'Sesión renovada',
  PERMISSION_DENIED: 'Permiso denegado',
  RATE_LIMIT_TRIGGERED: 'Demasiados intentos',
}

/** Evento de acceso legible (QA C-19: «LOGIN_SUCCESS», «TOKEN_EXPIRED», «RATE_LIMIT_TRIGGERED»). */
export function eventoAcceso(evento: string): string {
  return EVENTOS_ACCESO[evento.trim().toUpperCase()] ?? frase(evento)
}

/** Fecha y hora en es-CR («12 dic 2026, 07:31»); si no es una fecha, la deja como viene. */
export function fechaHora(valor: string): string {
  if (!valor) return ''
  const fecha = new Date(valor)
  return Number.isNaN(fecha.getTime()) ? valor : formatDateTime(fecha)
}

/**
 * Una fila de la cola de Pedidos tal como la lee la persona (QA C-19): número de pedido en vez del id interno,
 * fecha es-CR, estado en español y monto con ₡ y punto de miles. No cambia el dato, solo cómo se muestra.
 */
export function filaPedidoCola(fila: Fila): { titulo: string; fecha: string; estado: string; monto: string } {
  const numero = texto(fila.numeroPedido, texto(fila.numero, texto(fila.id)))
  const total = texto(fila.totalPedido, texto(fila.total))
  return {
    titulo: texto(fila.cliente, texto(fila.nombreCliente, `Pedido ${numero}`)),
    fecha: fechaHora(texto(fila.fechaPedido, texto(fila.fecha))) || 'Sin hora',
    estado: estadoPedido(texto(fila.estadoPedido, texto(fila.estado))),
    monto: total ? formatPrice(total) : '',
  }
}

/** Nombre legible del plan (EMPRENDEDOR, PYME, NEGOCIO_PLUS); si no lo conoce, lo deja como viene. */
export function textoPlan(plan: string): string {
  const clave = plan.trim().toUpperCase()
  if (clave === 'EMPRENDEDOR') return 'Emprendedor'
  if (clave === 'PYME') return 'PyME'
  if (clave === 'NEGOCIO_PLUS' || clave === 'NEGOCIOPLUS') return 'Negocio Plus'
  return plan
}

/** F3a-001: mensualidad vigente de un plan de GET /billing/planes (`precioUsd` + `moneda`, misma regla que la página pública). */
export function mensualidadPlan(fila: Fila): string {
  return montoPlanVisible(fila as { precioUsd?: unknown; moneda?: string }) ?? '—'
}
