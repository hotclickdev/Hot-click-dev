import type { AuthResponse } from '@/types/auth'
import type { SituacionFiscal } from '@/utils/fiscal'
import { cumplePoliticaContrasena } from '@/utils/politicaContrasena'

export type PerkRegistro = { id: string; title: string; desc: string }

/**
 * Beneficios del panel izquierdo (solo etiquetas; íconos en registroEmpresaIcons).
 */
export const PERKS: PerkRegistro[] = [
  { id: 'panel', title: 'Panel de ventas en tiempo real', desc: 'Pedidos, ingresos y estadísticas actualizados' },
  { id: 'pagos', title: 'Pagos con tarjeta y SINPE', desc: 'Recibí pagos seguros sin configurar nada extra' },
  { id: 'logistica', title: 'Logística integrada', desc: 'Coordiná envíos a todo Costa Rica desde el admin' },
  { id: 'soporte', title: 'Soporte dedicado 7 días', desc: 'Equipo disponible por WhatsApp cuando lo necesitás' },
]

export type StatRegistro = { n: string; s: string }

/**
 * Cifras destacadas del panel izquierdo.
 */
export const STATS: StatRegistro[] = [
  { n: '0 ₡', s: 'Alta del plan Emprendedor' },
  { n: 'SINPE', s: 'Y tarjeta en checkout' },
  { n: 'CR', s: 'Envío a todo el país' },
]

/** Longitud mínima de la contraseña de administrador (alineada con el backend). */
export const MIN_PASSWORD = 8

export type RegistroEmpresaForm = {
  nombreEmpresa: string
  correoEmpresa: string
  telefonoEmpresa: string
  nombreAdmin: string
  correoAdmin: string
  passwordAdmin: string
  telefonoAdmin: string
  /** ¿Estás inscrito en Hacienda? Vacío hasta que el vendedor elige. */
  situacionFiscal: SituacionFiscal | ''
  /** Declaración jurada: obligatoria cuando dice estar inscrito. */
  aceptaDeclaracionFiscal: boolean
}

export type AuthRegistroEmpresa = AuthResponse & { otpEnviado?: boolean }

/**
 * Extrae AuthResponse del body ya desempaquetado por el interceptor de api
 * (ResponseDTO.data) o de un envelope anidado residual.
 */
export function authDataRegistroEmpresa(data: unknown): AuthRegistroEmpresa | undefined {
  if (!data || typeof data !== 'object') return undefined
  const envelope = data as { data?: AuthRegistroEmpresa; accessToken?: string }
  if (envelope.data?.accessToken) return envelope.data
  if (envelope.accessToken) return envelope as AuthRegistroEmpresa
  return undefined
}

/**
 * Variante de entrada para Framer Motion con delay por índice.
 */
export function stagger(i: number) {
  return {
    initial: { opacity: 0, y: 14 },
    animate: { opacity: 1, y: 0 },
    transition: { duration: 0.5, delay: 0.08 + i * 0.1, ease: [0.16, 1, 0.3, 1] as const },
  }
}

/** Transición horizontal entre pasos del formulario. */
export const STEP_MOTION = {
  initial: { opacity: 0, x: 20 },
  animate: { opacity: 1, x: 0 },
  exit: { opacity: 0, x: -16 },
  transition: { duration: 0.2 },
}

/** Pyme: el campo «opcional» con solo el código de país (`+506`) se mandaba y el backend lo rechazaba. */
export function telefonoOpcional(valor: string | null | undefined): string | undefined {
  const t = (valor ?? '').trim()
  const digitos = t.replace(/\D/g, '')
  if (!digitos || /^\+?\d{1,3}$/.test(t.replace(/\s/g, ''))) return undefined
  return t
}

/** Etiqueta visible del campo de clave (no es una credencial). */
const ETIQUETA_CAMPO_CLAVE = 'Contraseña'

const NOMBRES_CAMPO: Record<string, string> = {
  telefonoAdmin: 'Teléfono personal',
  telefonoEmpresa: 'Teléfono del negocio',
  correoAdmin: 'Correo',
  correoEmpresa: 'Correo del negocio',
  nombreEmpresa: 'Nombre del negocio',
  nombreAdmin: 'Tu nombre',
  passwordAdmin: ETIQUETA_CAMPO_CLAVE,
}

/** Pyme: errores crudos «telefonoAdmin: …» → nombre legible del campo. */
export function errorRegistroLegible(msg: string): string {
  return msg.replace(/\b([a-zA-Z]+):\s*/g, (todo, campo: string) =>
    NOMBRES_CAMPO[campo] ? `${NOMBRES_CAMPO[campo]}: ` : todo)
}

export type FaltantePasoAdmin =
  | 'terminos'
  | 'mayoriaEdad'
  | 'nombre'
  | 'correo'
  | 'contrasena'
  | 'turnstile'

export type EstadoPasoAdmin = {
  form: Pick<RegistroEmpresaForm, 'nombreAdmin' | 'correoAdmin' | 'passwordAdmin'>
  aceptaTerminos: boolean
  declaraMayoriaEdad: boolean
  turnstileObligatorio: boolean
  turnstileToken: string
}

/** Qué le falta al paso de la cuenta; vacío cuando ya se puede enviar. */
export function faltantesPasoAdmin({
  form, aceptaTerminos, declaraMayoriaEdad, turnstileObligatorio, turnstileToken,
}: EstadoPasoAdmin): FaltantePasoAdmin[] {
  const faltan: FaltantePasoAdmin[] = []
  if (!aceptaTerminos) faltan.push('terminos')
  if (!declaraMayoriaEdad) faltan.push('mayoriaEdad')
  if (!form.nombreAdmin.trim()) faltan.push('nombre')
  if (!form.correoAdmin.trim()) faltan.push('correo')
  if (!cumplePoliticaContrasena(form.passwordAdmin)) faltan.push('contrasena')
  if (turnstileObligatorio && !turnstileToken) faltan.push('turnstile')
  return faltan
}
