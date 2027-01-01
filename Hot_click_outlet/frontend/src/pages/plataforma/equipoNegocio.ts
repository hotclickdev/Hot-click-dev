import { adminService } from '@/services/orderService'
import { filasDe, texto } from './normalizar'

export const ROLES_EQUIPO = ['ADMIN', 'EDITOR', 'LECTOR', 'CAJERO'] as const
export const ROL_DUENO = 'PROPIETARIO'
/** Los mismos límites que exige el servidor (MotivoConsola). */
export const MOTIVO_MIN = 5
export const MOTIVO_MAX = 300

export type Miembro = { id: string; nombre: string; correo: string; rol: string }

export type CambioEquipo =
  | { tipo: 'dueno'; miembro: Miembro }
  | { tipo: 'rol'; miembro: Miembro; rol: string }
  | { tipo: 'quitar'; miembro: Miembro }
  | { tipo: 'invitar'; nombre: string; correo: string; rol: string }

/** Miembros del equipo, con el dueño primero. */
export function miembrosDe(data: unknown): Miembro[] {
  return filasDe(data)
    .map((f) => ({ id: texto(f.id), nombre: texto(f.nombre).trim(), correo: texto(f.correo), rol: texto(f.rol) }))
    .filter((m) => m.id)
    .sort((a, b) => Number(b.rol === ROL_DUENO) - Number(a.rol === ROL_DUENO))
}

export function motivoValido(motivo: string): boolean {
  const largo = motivo.trim().length
  return largo >= MOTIVO_MIN && largo <= MOTIVO_MAX
}

export function invitacionCompleta(nombre: string, correo: string): boolean {
  return nombre.trim().length > 0 && /^[^\s@]+@[^\s@.]+(\.[^\s@.]+)+$/.test(correo.trim())
}

/** Clave i18n con la explicación de lo que va a pasar al confirmar. */
export function claveConfirmacion(cambio: CambioEquipo): string {
  if (cambio.tipo === 'invitar' && cambio.rol === ROL_DUENO) return 'equipoConsola.confirmar.invitarDueno'
  return `equipoConsola.confirmar.${cambio.tipo}`
}

export function aplicarCambio(empresaId: string, cambio: CambioEquipo, motivo: string): Promise<unknown> {
  const porque = motivo.trim()
  switch (cambio.tipo) {
    case 'dueno':
      return adminService.asignarPropietarioEmpresa(empresaId, { usuarioId: Number(cambio.miembro.id), motivo: porque })
    case 'rol':
      return adminService.cambiarRolMiembroEmpresa(empresaId, cambio.miembro.id, cambio.rol, porque)
    case 'quitar':
      return adminService.eliminarMiembroEmpresa(empresaId, cambio.miembro.id, porque)
    case 'invitar': {
      const persona = { nombre: cambio.nombre.trim(), correo: cambio.correo.trim(), motivo: porque }
      return cambio.rol === ROL_DUENO
        ? adminService.asignarPropietarioEmpresa(empresaId, persona)
        : adminService.invitarMiembroEmpresa(empresaId, { ...persona, rolEnEmpresa: cambio.rol })
    }
  }
}
