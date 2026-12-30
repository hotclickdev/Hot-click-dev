type EntradaTeclaMazo = {
  key: string
  altKey?: boolean
  ctrlKey?: boolean
  metaKey?: boolean
  shiftKey?: boolean
  repeat?: boolean
  defaultPrevented?: boolean
  foco?: ElementoFoco | null
  hayVentana?: boolean
}

/** Lo mínimo que se lee del elemento con foco (sirve para `document.activeElement` y para simularlo). */
export type ElementoFoco = {
  tagName: string
  isContentEditable?: boolean
  getAttribute?: (nombre: string) => string | null
}

/** 'meGusta' (→), 'saltar' (←) o null si el mazo no debe atender la tecla. */
export type AccionTeclaMazo = 'meGusta' | 'saltar'

/** Roles que usan las flechas para sí mismos (moverse dentro del control). */
const ROLES_CON_FLECHAS = new Set(['slider', 'spinbutton', 'combobox', 'listbox', 'menu', 'radiogroup'])

/**
 * true si el foco está en algo que las flechas ya manejan: campo de texto, selector,
 * control deslizante o contenido editable (H-…: escribir en el buscador no debe dar «me gusta»).
 */
export function esControlEditable(foco: ElementoFoco | null | undefined): boolean {
  if (!foco) return false
  const tag = foco.tagName.toUpperCase()
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return true
  if (foco.isContentEditable) return true
  const role = foco.getAttribute?.('role') ?? null
  return role !== null && ROLES_CON_FLECHAS.has(role)
}

/**
 * Decisión de teclado del mazo (← saltar, → me gusta): solo flechas solas, sin repetir,
 * con el foco fuera de controles, sin ventana (aria-modal) abierta y si nadie más la atendió.
 */
export function decidirTeclaMazo(entrada: EntradaTeclaMazo): AccionTeclaMazo | null {
  if (entrada.key !== 'ArrowRight' && entrada.key !== 'ArrowLeft') return null
  if (entrada.altKey || entrada.ctrlKey || entrada.metaKey || entrada.shiftKey) return null
  if (entrada.repeat) return null
  if (entrada.defaultPrevented) return null
  if (entrada.hayVentana) return null
  if (esControlEditable(entrada.foco)) return null
  return entrada.key === 'ArrowRight' ? 'meGusta' : 'saltar'
}
