/** Ventana en que un segundo toque en «Agregar» se toma como el mismo toque (doble clic, dedo que rebota). */
export const VENTANA_ANTIRREBOTE_MS = 800

/**
 * True si este «Agregar» llega pegado al anterior: tres clics rápidos sumaban tres veces la
 * cantidad elegida (QA C-014). `ultimo` es la marca del agregado previo (0 si no hubo).
 */
export function esAgregadoRepetido(ultimo: number, ahora: number, ventana = VENTANA_ANTIRREBOTE_MS): boolean {
  return ultimo > 0 && ahora - ultimo >= 0 && ahora - ultimo < ventana
}
