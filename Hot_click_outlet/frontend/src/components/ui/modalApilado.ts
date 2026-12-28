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

/** Ventanas y hojas bloqueando el body a la vez: la primera guarda el valor previo y la última lo restaura. */
let piezasEnBody = 0
let overflowGuardado = ''

/**
 * Bloqueo del desplazamiento al abrirse una pieza (ModalClasico o HojaInferior): «hidden» en body.
 * Si otra pieza ya lo bloqueó, solo suma su referencia y conserva el valor guardado por la primera
 * (si era «hidden» por otro componente, al liberar se devuelve «» para no dejar el scroll pegado).
 */
export function bloquearBody(): void {
  if (piezasEnBody === 0) {
    const valor = document.body.style.overflow
    overflowGuardado = valor === 'hidden' ? '' : valor
  }
  piezasEnBody++
  document.body.style.overflow = 'hidden'
}

/** Libera una referencia; al quedar sin piezas, devuelve el valor previo del body. */
export function liberarBody(): void {
  piezasEnBody = Math.max(0, piezasEnBody - 1)
  if (piezasEnBody === 0) {
    document.body.style.overflow = overflowGuardado
    overflowGuardado = ''
  }
}
