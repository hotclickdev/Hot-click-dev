/**
 * Interruptores de funciones en construcción (VITE_FF_*). Apagados por defecto:
 * solo el valor exacto "true" los enciende. Se leen en cada llamada para poder probarlos.
 */
export function contenidoActivo(): boolean {
  return import.meta.env.VITE_FF_CONTENIDO === 'true'
}
