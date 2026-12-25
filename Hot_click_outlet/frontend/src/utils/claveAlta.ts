/** `randomUUID` solo existe en contextos seguros (https o localhost). */
function nuevaClave(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`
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
