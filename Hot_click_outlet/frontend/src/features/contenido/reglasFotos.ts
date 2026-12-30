/** «Entendí» de las reglas de fotos: la primera vez hay que marcarlo antes de habilitar la subida. */
export const CLAVE_REGLAS_FOTOS = 'hc-contenido-reglas-fotos-v1'

export function reglasAceptadas(): boolean {
  try {
    return localStorage.getItem(CLAVE_REGLAS_FOTOS) === '1'
  } catch {
    return false
  }
}

export function aceptarReglas(): void {
  try {
    localStorage.setItem(CLAVE_REGLAS_FOTOS, '1')
  } catch {
    /* sin almacenamiento: queda aceptado solo en esta pantalla */
  }
}
