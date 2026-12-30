/** Reglas puras de la bandeja de encargos, para poder probarlas sin montar la pantalla. */

/** Cerrar un encargo no se puede deshacer: esos dos avisos se confirman antes de enviar. */
const ESTADOS_CON_CONFIRMACION = ['CANCELADO', 'NO_ENCONTRADO'] as const

export type EstadoEncargo = 'PENDIENTE' | 'EN_BUSQUEDA' | 'ENCONTRADO' | 'NO_ENCONTRADO' | 'CANCELADO'

export function estadosQuePidenConfirmar(): readonly string[] {
  return ESTADOS_CON_CONFIRMACION
}

export function pideConfirmacion(estado: string): boolean {
  return (ESTADOS_CON_CONFIRMACION as readonly string[]).includes(estado)
}

/** Si la página pedida ya no existe (la lista se achicó), la última que exista; nunca negativa. */
export function paginaSegura(pagina: number, paginas: number): number {
  if (paginas <= 0) return 0
  if (pagina >= paginas) return paginas - 1
  if (pagina < 0) return 0
  return pagina
}

/** Candado para que dos toques seguidos no manden dos respuestas: se libera siempre, incluso al fallar. */
export function crearCandado(): { tomar: () => boolean; liberar: () => void } {
  let ocupado = false
  return {
    tomar: () => {
      if (ocupado) return false
      ocupado = true
      return true
    },
    liberar: () => {
      ocupado = false
    },
  }
}
