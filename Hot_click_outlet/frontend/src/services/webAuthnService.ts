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
   * la primera llamada con la contraseña envía el código y devuelve `requiereCodigoCorreo`; la segunda lo canjea.
   */
  async registerKey(deviceName = 'Llave de seguridad', contrasena?: string, codigoCorreo?: string): Promise<'ok' | 'requiereCodigoCorreo'> {
    // 1. Obtener opciones del servidor
    const cuerpo: Record<string, string> = { deviceName }
    if (contrasena) cuerpo.contrasena = contrasena
    if (codigoCorreo) cuerpo.codigoCorreo = codigoCorreo
    const { data } = await api.post<{ options?: string; requiereCodigoCorreo?: boolean }>('/auth/webauthn/register/start', cuerpo)
    if (data.requiereCodigoCorreo === true) return 'requiereCodigoCorreo'
    const options = JSON.parse(data.options ?? '{}') as PublicKeyCredentialCreationOptionsJSON

    // 2. Activar el autenticador (browser API)
    const credential = await startRegistration({ optionsJSON: options })

    // 3. Enviar resultado al servidor
    await api.post('/auth/webauthn/register/finish', {
      response: JSON.stringify(credential),
      deviceName,
    })
    return 'ok'
  },

  // ── Autenticación (paso 2 del login ADMIN) ─────────────────────────────

  async authenticate(email: string) {
    // 1. Obtener challenge del servidor
    const { data } = await api.post<{ options: string }>('/auth/webauthn/login/start', { email })
    const options = JSON.parse(data.options) as PublicKeyCredentialRequestOptionsJSON

    // 2. Usar la llave de seguridad
    const credential = await startAuthentication({ optionsJSON: options })

    // 3. Verificar en el servidor → devuelve { token, refreshToken, ... }
    const { data: authData } = await api.post('/auth/webauthn/login/finish', {
      email,
      response: JSON.stringify(credential),
    })
    return authData
  },

  async hasCredentials() {
    const { data } = await api.get<{ hasCredentials: boolean }>('/auth/webauthn/credentials')
    return data.hasCredentials
  },
}
