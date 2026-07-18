import axios from 'axios'
import useAuthStore from '@/store/authStore'

const api = axios.create({
  baseURL: '/api',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
})

const getStored = () => {
  try {
    const raw = localStorage.getItem('hotclick-auth')
    return raw ? JSON.parse(raw)?.state ?? {} : {}
  } catch { return {} }
}

// Adjunta access token a cada request
api.interceptors.request.use((config) => {
  const { token } = getStored()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

// Auto-unwrap ResponseDTO { success, message, data }
// Responses sin ese shape (AuthResponse, Maps) pasan sin cambios
export const unwrapResponseDTO = (response) => {
  const d = response.data
  if (d && 'success' in d && 'data' in d && d.data !== undefined && d.data !== null) {
    response.data = d.data
  }
  return response
}

api.interceptors.response.use(
  unwrapResponseDTO,
  async (error) => {
    const status   = error.response?.status
    const original = error.config

    // Intenta renovar el access token con el refresh token antes de redirigir
    if (status === 401 && !original._retry) {
      original._retry = true
      const stored = getStored()
      const hadSession = !!stored.token || !!stored.refreshToken

      if (stored.refreshToken) {
        try {
          const { data } = await axios.post('/api/auth/refresh', { refreshToken: stored.refreshToken })
          if (data?.accessToken) {
            // Sync Zustand in-memory state first, then let persist middleware update localStorage
            useAuthStore.getState().updateAccessToken(data.accessToken)
            original.headers.Authorization = `Bearer ${data.accessToken}`
            return api(original) // reintentar request original
          }
        } catch {
          // Refresh falló → logout completo
        }
      }

      localStorage.removeItem('hotclick-auth')
      // Solo redirigir a login si el usuario tenía una sesión activa que expiró
      if (hadSession) {
        globalThis.location.href = '/login'
      }
    }

    return Promise.reject(error)
  }
)

export function registrarConsentimiento(tipo) {
  return api.post('/consentimiento', { tipo }).catch(() => {})
}

/** Ping al backend con latencia, para los badges de estado del panel admin. */
export async function checkHealth() {
  const t0 = Date.now()
  try {
    await api.get('/health')
    return { up: true, ms: Date.now() - t0 }
  } catch {
    return { up: false, ms: null }
  }
}

export default api
