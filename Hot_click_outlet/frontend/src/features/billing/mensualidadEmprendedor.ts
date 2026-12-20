/** Aviso de la mensualidad opcional del plan Emprendedor (V300). El backend decide si se muestra y el monto. */
export type MensualidadEmprendedor = {
  montoCrc: number
  moneda: string
  cobroDesde: string
  diasGratisRestantes?: number
  gratisHasta?: string
}

export type VistaMensualidad = {
  /** Clave i18n del texto principal. */
  clave: 'mensualidadEmprendedor.conGratis' | 'mensualidadEmprendedor.sinGratis'
  monto: number
  moneda: string
  dias: number
}

/**
 * Lee el bloque `emprendedorMensual` de /billing/suscripcion. Devuelve null (no se muestra nada) si falta o viene
 * mal formado: con el interruptor apagado el backend no lo envía. Nada de esto decide dinero: solo se pinta lo que llega.
 */
export function vistaMensualidad(info: unknown): VistaMensualidad | null {
  if (!info || typeof info !== 'object') return null
  const bloque = (info as { emprendedorMensual?: Partial<MensualidadEmprendedor> }).emprendedorMensual
  if (!bloque || typeof bloque.montoCrc !== 'number' || !(bloque.montoCrc > 0) || typeof bloque.moneda !== 'string') {
    return null
  }
  const dias = typeof bloque.diasGratisRestantes === 'number' ? Math.max(0, Math.floor(bloque.diasGratisRestantes)) : 0
  return {
    clave: dias > 0 ? 'mensualidadEmprendedor.conGratis' : 'mensualidadEmprendedor.sinGratis',
    monto: bloque.montoCrc,
    moneda: bloque.moneda,
    dias,
  }
}
