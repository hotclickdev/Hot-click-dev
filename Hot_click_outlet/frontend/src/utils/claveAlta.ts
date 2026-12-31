let contador = 0

/** `randomUUID` solo existe en contextos seguros (https o localhost); `getRandomValues` sirve en cualquiera. */
export function nuevaClave(): string {
  if (typeof crypto !== 'undefined') {
    if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
    if (typeof crypto.getRandomValues === 'function') {
      const bytes = crypto.getRandomValues(new Uint8Array(16))
      return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
    }
  }
  contador += 1
  return `${Date.now().toString(36)}-${contador.toString(36)}`
}

export type ClaveAlta = Readonly<{
  configPara: (cuerpo: unknown) => { headers: { 'X-Idempotency-Key': string } }
  reiniciar: () => void
}>

/**
 * N-032: clave de idempotencia del alta. El mismo contenido repite la clave (doble clic, reintento tras un corte de
 * red) y el servidor no crea otro producto; si el contenido cambia es otra alta y lleva otra clave.
 * `reiniciar` se llama al terminar bien, para poder crear a propósito otro producto igual.
 */
export function crearClaveAlta(): ClaveAlta {
  let ultima: { huella: string; clave: string } | null = null
  return {
    configPara(cuerpo) {
      const huella = JSON.stringify(cuerpo)
      if (ultima?.huella !== huella) ultima = { huella, clave: nuevaClave() }
      return { headers: { 'X-Idempotency-Key': ultima.clave } }
    },
    reiniciar() {
      ultima = null
    },
  }
}
