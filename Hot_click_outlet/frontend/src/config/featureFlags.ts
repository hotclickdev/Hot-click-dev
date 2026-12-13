/**
 * Interruptores de funciones (VITE_FF_*). Se leen en cada llamada para poder probarlos.
 * - `VITE_FF_CONTENIDO`: solo el valor exacto 'true' enciende; cualquier otro valor (vacío, 'TRUE', '1', ausente) apaga.
 * - `VITE_FF_FICHA_V2` (ficha de producto nueva, encendida por el dueño el 2026-12-13): 'true' enciende, 'false' apaga y
 *   sin valor (vacío o ausente) queda ENCENDIDA en la compilación de producción (`import.meta.env.PROD`) y apagada en
 *   desarrollo y en las pruebas unitarias.
 * - `VITE_FF_NAVEGACION_V2` (pestañas Marcas / Productos / Explorar): el dueño la apagó el 2026-12-13 porque no seguía el
 *   prototipo. Solo el valor exacto 'true' la enciende; sin valor queda APAGADA también en producción hasta que el
 *   diseño nuevo quede fiel al prototipo. Como `static/` va compilado en el repositorio, para cambiarla hay que
 *   compilar y volver a subir `static/`.
 */
const encendida = (valor: string | undefined): boolean => valor === 'true'

/** 'true' enciende, 'false' apaga; cualquier otro valor usa el valor por defecto. */
export const interruptor = (valor: string | undefined, porDefecto: boolean): boolean =>
  valor === 'true' ? true : valor === 'false' ? false : porDefecto

/** El compilado de producción trae el diseño nuevo encendido; desarrollo y pruebas unitarias, apagado. */
const disenoNuevoPorDefecto = (): boolean => import.meta.env.PROD === true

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
export const fichaV2Activa = (): boolean => interruptor(import.meta.env.VITE_FF_FICHA_V2, disenoNuevoPorDefecto())
