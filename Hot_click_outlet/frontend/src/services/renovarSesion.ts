import axios from 'axios'
import useAuthStore from '@/store/authStore'
import { esCierrePorOtroDispositivo, guardarAvisoOtroDispositivo } from '@/utils/avisoSesionCerrada'

let enCurso: Promise<string | undefined> | null = null

const pedir = async () => {
  const { data } = await axios.post<{ accessToken?: string }>('/api/auth/refresh', {}, { withCredentials: true, timeout: 15000 })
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
  const antes = useAuthStore.getState().token
  // Si mientras tanto se cerró o cambió la sesión, la respuesta ya no aplica.
  const sigueIgual = () => useAuthStore.getState().token === antes
  try {
    const nuevo = await renovarAccessToken()
    if (nuevo && sigueIgual()) useAuthStore.getState().updateAccessToken(nuevo)
  } catch (error) {
    if (!esRechazoDeRenovacion(error) || !sigueIgual()) return
    if (esCierrePorOtroDispositivo(error)) guardarAvisoOtroDispositivo()
    useAuthStore.getState().logout()
  }
}
