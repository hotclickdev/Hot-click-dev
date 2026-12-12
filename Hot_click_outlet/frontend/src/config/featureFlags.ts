/**
 * Interruptores de funciones en construcción (VITE_FF_*). Solo el valor exacto 'true' enciende; cualquier otro valor
 * (vacío, 'TRUE', '1', ausente) deja la función apagada. Se leen en cada llamada para poder probarlos.
 */
const encendida = (valor: string | undefined): boolean => valor === 'true'

/** Contenido del vendedor (fotos, video y textos con revisión). Requiere el interruptor del servidor. */
export function contenidoActivo(): boolean {
  return encendida(import.meta.env.VITE_FF_CONTENIDO)
}

/** Navegación nueva del comprador («Mixto 4»): pestañas Marcas, Productos y Explorar en el inicio y `/contenido/:id`. */
export const navegacionV2Activa = (): boolean => encendida(import.meta.env.VITE_FF_NAVEGACION_V2)

/**
 * Ficha de producto nueva (asesor en línea, «Lo importante», pestañas) y perfil de tienda con estilo propio (#732).
 * Separada de la navegación (D-02) para poder encender una sin la otra.
 */
export const fichaV2Activa = (): boolean => encendida(import.meta.env.VITE_FF_FICHA_V2)
