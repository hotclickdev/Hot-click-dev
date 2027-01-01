import {
  startAuthentication,
  startRegistration,
  type PublicKeyCredentialCreationOptionsJSON,
  type PublicKeyCredentialRequestOptionsJSON,
} from '@simplewebauthn/browser'
import api from './api'

export const webAuthnService = {
  // ── Registro (desde panel admin) ─────────────────────────────────────────

  /**
   * Con el 2FA obligatorio de ADMIN encendido el servidor pide además la contraseña y un código del correo:
   * la primera llamada con la contraseña envía el código y devuelve `requiereCodigoCorreo` (más `requiereCodigoApp`
   * si la cuenta tiene app: también hay que escribir su código); la segunda lo canjea. `ok` trae si se cerraron las
   * demás sesiones (hay que volver a entrar).
   */
  async registerKey(deviceName = 'Llave de seguridad', contrasena?: string, codigoCorreo?: string, codigoApp?: string):
    Promise<{ estado: 'ok'; sesionesCerradas: boolean } | { estado: 'requiereCodigoCorreo'; requiereCodigoApp: boolean }> {
    // 1. Obtener opciones del servidor
    const cuerpo: Record<string, string> = { deviceName }
    if (contrasena) cuerpo.contrasena = contrasena
    if (codigoCorreo) cuerpo.codigoCorreo = codigoCorreo
    if (codigoApp) cuerpo.codigoApp = codigoApp
    const { data } = await api.post<{ options?: string; requiereCodigoCorreo?: boolean; requiereCodigoApp?: boolean }>('/auth/webauthn/register/start', cuerpo)
    if (data.requiereCodigoCorreo === true) return { estado: 'requiereCodigoCorreo', requiereCodigoApp: data.requiereCodigoApp === true }
    const options = JSON.parse(data.options ?? '{}') as PublicKeyCredentialCreationOptionsJSON

    // 2. Activar el autenticador (browser API)
    const credential = await startRegistration({ optionsJSON: options })

    // 3. Enviar resultado al servidor
    const { data: fin } = await api.post<{ sesionesCerradas?: boolean }>('/auth/webauthn/register/finish', {
      response: JSON.stringify(credential),
      deviceName,
    })
    return { estado: 'ok', sesionesCerradas: fin?.sesionesCerradas === true }
  },

  // ── Autenticación (paso 2 del login ADMIN) ─────────────────────────────

  /** `tempToken` es el que devolvió el login con contraseña: sin él el servidor no entrega el reto. */
  async authenticate(email: string, tempToken: string) {
    // 1. Obtener challenge del servidor
    const { data } = await api.post<{ options: string }>('/auth/webauthn/login/start', { email, tempToken })
    const options = JSON.parse(data.options) as PublicKeyCredentialRequestOptionsJSON

    // 2. Usar la llave de seguridad
    const credential = await startAuthentication({ optionsJSON: options })

    // 3. Verificar en el servidor → devuelve { token, refreshToken, ... }
    const { data: authData } = await api.post('/auth/webauthn/login/finish', {
      email,
      tempToken,
      response: JSON.stringify(credential),
    })
    return authData
  },

  async hasCredentials() {
    const { data } = await api.get<{ hasCredentials: boolean }>('/auth/webauthn/credentials')
    return data.hasCredentials
  },
}
