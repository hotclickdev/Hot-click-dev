import { trasCargaInactiva } from '@/app/swUpdate'

/**
 * Fachada liviana de Sentry: el SDK no va en el JS inicial. Se baja después de la primera carga o apenas aparece un
 * error; los errores previos quedan en cola y se envían al iniciar. Sin `VITE_SENTRY_DSN` nunca se baja.
 */
type ClienteSentry = typeof import('@/utils/sentryClient')
type Identidad = Parameters<ClienteSentry['syncSentryUser']>[0]
type Contexto = Parameters<ClienteSentry['capturarExcepcion']>[1]

/** Tope de errores en cola: un bucle de errores antes de tener el SDK no debe llenar la memoria. */
const MAX_EN_COLA = 20

let carga: Promise<ClienteSentry | null> | null = null
let identidad: Identidad | null = null
let tempranos: Array<[unknown, Contexto]> = []

const hayDsn = () => Boolean(String(import.meta.env.VITE_SENTRY_DSN ?? '').trim())

function alErrorGlobal(e: Event) {
  const rechazo = e.type === 'unhandledrejection'
  const error: unknown = rechazo ? (e as PromiseRejectionEvent).reason : (e as ErrorEvent).error
  if (error == null || tempranos.length >= MAX_EN_COLA) return
  tempranos.push([error, { mechanism: { handled: false, type: rechazo ? 'onunhandledrejection' : 'onerror' } }])
  void cargarSentry()
}

function escucharTempranos() {
  globalThis.addEventListener?.('error', alErrorGlobal)
  globalThis.addEventListener?.('unhandledrejection', alErrorGlobal)
}

function dejarDeEscuchar() {
  globalThis.removeEventListener?.('error', alErrorGlobal)
  globalThis.removeEventListener?.('unhandledrejection', alErrorGlobal)
}

function cargarSentry(): Promise<ClienteSentry | null> {
  carga ??= import('@/utils/sentryClient').then((cliente) => {
    // Desde acá los errores globales los toma el propio SDK.
    dejarDeEscuchar()
    cliente.initSentry()
    if (identidad) cliente.syncSentryUser(identidad)
    for (const [error, contexto] of tempranos) cliente.capturarExcepcion(error, contexto)
    tempranos = []
    return cliente
  }, () => {
    carga = null // sin red o bloqueado: se reintenta con el próximo error
    return null
  })
  return carga
}

/** Programa la carga del SDK. Devuelve false (y no baja nada) si no hay DSN. */
export function initSentry(programar: (fn: () => void) => void = trasCargaInactiva): boolean {
  if (!hayDsn()) return false
  escucharTempranos()
  programar(() => { void cargarSentry() })
  return true
}

/** Usuario actual. Antes de tener el SDK se guarda el último y se aplica al iniciar. */
export function syncSentryUser(nueva: Identidad = {}) {
  if (!hayDsn()) return
  identidad = nueva
  if (carga) void carga.then((cliente) => cliente?.syncSentryUser(nueva))
}

export function capturarExcepcion(error: unknown, contexto?: Contexto) {
  if (!hayDsn()) return
  void cargarSentry().then((cliente) => cliente?.capturarExcepcion(error, contexto))
}
