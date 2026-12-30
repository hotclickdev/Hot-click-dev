export type VarianteBienvenida = 'admin' | 'seller' | 'visitante'

const BASE = 'admin.vendedor.guias.bienvenida'

const CLAVE_TEXTO: Readonly<Record<VarianteBienvenida, string>> = {
  seller: 'textoSeller',
  visitante: 'textoVisitante',
  admin: 'textoAdmin',
}

/** Clave i18n + valores del título de bienvenida (con o sin nombre; trato neutro). */
export function claveTituloBienvenida(
  variante: VarianteBienvenida,
  nombre?: string,
): { clave: string; valores?: { nombre: string } } {
  return nombre ? { clave: `${BASE}.${variante}Nombre`, valores: { nombre } } : { clave: `${BASE}.${variante}` }
}

export function claveTextoBienvenida(variante: VarianteBienvenida): string {
  return `${BASE}.${CLAVE_TEXTO[variante]}`
}

/** Texto del botón principal del spotlight: siguiente paso, o cierre («listo» si se abrió a mano). */
export function textoBotonPaso(esUltimo: boolean, forzado: boolean): 'siguiente' | 'listo' | 'entendido' {
  if (!esUltimo) return 'siguiente'
  return forzado ? 'listo' : 'entendido'
}
