import { isValidEmail } from '@/utils/validators'
import {
  ROLES_ASIGNABLES,
  type FormularioEquipo,
} from '@/pages/admin/equipo/equipoHelpers'

/** Pasos del asistente «Invitar»; el título visible es `equipoPanel.pasos.<id>`. */
export const PASOS_INVITAR_EQUIPO = ['persona', 'contacto', 'rol', 'confirmar'] as const

/** Clave i18n del error que bloquea el paso, o null si se puede avanzar. */
export function validarPasoInvitarEquipo(paso: number, form: FormularioEquipo): string | null {
  const id = PASOS_INVITAR_EQUIPO[paso]
  if (id === 'persona' && !form.nombre.trim()) return 'equipoPanel.errores.nombre'
  if (id === 'contacto' && !isValidEmail(form.correo)) return 'equipoPanel.errores.correo'
  if (id === 'rol' && !ROLES_ASIGNABLES.includes(form.rolEnEmpresa)) return 'equipoPanel.errores.rol'
  return null
}
