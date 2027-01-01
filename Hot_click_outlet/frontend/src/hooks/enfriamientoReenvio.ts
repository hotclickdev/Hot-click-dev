import { COOLDOWN_REENVIO_SEG } from '@/pages/auth/reenvioVerificacion'

/** Espera entre reenvíos del código: arranca solo cuando el envío salió bien. */
export type EnfriamientoReenvio = {
  /** Marca el arranque de la espera tras un envío exitoso. */
  iniciar: () => void
  /** Segundos que faltan; 0 cuando ya se puede pedir otro código. */
  faltan: () => number
}

/** Lógica pura del enfriamiento, separada del hook para probarla con reloj simulado. */
export function crearEnfriamientoReenvio(ahora: () => number = () => Date.now()): EnfriamientoReenvio {
  let termina = 0
  return {
    iniciar() {
      termina = ahora() + COOLDOWN_REENVIO_SEG * 1000
    },
    faltan() {
      return Math.max(0, Math.ceil((termina - ahora()) / 1000))
    },
  }
}
