export type ResultadoCompartir = 'compartido' | 'copiado' | 'cancelado' | 'error'

/** Copia el enlace al portapapeles; false si el portapapeles no existe o falla la copia. */
async function copiarEnlace(url: string): Promise<boolean> {
  if (!navigator.clipboard) return false
  try {
    await navigator.clipboard.writeText(url)
    return true
  } catch {
    return false
  }
}

/** Comparte la ficha con el menú nativo; si el menú falla, copia el enlace al portapapeles. */
export async function compartirProducto(titulo: string): Promise<ResultadoCompartir> {
  const url = window.location.href
  if (navigator.share) {
    try {
      await navigator.share({ title: titulo, url })
      return 'compartido'
    } catch (err) {
      // AbortError: la persona canceló el menú. InvalidStateError: ya hay un menú abierto.
      const nombre = (err as { name?: string } | null)?.name
      if (nombre === 'AbortError') return 'cancelado'
      if (nombre === 'InvalidStateError') return 'error'
      // Otro fallo del menú (p. ej. NotAllowedError): copiar el enlace como respaldo.
      return (await copiarEnlace(url)) ? 'copiado' : 'error'
    }
  }
  return (await copiarEnlace(url)) ? 'copiado' : 'error'
}
