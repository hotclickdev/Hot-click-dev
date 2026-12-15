import { cerrarSesionCompleta } from '@/services/cerrarSesion'
import type { CuentaElevada } from '@/types/auth'

/** Clave del título según la cuenta: plataforma (ADMIN) o negocio. */
export function tituloAdministrar(cuenta: CuentaElevada): string {
  return cuenta === 'ADMIN' ? 'cuentaElevadaGoogle.tituloAdmin' : 'cuentaElevadaGoogle.tituloNegocio'
}

export interface PasosAdministrar {
  token: string | null | undefined
  correo: string | null | undefined
  cerrarLocal: () => void
  avisar: () => void
  navegar: (destino: string, estado: { correo: string }) => void
}

/**
 * google-cuenta-elevada: cierra la sesión de comprador (revoca en el servidor y luego la local) y lleva a /login con
 * el correo precargado, para entrar a administrar con contraseña (y 2FA).
 */
export async function irAAdministrar(p: PasosAdministrar): Promise<void> {
  const correo = p.correo ?? ''
  await cerrarSesionCompleta({
    token: p.token,
    cerrarLocal: p.cerrarLocal,
    avisar: p.avisar,
    navegar: (destino) => p.navegar(destino, { correo }),
    destino: '/login',
  })
}
