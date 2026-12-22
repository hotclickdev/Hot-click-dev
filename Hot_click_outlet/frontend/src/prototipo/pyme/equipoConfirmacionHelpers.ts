import { ROLES_ASIGNABLES, type MiembroEquipo } from '@/pages/admin/equipo/equipoHelpers'

export function nombreVisibleMiembro(m: Pick<MiembroEquipo, 'nombre' | 'correo'>): string {
  const nombre = m.nombre?.trim()
  if (nombre) return nombre
  const correo = m.correo?.trim()
  if (correo) return correo
  return 'Miembro'
}

/** El servidor manda las filas sin `id` ni contacto a quien no gestiona el equipo: se muestran solo para leer. */
export function esVistaDeCompaneros(miembros: readonly Partial<Pick<MiembroEquipo, 'id'>>[]): boolean {
  return miembros.length > 0 && miembros.every((m) => m.id == null)
}

/** Personas que ocupan lugar en el plan: solo las activas, como las cuenta el servidor. */
export function miembrosQueOcupanCupo(miembros: readonly Pick<MiembroEquipo, 'estado'>[]): number {
  return miembros.filter((m) => m.estado === 1).length
}

export function puedeQuitarMiembro(m: Pick<MiembroEquipo, 'rolEnEmpresa'>): boolean {
  return m.rolEnEmpresa !== 'PROPIETARIO'
}

export function esMiembroVisibleEnLista(m: Pick<MiembroEquipo, 'estado'>): boolean {
  return m.estado === 1 || m.estado === 5
}

/** R-020: se puede cambiar el rol de cualquier miembro que no sea el dueño (el servidor lo vuelve a validar). */
export function puedeCambiarRolMiembro(m: Pick<MiembroEquipo, 'rolEnEmpresa'>): boolean {
  return m.rolEnEmpresa !== 'PROPIETARIO'
}

/**
 * R-020: roles que se ofrecen al cambiar el rol de un miembro. Son los asignables al invitar más el rol actual
 * (por ejemplo ADMIN o LECTOR, que ya existían), para que el selector nunca muestre un valor vacío.
 */
export function rolesParaCambiar(rolActual?: string | null): string[] {
  const roles = [...ROLES_ASIGNABLES]
  if (rolActual && rolActual !== 'PROPIETARIO' && !roles.includes(rolActual)) roles.push(rolActual)
  return roles
}

/** R-019: fecha corta (día/mes/año) del vencimiento; vacía si no hay fecha válida. */
export function fechaVencimientoInvitacion(venceEn?: string | null, idioma = 'es-CR'): string {
  if (!venceEn) return ''
  const d = new Date(venceEn)
  if (Number.isNaN(d.getTime())) return ''
  return d.toLocaleDateString(idioma, { day: 'numeric', month: 'short', year: 'numeric' })
}

export type CupoEquipo = { usados: number; max: number; lleno: boolean }

/**
 * Cupo de personas del plan como lo cuenta el servidor: miembros (con el dueño) más invitaciones pendientes.
 * `null` si el plan no tiene tope (-1) o si todavía no se conoce: no se muestra un límite inventado.
 */
export function cupoEquipo(miembros: number, pendientes: number, max: number | null): CupoEquipo | null {
  if (max == null || max < 0) return null
  const usados = miembros + pendientes
  return { usados, max, lleno: usados >= max }
}

/** El dueño todavía no tiene a nadie más: ni empleados ni invitaciones en camino. */
export function equipoSinEmpleados(miembros: readonly Pick<MiembroEquipo, 'rolEnEmpresa'>[], pendientes: number): boolean {
  return pendientes === 0 && miembros.every((m) => m.rolEnEmpresa === 'PROPIETARIO')
}
