import useAuthStore from '@/store/authStore'
import { importarProductosActivo } from '@/config/featureFlags'
import { puede } from '@/utils/capacidades'

type Sesion = Readonly<{ userRole: string | null; rolEquipo: string | null; capacidades: readonly string[] | null }>

/**
 * Importar crea productos: lo hacen el dueño y quien tiene la capacidad «editar» (EDITOR), igual que el alta normal.
 * No se usa la capacidad «importar» del servidor: es solo del dueño y protege `/api/admin/importar/*`, otra ruta.
 * El LECTOR se descarta también por rol, porque una sesión vieja puede no traer `capacidades`.
 */
export function puedeImportarProductos({ userRole, rolEquipo, capacidades }: Sesion): boolean {
  if (userRole === 'LECTOR' || rolEquipo === 'LECTOR' || rolEquipo === 'CAJERO') return false
  return puede(capacidades, 'editar')
}

/** Interruptor encendido y rol con permiso. */
export function useImportarDisponible(): boolean {
  const userRole = useAuthStore((s) => s.userRole)
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const capacidades = useAuthStore((s) => s.capacidades)
  return importarProductosActivo() && puedeImportarProductos({ userRole, rolEquipo, capacidades })
}
