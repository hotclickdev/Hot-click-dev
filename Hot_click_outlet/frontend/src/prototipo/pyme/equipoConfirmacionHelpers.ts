import { ROLES_ASIGNABLES, type MiembroEquipo } from '@/pages/admin/equipo/equipoHelpers'

export function nombreVisibleMiembro(m: Pick<MiembroEquipo, 'nombre' | 'correo'>): string {
  const nombre = m.nombre?.trim()
  if (nombre) return nombre
  const correo = m.correo?.trim()
  if (correo) return correo
  return 'Miembro'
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
export function fechaVencimientoInvitacion(venceEn?: string | null): string {
  if (!venceEn) return ''
  const d = new Date(venceEn)
  if (Number.isNaN(d.getTime())) return ''
  return d.toLocaleDateString('es-CR', { day: 'numeric', month: 'short', year: 'numeric' })
}

export function mensajeExitoInvitacion(nombre?: string | null): string {
  const quien = nombre?.trim() || 'La persona'
  return `${quien} recibe un correo para aceptar la invitación. Aparece en el equipo cuando acepte; si sale del equipo, hay que volver a invitarla.`
}
