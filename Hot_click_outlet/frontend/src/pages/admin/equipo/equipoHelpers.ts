import { useTranslation } from 'react-i18next'
import type { Id } from '@/types/api'

export type RolEquipoConfig = { label: string; color: string; desc: string }

export type FormularioEquipo = {
  nombre: string
  correo: string
  telefono: string
  rolEnEmpresa: string
}

export type MiembroEquipo = {
  id: Id
  nombre?: string
  correo?: string
  rolEnEmpresa?: string
  estado?: number
  fechaIngreso?: string
}

/** R-019: invitación pendiente (`GET /empresa/equipo/invitaciones`); nunca trae el token. */
export type InvitacionPendiente = {
  id: Id
  nombre?: string
  correo?: string
  rolEnEmpresa?: string
  venceEn?: string
}

export const ESTADO_LABEL: Record<number, string> = {
  1: 'Activo',
  2: 'Inactivo',
  3: 'Eliminado',
  4: 'Suspendido',
  5: 'Pendiente',
}

export const ESTADO_COLOR: Record<number, string> = {
  1: 'bg-green-500/15 text-green-400',
  2: 'bg-gray-500/15 text-gray-400',
  3: 'bg-red-500/15 text-red-400',
  4: 'bg-yellow-500/15 text-yellow-400',
  5: 'bg-blue-500/15 text-blue-400',
}

/**
 * Modelo Dueño + Empleado (decisión del dueño 2026-12-11). En el servidor siguen los 5 roles; en pantalla todos los
 * miembros son «Empleado», con una etiqueta corta para los roles finos que ya existían (ADMIN, LECTOR, CAJERO).
 * Textos visibles: claves `equipoRoles.<ROL>.label|desc` (es/en/pt); `label`/`desc` de aquí son el respaldo en español.
 */
export const ROL_CONFIG: Record<string, RolEquipoConfig> = {
  PROPIETARIO: {
    label: 'Dueño',
    color: 'bg-amber-500/15 text-amber-400',
    desc: 'Todo el negocio: plan, dinero, datos fiscales y equipo',
  },
  ADMIN: {
    label: 'Empleado · administrador',
    color: 'bg-[var(--hc-blue-500)]/15 text-[var(--hc-blue-400)]',
    desc: 'Lo mismo que un Empleado y además cambia la visibilidad de la tienda',
  },
  EDITOR: {
    label: 'Empleado',
    color: 'bg-blue-500/15 text-blue-400',
    desc: 'Vende en la caja, atiende pedidos y maneja productos y stock. No ve tu plan, tu dinero ni el equipo',
  },
  LECTOR: {
    label: 'Empleado · solo lectura',
    color: 'bg-gray-500/15 text-gray-400',
    desc: 'Mira pedidos, productos y stock sin cambiar nada',
  },
  CAJERO: {
    label: 'Empleado · solo caja',
    color: 'bg-[var(--hc-success-bg)] text-[var(--hc-success-text)]',
    desc: 'Solo cobra en la caja (POS)',
  },
}

/** Al invitar se ofrece Empleado y, dentro de él, «Solo caja». LECTOR y ADMIN quedan ocultos (se conservan). */
export const ROLES_ASIGNABLES = ['EDITOR', 'CAJERO']

export function claveRolEquipo(rol: string, campo: 'label' | 'desc'): string {
  return `equipoRoles.${rol}.${campo}`
}

/** Etiqueta y descripción traducidas del rol de equipo; rol desconocido → su nombre tal cual. */
export function useTextoRolEquipo(): (rol: string | null | undefined) => { label: string; desc: string } {
  const { t } = useTranslation()
  return (rol) => {
    const r = rol ?? ''
    const base = ROL_CONFIG[r]
    if (!base) return { label: r || '—', desc: '' }
    return { label: t(claveRolEquipo(r, 'label'), base.label), desc: t(claveRolEquipo(r, 'desc'), base.desc) }
  }
}

export const FORMULARIO_EQUIPO_VACIO: FormularioEquipo = {
  nombre: '',
  correo: '',
  telefono: '',
  rolEnEmpresa: 'EDITOR',
}

export function mensajeErrorEquipo(err: unknown, fallback: string): string {
  if (!err || typeof err !== 'object') return fallback
  const message = (err as { response?: { data?: { message?: unknown } } }).response?.data?.message
  return typeof message === 'string' && message ? message : fallback
}
