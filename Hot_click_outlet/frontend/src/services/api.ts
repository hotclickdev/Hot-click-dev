import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios'
import useAuthStore from '@/store/authStore'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import type { AuthPersistido } from '@/types/auth'
import type { ResponseDTO } from '@/types/api'
import { limpiarDatosCompra } from '@/utils/limpiarDatosCompra'
import { esTokenSoporte } from '@/utils/sesionSoporte'
import { quitarContentTypeSiFormData } from './apiMultipart'
import { esCierrePorOtroDispositivo, guardarAvisoOtroDispositivo } from '@/utils/avisoSesionCerrada'
import { esErrorSuscripcionImpaga, useSuspensionStore } from '@/features/suspension/suspensionImpaga'
import { emitirAviso } from '@/utils/avisosGlobales'
import { esErrorSoloLecturaImpersonacion, mensajeAvisoSoloLecturaImpersonacion } from '@/utils/avisoSoloLecturaImpersonacion'

type RetryConfig = InternalAxiosRequestConfig & { _retry?: boolean }

/**
 * Un 401 de /auth/2fa/*, /auth/elevar/* y /auth/webauthn/register/* es de credenciales (contraseña o código incorrecto), no de un access token vencido:
 * reintentar con refresh cuenta el intento dos veces contra el tope del backend y, si el refresh falla,
 * cierra la sesión por un simple error de tipeo.
 */
export function esRutaDosFactores(url?: string): boolean {
  return /\/auth\/(2fa|elevar|webauthn\/register)(\/|$|\?)/.test(url ?? '')
}

const api = axios.create({
  baseURL: '/api',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
  withCredentials: true, // cookie HttpOnly hotclick_refresh en /api/auth/refresh
})

const getStored = (): AuthPersistido => {
  try {
    const raw = localStorage.getItem('hotclick-auth')
    const parsed = raw ? JSON.parse(raw) as { state?: AuthPersistido } : null
    return parsed?.state ?? {}
  } catch { return {} }
}

// Adjunta access token a cada request
api.interceptors.request.use((config) => {
  const { token } = getStored()
  if (token) config.headers.Authorization = `Bearer ${token}`
  quitarContentTypeSiFormData(config.headers, config.data)
  return config
})

// Auto-unwrap ResponseDTO { success, message, data }
// Responses sin ese shape (AuthResponse, Maps) pasan sin cambios
api.interceptors.response.use(
  (response) => {
    const d = response.data as ResponseDTO<unknown> | unknown
    if (d && typeof d === 'object' && 'success' in d && 'data' in d) {
      const envelope = d as ResponseDTO<unknown>
      if (envelope.data !== undefined && envelope.data !== null) {
        response.data = envelope.data
      }
      // El unwrap pierde el texto del servidor; se conserva para quien necesite explicarlo (ej. producto pausado).
      if (typeof envelope.message === 'string') {
        (response as { mensajeServidor?: string }).mensajeServidor = envelope.message
      }
    }
    return response
  },
  async (error: AxiosError<{ accessToken?: string }>) => {
    const status   = error.response?.status
    const original = error.config as RetryConfig | undefined

    // Soporte vencido: la cookie es del ADMIN, así que renovar repetiría la petición fuera del negocio visto y sin su auditoría.
    // Solo un 401 con el token de soporte actual cierra la impersonación: un 401 de una
    // petición del ADMIN en vuelo, o de 2FA/elevar, no debe expulsar de «Ver como el negocio».
    if (
      status === 401 &&
      useAuthStore.getState().impersonando &&
      !esRutaDosFactores(original?.url) &&
      original?.headers?.Authorization === `Bearer ${useAuthStore.getState().token}`
    ) {
      useAuthStore.getState().salirImpersonacion()
      globalThis.location.href = '/plataforma'
      return Promise.reject(error)
    }
    if (status === 401 && esTokenSoporte(original?.headers?.Authorization)) {
      return Promise.reject(error)
    }

    // Renueva el access token con la cookie HttpOnly (no localStorage).
    // Mientras se impersona, la cookie es del ADMIN: solo una petición con el token de soporte
    // debe renovar (una del ADMIN en vuelo no renueva ni cierra la sesión de soporte).
    if (
      status === 401 &&
      original &&
      !original._retry &&
      !esRutaDosFactores(original.url) &&
      !(useAuthStore.getState().impersonando && !esTokenSoporte(original?.headers?.Authorization))
    ) {
      original._retry = true
      const stored = getStored()
      const hadSession = !!stored.token

      try {
        const { data } = await axios.post<{ accessToken?: string }>(
          '/api/auth/refresh',
          {},
          { withCredentials: true },
        )
        if (data?.accessToken) {
          // Se entró a «Ver como» mientras se renovaba al ADMIN: su token se guarda para cuando salga y
          // la petición no se repite, porque saldría con el token de soporte.
          if (useAuthStore.getState().impersonando) {
            useAuthStore.getState().renovarTokenAdmin(data.accessToken)
            return Promise.reject(error)
          }
          useAuthStore.getState().updateAccessToken(data.accessToken)
          original.headers.Authorization = `Bearer ${data.accessToken}`
          return api(original)
        }
      } catch (refreshErr) {
        // Un corte de red, un 5xx o un 429 no deben borrar nada; un rechazo del servidor (400 sin cookie, 401, 403) sí cierra la sesión.
        const refreshStatus = (refreshErr as AxiosError)?.response?.status
        if (refreshStatus === undefined || refreshStatus >= 500 || refreshStatus === 429) return Promise.reject(error)
        // Refresh falló → logout completo. H-41: si lo cerró el límite de dispositivos, el login lo explica.
        if (esCierrePorOtroDispositivo(refreshErr)) guardarAvisoOtroDispositivo()
      }

      localStorage.removeItem('hotclick-auth')
      if (hadSession) {
        limpiarDatosCompra()
        const dest = `${globalThis.location.pathname}${globalThis.location.search}`
        globalThis.location.href = rutaLoginConRetorno(dest)
      }
    }

    // Suscripción impaga (día 9+): el panel solo muestra la pantalla de pago.
    if (esErrorSuscripcionImpaga(error)) useSuspensionStore.getState().marcar(true)

    // «Ver como el negocio» en solo lectura: un aviso único con el mensaje del servidor y cómo habilitar la escritura.
    if (esErrorSoloLecturaImpersonacion(error)) {
      emitirAviso({ message: mensajeAvisoSoloLecturaImpersonacion(error), type: 'warning' })
    }

    return Promise.reject(error)
  }
)

export function registrarConsentimiento(tipo: string) {
  return api.post('/consentimiento', { tipo }).catch((err: unknown) => {
    console.error('[api] consentimiento', err)
  })
}

export default api
