import { mensajeErrorAuth } from './auth/authHelpers'
import { rutaPanelPorRol } from '@/utils/planPaths'
import type { AuthResponse } from '@/types/auth'
import type { Id } from '@/types/api'

export type EmpresaOpcion = {
  id: Id
  nombre?: string
  slug?: string
  logoUrl?: string | null
  estadoEmpresa?: string
}

/** Solo el endpoint que usa el ingreso; las pruebas pasan un sustituto y no tocan el api real. */
type ServicioIngreso = {
  seleccionarEmpresa: (tempToken: string, empresaId: Id) => Promise<{ data: unknown }>
}

type DependenciasIngreso = {
  tempToken: string
  servicio: ServicioIngreso
  login: (datos: AuthResponse) => void
  /** Carga el tenant del negocio elegido y devuelve el plan vigente. */
  cargarTenant: () => Promise<string | null | undefined>
  /** Plan que ya trae la sesión (p. ej. ADMIN sin empresaId). */
  planActual: () => string | null | undefined
  navegar: (ruta: string) => void
  alIniciar: (empresaId: Id) => void
  alFallar: (mensaje: string) => void
}

/**
 * Handler «elegir negocio» desacoplado de React para poder probarlo sin DOM.
 * El bloqueo va en una variable del closure (síncrona): dos toques en el mismo tick —antes del
 * re-render de React— comparten la variable y el segundo se descarta, aunque `loading` aún sea null.
 * Tras un error se suelta el bloqueo para permitir el reintento; tras el éxito la página navega con replace.
 */
export function crearIngreso(
  { tempToken, servicio, login, cargarTenant, planActual, navegar, alIniciar, alFallar }: DependenciasIngreso,
) {
  let enCurso = false
  return async function seleccionar(empresa: EmpresaOpcion): Promise<boolean> {
    if (enCurso) return false
    enCurso = true
    alIniciar(empresa.id)
    try {
      const { data } = await servicio.seleccionarEmpresa(tempToken, empresa.id)
      // La respuesta es AuthResponse (sin envoltorio ResponseDTO para este endpoint)
      const authData = (data as AuthResponse & { data?: AuthResponse })?.data ?? (data as AuthResponse)
      login(authData)
      let plan = planActual()
      if (authData.empresaId) {
        plan = await cargarTenant()
      }
      navegar(rutaPanelPorRol(authData.rol, plan))
      return true
    } catch (err: unknown) {
      enCurso = false
      alFallar(mensajeErrorAuth(err, 'Error al seleccionar el negocio'))
      return false
    }
  }
}
