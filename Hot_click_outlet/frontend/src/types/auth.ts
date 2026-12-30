import type { Id } from './api'

export type RolUsuario = 'ADMIN' | 'EMPRENDEDOR' | 'USUARIO_FINAL' | string

/** Cuenta con rol alto que entró con Google y quedó como comprador (google-cuenta-elevada). */
export type CuentaElevada = 'ADMIN' | 'NEGOCIO'

export type AuthResponse = {
  accessToken: string
  /** Puede venir en el body por compat; el FE no lo persiste (cookie HttpOnly). */
  refreshToken?: string | null
  tipo?: string
  id?: Id | null
  correo?: string | null
  rol?: RolUsuario | null
  nombre?: string | null
  empresaId?: Id | null
  empresaSlug?: string | null
  empresaNombre?: string | null
  permisos?: string[]
  /** Rol de equipo en el negocio activo (PROPIETARIO, ADMIN, EDITOR, LECTOR, CAJERO). No es el rol Spring `rol`. */
  rolEquipo?: string | null
  /** Permisos reales del miembro en el negocio activo (CAJERO: solo POS). */
  permisosEquipo?: string[] | null
  /** Partes del panel que el miembro puede usar (servidor: CapacidadesEquipo). Null sin membresía activa. */
  capacidades?: string[] | null
  correoVerificado?: boolean
  /**
   * Solo en la sesión de comprador que da Google a una cuenta elevada (ADMIN de plataforma o NEGOCIO).
   * Informativo: Mi cuenta ofrece entrar a administrar con contraseña. No da ningún permiso.
   */
  cuentaElevada?: CuentaElevada | null
  /** La cuenta ADMIN entró sin app ni llave y la política lo exige: recibió sesión de comprador para enrolarse. */
  requiere2faAdmin?: boolean | null
  /** Solo en «Ver como el negocio»: modo de la sesión de soporte. */
  modo?: 'LECTURA' | 'ESCRITURA'
  /** Solo en soporte con escritura: vencimiento en milisegundos. */
  expiraEn?: number
}

export type JwtClaims = {
  empresaId?: Id
  empresaSlug?: string
  permisos?: string[]
  rol?: RolUsuario | null
  impersonando?: boolean
}

/** Solo lo que vive en localStorage (hotclick-auth). Sin refreshToken. */
export type AuthPersistido = {
  token?: string | null
}
