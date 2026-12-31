import axios from 'axios'
import useAuthStore from '@/store/authStore'
import type { AuthPersistido } from '@/types/auth'
import { isTokenAlive } from '@/utils/authToken'
import { esCierrePorOtroDispositivo, guardarAvisoOtroDispositivo } from '@/utils/avisoSesionCerrada'

/** Lo que hay en localStorage, compartido por todas las pestañas: de acá sale el token de cada petición. */
export function getStored(): AuthPersistido {
  try {
    const raw = localStorage.getItem('hotclick-auth')
    const parsed = raw ? JSON.parse(raw) as { state?: AuthPersistido } : null
    return parsed?.state ?? {}
  } catch { return {} }
}

/**
 * Otra pestaña pudo cambiar la sesión (soporte, otra cuenta, cierre) y la memoria de esta no se entera sola.
 * Si difieren, relee el store y devuelve true: quien llama no debe escribir ni cerrar nada con lo que traía.
 */
export function sincronizarSesion(): boolean {
  const { persist } = useAuthStore
  if (!persist || (getStored().token ?? null) === useAuthStore.getState().token) return false
  void persist.rehydrate()
  return true
}

let enCurso: Promise<string | undefined> | null = null

const pedir = async () => {
  // Límite holgado: cortar una rotación que el servidor ya hizo deja un refresh revocado y cierra todas las sesiones.
  const { data } = await axios.post<{ accessToken?: string }>('/api/auth/refresh', {}, { withCredentials: true, timeout: 60000 })
  return data?.accessToken
}

/**
 * Una sola renovación a la vez (también entre pestañas, con Web Locks): el refresh rota y el servidor
 * trata un refresh reutilizado como robo y cierra todas las sesiones.
 */
export function renovarAccessToken(): Promise<string | undefined> {
  enCurso ??= Promise.resolve(globalThis.navigator?.locks ? navigator.locks.request('hotclick-refresh', pedir) : pedir())
    .finally(() => { enCurso = null })
  return enCurso
}

/** Un rechazo del servidor (400 sin cookie, 401, 403) cierra la sesión; red caída, 5xx o 429 no borran nada. */
export function esRechazoDeRenovacion(error: unknown): boolean {
  const status = (error as { response?: { status?: number } })?.response?.status
  return status !== undefined && status < 500 && status !== 429
}

/** Renueva la sesión guardada antes de que una guarda de ruta decida. Nunca lanza. */
export async function renovarSesionGuardada(): Promise<void> {
  if (sincronizarSesion() && isTokenAlive(useAuthStore.getState().token)) return
  const { token: antes, impersonando: eraSoporte } = useAuthStore.getState()
  if (!antes) return
  // Si mientras tanto se cerró o cambió la sesión (acá o en otra pestaña), la respuesta ya no aplica.
  const sigueIgual = () => !sincronizarSesion() && useAuthStore.getState().token === antes
  try {
    const nuevo = await renovarAccessToken()
    if (!nuevo || !sigueIgual()) return
    useAuthStore.getState().updateAccessToken(nuevo)
    // Soporte vencido: la cookie es del ADMIN; mismo destino que cuando lo detecta el interceptor.
    if (eraSoporte) globalThis.location.href = '/plataforma'
  } catch (error) {
    if (!esRechazoDeRenovacion(error) || !sigueIgual()) return
    if (esCierrePorOtroDispositivo(error)) guardarAvisoOtroDispositivo()
    useAuthStore.getState().logout()
  }
}
