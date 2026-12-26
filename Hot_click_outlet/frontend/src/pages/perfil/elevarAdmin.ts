import { getAvailableModes } from '@/utils/modes'
import { permisosUiDesdeRespuesta, rolUiDesdeRespuesta } from '@/utils/rolEquipo'
import type { AuthResponse } from '@/types/auth'

/**
 * Entrar como administrador desde la sesión de comprador (cuenta ADMIN/staff que entró con Google, sin contraseña).
 * Pasos puros y sin React para poder probarlos: el modal solo los orquesta.
 */

export type PasoElevar =
  | 'cargando'
  | 'sesionVencida'
  | 'codigo'
  | 'recuperacion'
  | 'correo'
  | 'verificarCorreo'
  | 'qr'
  | 'codigosRecuperacion'

const CODIGO_DIGITOS = 6

function objeto(data: unknown): Record<string, unknown> | null {
  return data && typeof data === 'object' ? (data as Record<string, unknown>) : null
}

/** Solo dígitos y a lo sumo 6: lo que se escribe o se pega en el campo del código. */
export function soloCodigo(valor: string): string {
  return valor.replace(/\D/g, '').slice(0, CODIGO_DIGITOS)
}

export function codigoCompleto(valor: string): boolean {
  return /^\d{6}$/.test(valor)
}

/** Respuesta de /elevar/iniciar: pedir el código de la app (ya hay TOTP) o configurarla primero. */
export function pasoTrasIniciar(data: unknown): 'codigo' | 'correo' | null {
  const d = objeto(data)
  if (!d) return null
  if (d.requires2fa === true) return 'codigo'
  if (d.requiereConfigurar === true) return 'correo'
  return null
}

export interface SecretoTotp { secret: string; qrUri: string }

/** Respuesta de /elevar/totp/setup: clave para entrada manual y URI del QR (otpauth://). */
export function leerSecretoTotp(data: unknown): SecretoTotp | null {
  const d = objeto(data)
  if (!d || typeof d.secret !== 'string' || typeof d.qrUri !== 'string') return null
  if (!d.qrUri.startsWith('otpauth://')) return null
  return { secret: d.secret, qrUri: d.qrUri }
}

export interface ActivacionTotp { auth: AuthResponse; recoveryCodes: string[] }

/**
 * `/auth/2fa/status`: true si la app (TOTP) está activa. Las cuentas antiguas con 2FA activo y sin métodos guardados
 * usan la app aunque `totpEnabled` venga en false.
 */
export function tieneAppActiva(data: unknown): boolean {
  const d = objeto(data)
  return d?.totpEnabled === true || (d?.enabled === true && d.emailOtpEnabled !== true)
}

/** Error de activar: el servidor pide volver a pedir y escribir el código del correo (faltó, venció o era otro). */
export function pideVolverAlCodigoCorreo(err: unknown): boolean {
  // El servidor responde { success, message, data: { requiereCodigoCorreo } } y el interceptor no desenvuelve errores.
  const e = err as { response?: { data?: { data?: { requiereCodigoCorreo?: boolean } } } } | null
  return e?.response?.data?.data?.requiereCodigoCorreo === true
}

/** Respuesta de /2fa/setup: true si activar la app pide además el código que se envió al correo. */
export function pideCodigoCorreo(data: unknown): boolean {
  return objeto(data)?.requiereCodigoCorreo === true
}

/**
 * Los códigos de recuperación se ven una sola vez: con ellos en pantalla, la X, Escape o tocar afuera no cierran el
 * modal. Solo se sale con el botón que confirma que se guardaron.
 */
export function cierreBloqueado(paso: string): boolean {
  return paso === 'codigos' || paso === 'codigosRecuperacion'
}

/** Códigos de recuperación de una activación (se muestran una sola vez). Vacío si la cuenta ya los tenía. */
export function leerCodigosRecuperacion(data: unknown): string[] {
  const codigos = objeto(data)?.recoveryCodes
  return Array.isArray(codigos) ? codigos.filter((c): c is string => typeof c === 'string') : []
}

/** Respuesta de /elevar/totp/activar: la sesión ADMIN y los códigos de recuperación (se muestran una sola vez). */
export function leerActivacion(data: unknown): ActivacionTotp | null {
  const d = objeto(data)
  const auth = objeto(d?.auth)
  if (!d || !auth || typeof auth.accessToken !== 'string') return null
  return { auth: auth as unknown as AuthResponse, recoveryCodes: leerCodigosRecuperacion(d) }
}

/** Respuesta de /elevar/verificar: la sesión ADMIN directa, o null si no trae token. */
export function leerSesionAdmin(data: unknown): AuthResponse | null {
  const d = objeto(data)
  return d && typeof d.accessToken === 'string' ? (d as unknown as AuthResponse) : null
}

/** A dónde ir con la sesión ADMIN recién entregada: el único modo disponible o el selector de modo. */
export function destinoTrasElevar(auth: AuthResponse): string {
  const rolUi = rolUiDesdeRespuesta(auth.rol ?? null, auth.rolEquipo ?? null) ?? ''
  const modos = getAvailableModes(rolUi, permisosUiDesdeRespuesta(auth), { empresaSlug: auth.empresaSlug })
  return modos.length === 1 ? modos[0].path : '/mode-select'
}

/** Agrupa la clave manual en bloques de 4 para leerla y escribirla mejor. */
export function claveAgrupada(secret: string): string {
  return secret.replace(/\s+/g, '').replace(/(.{4})/g, '$1 ').trim()
}

/** La sesión de comprador (Google) dura poco y no se renueva: un 401 significa que hay que volver a entrar con Google. */
export function esSesionVencida(err: unknown): boolean {
  const e = err as { response?: { status?: number } } | null
  return e?.response?.status === 401
}
