// Activadores de fórmula, tras ignorar espacios, NBSP, BOM y espacios de ancho cero iniciales.
const INICIO_FORMULA = /^[\s\u00A0\uFEFF\u200B-\u200D]*[=+\-@\uFF1D\t\r]/
const NUMERO_LITERAL = /^[-+]?\d+(\.\d+)?$/

/**
 * Neutraliza inyección de fórmulas (CSV injection, OWASP): un texto que empieza con
 * = + - @ tab o CR se antepone con comilla simple para que Excel/Sheets lo trate como texto.
 * Los números (tipo number) y los textos puramente numéricos (p. ej. "-5.5") no se tocan.
 */
export function neutralizarFormula(v: unknown): unknown {
  if (typeof v !== 'string') return v
  if (!INICIO_FORMULA.test(v) || NUMERO_LITERAL.test(v)) return v
  return `'${v}`
}
