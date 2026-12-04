/**
 * Interruptores del frontend. Solo el texto exacto 'true' enciende una bandera; cualquier otro valor
 * (vacío, 'TRUE', '1', 'false') la deja apagada.
 */
export function navegacionV2Activa(): boolean {
  return import.meta.env.VITE_FF_NAVEGACION_V2 === 'true'
}
