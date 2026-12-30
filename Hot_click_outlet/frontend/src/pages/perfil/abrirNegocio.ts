import { destinoVender } from '@/utils/destinoVender'

type CuentaPerfil = {
  userRole: string | null
  empresaId: number | null
  rolEquipo?: string | null
}

/**
 * La tarjeta «¿Tenés un negocio?» es solo para el comprador sin negocio.
 * El EMPRENDEDOR ya tiene «Tu negocio»; ADMIN no vende; el equipo de un negocio llega como EMPRENDEDOR
 * o con empresa/rol de equipo, así que tampoco la ve.
 */
export function muestraAbrirNegocio({ userRole, empresaId, rolEquipo }: CuentaPerfil): boolean {
  return userRole === 'USUARIO_FINAL' && !empresaId && !rolEquipo
}

/** Misma puerta que «Vendé en HotClick»: un comprador con sesión cae en /registrar-negocio. */
export function rutaAbrirNegocio({ userRole, empresaId }: CuentaPerfil): string {
  return destinoVender({ tokenVivo: true, rol: userRole, empresaId })
}
