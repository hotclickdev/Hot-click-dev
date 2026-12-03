import type { KeyboardEvent, MouseEvent } from 'react'

type TeclaFondo = Pick<KeyboardEvent<HTMLDivElement>, 'key' | 'stopPropagation'>
type ClicFondo = Pick<MouseEvent<HTMLDivElement>, 'target' | 'currentTarget'>

/** Handlers de la hoja: Esc cierra (el foco vive atrapado dentro del diálogo) y solo un clic directo en el fondo cierra. */
export function manejadoresFondo(onCancelar: () => void) {
  return {
    alTeclear: (e: TeclaFondo) => { if (e.key === 'Escape') { e.stopPropagation(); onCancelar() } },
    alClicFondo: (e: ClicFondo) => { if (e.target === e.currentTarget) onCancelar() },
  }
}
