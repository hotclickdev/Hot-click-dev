import { formatMiles } from '@/utils/format'
import { formatTelefonoCR } from '@/utils/telefono'
import type { MetodoQr, QrPagoInfo } from './posPagoTypes'

export function formatColones(monto: number | undefined | null): string {
  return formatMiles(Math.max(0, monto ?? 0))
}

export function nombreItem(item: { nombre?: string; nombreProducto?: string }): string {
  return item.nombre ?? item.nombreProducto ?? 'Producto'
}

export function inicialesProducto(nombre: string): string {
  const palabras = nombre.trim().split(/\s+/).filter(Boolean).slice(0, 2)
  if (palabras.length === 0) return '?'
  return palabras.map((palabra) => palabra.charAt(0).toUpperCase()).join('')
}

export function tituloYCodigo(nombre: string): { titulo: string; codigo: string | null } {
  const match = nombre.match(/^(.*)\s*\(([^)]+)\)\s*$/)
  if (!match) return { titulo: nombre, codigo: null }
  return { titulo: match[1].trim(), codigo: match[2].trim() }
}

/** Número SINPE sin el prefijo del país (`+506 0000-0001` -> `0000-0001`), con el formato único `0000-0001`. */
export function sinpeNumeroVisible(numero: string | undefined | null): string {
  return formatTelefonoCR(numero)
}

/** Tipos y formato de identificación SINPE ONVO: misma regla que el backend. */
export {
  TIPOS_IDENTIFICACION_SINPE as TIPOS_IDENTIFICACION,
  identificacionSinpeValida,
  normalizarNumeroSinpe,
} from '@/utils/sinpeOnvo'

const METODOS_QR: readonly MetodoQr[] = ['SINPE', 'TARJETA']

function esMetodoQr(valor: unknown): valor is MetodoQr {
  return typeof valor === 'string' && (METODOS_QR as readonly string[]).includes(valor)
}

/**
 * Métodos que la caja habilitó para este cobro, sin repetir. Las sesiones
 * anteriores a la elección del cliente solo traen `metodoPago`.
 */
export function metodosDisponibles(info: Pick<QrPagoInfo, 'metodoPago' | 'metodosHabilitados'> | null | undefined): MetodoQr[] {
  const lista: MetodoQr[] = []
  for (const m of info?.metodosHabilitados ?? []) {
    if (esMetodoQr(m) && !lista.includes(m)) lista.push(m)
  }
  const principal = info?.metodoPago
  if (lista.length === 0 && esMetodoQr(principal)) lista.push(principal)
  return lista
}

/** Método marcado al abrir: el elegido por el cliente, o el principal de la caja si está habilitado. */
export function metodoActivo(disponibles: MetodoQr[], principal: string | undefined, elegido: MetodoQr | null): MetodoQr | null {
  if (elegido && disponibles.includes(elegido)) return elegido
  if (esMetodoQr(principal) && disponibles.includes(principal)) return principal
  return disponibles[0] ?? null
}

/** Fecha del comprobante (`2026-10-02T15:30` del servidor, hora de Costa Rica) como `02/10/2026 15:30`. */
export function fechaComprobante(iso: string | null | undefined): string {
  const m = iso?.match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/)
  if (!m) return ''
  return `${m[3]}/${m[2]}/${m[1]} ${m[4]}:${m[5]}`
}

/** Formato de correo que acepta el recibo; la regla final la aplica el servidor. */
export function correoValido(correo: string): boolean {
  const limpio = correo.trim()
  return limpio.length <= 150 && /^[^@\s<>"',;]{1,64}@[a-z0-9-]{1,63}(?:\.[a-z0-9-]{1,63}){1,4}$/i.test(limpio)
}

/** Qué mostrar cuando el envío del recibo falla, según la respuesta del servidor. */
export function falloRecibo(error: unknown): 'invalido' | 'yaEnviado' | 'error' {
  const r = (error as { response?: { status?: number; data?: { estado?: string } } } | null)?.response
  if (r?.status === 400) return 'invalido'
  return r?.data?.estado === 'YA_ENVIADO' ? 'yaEnviado' : 'error'
}

/**
 * Minutos que dura un cobro por QR si la respuesta no los trae (la vista «vencido» puede
 * llegar sin info). Debe ser igual a `PosQrSessionService.VIGENCIA_MINUTOS`; lo vigila
 * `PosQrVigenciaTest` en el backend.
 */
export const VIGENCIA_QR_MINUTOS = 30
