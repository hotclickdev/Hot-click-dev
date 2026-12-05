/**
 * Interruptores de funciones en construcción (VITE_FF_*). Solo el valor exacto 'true' enciende; cualquier otro valor
 * (vacío, 'TRUE', '1', ausente) deja la función apagada. Se leen en cada llamada para poder probarlos.
 */
const encendida = (valor: string | undefined): boolean => valor === 'true'

/** Contenido del vendedor (fotos, video y textos con revisión). Requiere el interruptor del servidor. */
export function contenidoActivo(): boolean {
  return encendida(import.meta.env.VITE_FF_CONTENIDO)
}

/** Descarga de los datos del titular («Descargar mis datos», Ley 8968). Apagada: el acceso ARCO se pide por correo (Política de Privacidad). */
export const arcoDatosActivo = (): boolean => encendida(import.meta.env.VITE_FF_ARCO_DATOS)

/** Navegación nueva del comprador («Mixto 4»): pestañas Marcas, Productos y Explorar en el inicio y `/contenido/:id`. */
export const navegacionV2Activa = (): boolean => encendida(import.meta.env.VITE_FF_NAVEGACION_V2)
