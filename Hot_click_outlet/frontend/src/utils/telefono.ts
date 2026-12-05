/**
 * Formato único de teléfonos de Costa Rica para mostrar: `0000-0001` (decisión R2, 2-oct-2026).
 * El valor guardado no cambia (`+50600000001` en el checkout); esto es solo presentación.
 */

export const PREFIJO_CR = '+506'
const DIGITOS_CR = 8

/** Dígitos locales: quita el prefijo `+506` / `506` y todo lo que no sea dígito. Máximo 8. */
export function digitosTelefonoCR(valor: string | null | undefined): string {
  const solo = (valor ?? '').replace(/\D/g, '')
  const local = solo.length > DIGITOS_CR && solo.startsWith('506') ? solo.slice(3) : solo
  return local.slice(0, DIGITOS_CR)
}

/**
 * `0000-0001`. Con menos de 8 dígitos (mientras se escribe) agrega el guion después del cuarto.
 * Si el valor no es un número de Costa Rica (más de 8 dígitos sin prefijo 506), se devuelve tal cual.
 */
export function formatTelefonoCR(valor: string | null | undefined): string {
  const texto = (valor ?? '').trim()
  const solo = texto.replace(/\D/g, '')
  const esCR = solo.length <= DIGITOS_CR || (solo.startsWith('506') && solo.length === DIGITOS_CR + 3)
  if (!esCR) return texto
  const d = digitosTelefonoCR(texto)
  return d.length > 4 ? `${d.slice(0, 4)}-${d.slice(4)}` : d
}

/** Texto pegado en un campo de teléfono: si es un número de CR (8 dígitos, con o sin +506) devuelve `+506XXXXXXXX`. */
export function pegadoTelefonoCR(texto: string | null | undefined): string | null {
  const solo = (texto ?? '').replace(/\D/g, '')
  const esCR = solo.length === DIGITOS_CR || (solo.length === DIGITOS_CR + 3 && solo.startsWith('506'))
  return esCR ? `${PREFIJO_CR}${digitosTelefonoCR(solo)}` : null
}

/**
 * Texto que entra a un campo con `+506` fijo (`forceDialCode`) por un camino que la librería rechaza:
 * seleccionar todo y escribir, o llenar/autocompletar de golpe. Devuelve `+506XXXXXXXX`, o null si no aplica
 * (el valor no es de Costa Rica o el dato no trae dígitos) y entonces manda la librería.
 * `inicio` y `fin` son la selección del campo; lo que cae sobre el prefijo no se toca.
 */
export function insertarEnTelefonoCR(
  actual: string,
  inicio: number,
  fin: number,
  dato: string | null | undefined,
): string | null {
  const prefijo = /^\+506 ?/.exec(actual)?.[0]
  if (!prefijo) return null
  const nuevos = (dato ?? '').replace(/\D/g, '')
  if (!nuevos) return null
  const local = actual.slice(prefijo.length)
  const desde = Math.max(inicio, prefijo.length) - prefijo.length
  const hasta = Math.max(fin, prefijo.length) - prefijo.length
  const antes = local.slice(0, desde).replace(/\D/g, '')
  const despues = local.slice(hasta).replace(/\D/g, '')
  // Un número completo con +506 delante reemplaza todo; no se suma a lo que ya había.
  const completo = antes === '' && nuevos.length === DIGITOS_CR + 3 && nuevos.startsWith('506')
  const digitos = `${antes}${completo ? nuevos.slice(3) : nuevos}${despues}`.slice(0, DIGITOS_CR)
  return `${PREFIJO_CR}${digitos}`
}
