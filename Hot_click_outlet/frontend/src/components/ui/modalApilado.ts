/** Pila de ventanas ModalClasico abiertas, en orden de apertura (la última es la de arriba). */
export type PilaModales = readonly string[]

/** Apila la ventana al abrirse; si ya estaba, conserva su lugar (aunque onClose cambie en cada dibujo). */
export function abrirModal(pila: PilaModales, id: string): PilaModales {
  return pila.includes(id) ? pila : [...pila, id]
}

/** Saca la ventana al cerrarse o desmontarse abierta. */
export function cerrarModal(pila: PilaModales, id: string): PilaModales {
  return pila.filter((otra) => otra !== id)
}

/** La ventana de arriba: la última abierta. null si no queda ninguna. */
export function modalArriba(pila: PilaModales): string | null {
  return pila.length ? pila[pila.length - 1]! : null
}

/**
 * Bloqueo del desplazamiento al abrir la primera ventana: «hidden» en body, guardando el valor que tenía
 * (aunque lo haya puesto otro componente) para devolverlo al cerrar la última.
 */
export function bloqueoBody(valorActual: string | null): { overflow: string; guardado: string } {
  return { overflow: 'hidden', guardado: valorActual ?? '' }
}
