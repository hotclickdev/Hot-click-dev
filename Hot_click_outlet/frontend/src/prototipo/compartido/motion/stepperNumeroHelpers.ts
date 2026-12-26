/** Paso típico de precios en colones enteros (CRC). */
export const PASO_COLONES = 100

/** Ajusta un string numérico entero por `delta`, sin bajar de `minimo` ni pasar de `maximo`. */
export function ajustarEnteroString(valor: string, delta: number, minimo = 0, maximo = Infinity): string {
  const parseado = Number.parseInt(valor, 10)
  const base = Number.isFinite(parseado) ? parseado : 0
  return String(Math.min(maximo, Math.max(minimo, base + delta)))
}
