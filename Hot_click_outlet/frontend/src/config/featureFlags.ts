/**
 * Interruptores de funciones en construcción. Solo el valor exacto 'true' enciende; cualquier otro valor
 * (vacío, 'TRUE', '1', ausente) deja la función apagada.
 */
const encendida = (valor: string | undefined): boolean => valor === 'true'

/** Navegación nueva del comprador («Mixto 4»): pestañas Marcas, Productos y Explorar en el inicio y `/contenido/:id`. */
export const navegacionV2Activa = (): boolean => encendida(import.meta.env.VITE_FF_NAVEGACION_V2)
