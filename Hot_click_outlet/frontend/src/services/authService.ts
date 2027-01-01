import api from './api'
import type { Id, JsonBody } from '@/types/api'

export const authService = {
  login: (correo: string, contrasena: string, turnstileToken?: string) =>
    api.post('/auth/login', { correo, contrasena, ...(turnstileToken ? { turnstileToken } : {}) }),

  refresh: () =>
    api.post('/auth/refresh', {}),

  /**
   * `accessToken` explícito: quien cierra sesión lo captura ANTES de limpiar el store; si no, el interceptor
   * leía localStorage ya vacío y el POST salía sin Bearer (no se revocaba nada).
   */
  logout: (refreshToken?: string | null, accessToken?: string | null) =>
    api.post('/auth/logout', refreshToken ? { refreshToken } : {},
      accessToken ? { headers: { Authorization: `Bearer ${accessToken}` } } : undefined),

  /** Cierra la sesión en todos los dispositivos (incluido este). El servidor responde 204. */
  cerrarTodasSesiones: (accessToken?: string | null) =>
    api.post('/auth/cerrar-todas-sesiones', {},
      accessToken ? { headers: { Authorization: `Bearer ${accessToken}` } } : undefined),

  /** Sesiones abiertas de la propia cuenta. Van bajo /auth/refresh para que viaje la cookie y se marque este equipo. */
  listarSesiones: () =>
    api.get('/auth/refresh/sesiones'),

  cerrarSesionDeEquipo: (id: number) =>
    api.post(`/auth/refresh/sesiones/${id}/cerrar`, {}),

  verify2FA: (tempToken: string, code: string | undefined, recoveryCode: string | undefined, method = 'TOTP') => {
    const body: Record<string, string> = { tempToken, method }
    if (recoveryCode) body.recoveryCode = recoveryCode
    else body.code = code ?? ''
    return api.post('/auth/2fa/verify', body)
  },

  register: (data: JsonBody) =>
    api.post('/auth/register', data),

  sendVerification: (data: JsonBody, turnstileToken?: string) =>
    api.post('/auth/send-verification', data,
      turnstileToken ? { headers: { 'X-Turnstile-Token': turnstileToken } } : undefined),

  /** QA4-004: reenvío público desde /login; la respuesta es genérica exista o no la cuenta. */
  reenviarVerificacion: (correo: string) =>
    api.post('/auth/reenviar-verificacion', { correo }),

  verifyRegistration: (correo: string, codigo: string) =>
    api.post('/auth/verify-registration', { correo, codigo }),

  forgotPassword: (correo: string) =>
    api.post('/auth/forgot-password', { correo }),

  verifyCode: (correo: string, codigo: string) =>
    api.post('/auth/verify-code', { correo, codigo }),

  /** Exige el mismo código verificado en verifyCode: el backend no acepta el cambio solo con el correo. */
  resetPassword: (correo: string, codigo: string, nuevaContrasena: string) =>
    api.post('/auth/reset-password', { correo, codigo, nuevaContrasena }),

  changePassword: (contrasenaActual: string, nuevaContrasena: string, refreshToken: string) =>
    api.post('/auth/change-password', { contrasenaActual, nuevaContrasena, refreshToken }),

  /**
   * El backend exige la contraseña actual aunque el 2FA esté apagado. Si la app (TOTP) ya está activa y se
   * rota el secreto, exige además el código vigente (`code`); sin TOTP activo no se manda.
   */
  setup2FA: (contrasena: string, code?: string) =>
    api.post('/auth/2fa/setup', code ? { contrasena, code } : { contrasena }),

  /** `codigoCorreo` solo cuando el setup respondió `requiereCodigoCorreo` (primera app de un ADMIN con el 2FA obligatorio). */
  activate2FA: (code: string, contrasena: string, codigoCorreo?: string) =>
    api.post('/auth/2fa/activate', codigoCorreo ? { code, contrasena, codigoCorreo } : { code, contrasena }),

  disable2FA: (contrasena: string, code: string) =>
    api.post('/auth/2fa/disable', { contrasena, code }),

  get2FAStatus: () =>
    api.get('/auth/2fa/status'),

  regenerateRecoveryCodes: (code: string) =>
    api.post('/auth/2fa/recovery-codes/regenerate', { code }),

  // Entrar como administrador desde la sesión de comprador (cuenta ADMIN/staff con Google): segundo factor de app.
  elevarIniciar: () =>
    api.post('/auth/elevar/iniciar', {}),

  elevarVerificar: (code: string | undefined, recoveryCode?: string) =>
    api.post('/auth/elevar/verificar', recoveryCode ? { recoveryCode } : { code: code ?? '' }),

  elevarCodigoCorreo: () =>
    api.post('/auth/elevar/codigo-correo', {}),

  elevarTotpSetup: (codigoCorreo: string) =>
    api.post('/auth/elevar/totp/setup', { codigoCorreo }),

  /** `codigoCorreo`: con el 2FA obligatorio de ADMIN encendido, el activar también canjea el código del correo. */
  elevarTotpActivar: (code: string, codigoCorreo?: string) =>
    api.post('/auth/elevar/totp/activar', codigoCorreo ? { code, codigoCorreo } : { code }),

  registroEmpresa: (data: JsonBody) =>
    api.post('/auth/registro-empresa', data),

  misNegocios: () =>
    api.get('/auth/mis-negocios'),

  cambiarNegocio: (empresaId: Id) =>
    api.post('/auth/cambiar-negocio', { empresaId }),

  seleccionarEmpresa: (tempToken: string, empresaId: Id) =>
    api.post('/auth/seleccionar-empresa', { tempToken, empresaId }),

  nuevoNegocio: (data: JsonBody) =>
    api.post('/auth/nuevo-negocio', data),

  verificarCorreoNegocio: (correo: string, codigo: string) =>
    api.post('/auth/verificar-correo-negocio', { correo, codigo }),

  reenviarCodigoNegocio: () =>
    api.post('/auth/reenviar-codigo-negocio'),

  // ── Multi-method 2FA ──────────────────────────────────────────────────────

  /** Send EMAIL OTP during login (uses tempToken, no session required) */
  sendLoginEmailOtp: (tempToken: string) =>
    api.post('/auth/2fa/email/send', { tempToken }),

  /** Send EMAIL OTP to start enabling Email 2FA (requires session) */
  enableEmailOtp: () =>
    api.post('/auth/2fa/email/enable'),

  /** Verify OTP and activate Email 2FA */
  activateEmailOtp: (code: string) =>
    api.post('/auth/2fa/email/activate', { code }),

  /** Disable Email OTP (requires password confirmation) */
  disableEmailOtp: (contrasena: string) =>
    api.post('/auth/2fa/email/disable', { contrasena }),

  upgradeEmprendedor: (data: JsonBody) =>
    api.post('/auth/upgrade-emprendedor', data),

  registrarConsentimiento: (tipo: string) =>
    api.post('/consentimiento', { tipo }).catch((err: unknown) => {
      console.error('[authService] consentimiento', err)
    }),
}
