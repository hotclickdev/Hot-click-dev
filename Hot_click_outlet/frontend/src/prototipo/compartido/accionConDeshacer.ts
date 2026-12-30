/**
 * Una sola acción a la vez, con tiempo para «Deshacer». Mientras haya una esperando o guardándose, las demás se
 * ignoran: un doble clic no puede dejar dos temporizadores ni mandar dos veces lo mismo.
 */
export type AccionConDeshacer = Readonly<{
  /** Ejecuta la acción cuando pase `ms`. Devuelve false (y no hace nada) si ya hay otra en curso. */
  programar: (accion: () => Promise<void>, ms: number) => boolean
  /** Ejecuta la acción ya. Devuelve false (y no hace nada) si ya hay otra en curso. */
  ejecutar: (accion: () => Promise<void>) => boolean
  /** Cancela la acción que espera, sin ejecutarla. Lo que ya se está guardando no se puede cancelar. */
  cancelar: () => void
}>

export function crearAccionConDeshacer(): AccionConDeshacer {
  let temporizador: ReturnType<typeof setTimeout> | null = null
  let guardando = false

  function correr(accion: () => Promise<void>) {
    guardando = true
    void accion().finally(() => {
      guardando = false
    })
  }

  return {
    programar(accion, ms) {
      if (temporizador !== null || guardando) return false
      temporizador = setTimeout(() => {
        temporizador = null
        correr(accion)
      }, ms)
      return true
    },
    ejecutar(accion) {
      if (temporizador !== null || guardando) return false
      correr(accion)
      return true
    },
    cancelar() {
      if (temporizador !== null) clearTimeout(temporizador)
      temporizador = null
    },
  }
}
