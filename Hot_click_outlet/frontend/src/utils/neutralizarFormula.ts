// Activadores de fórmula (también en ancho completo: ＝ ＋ － ＠), tras ignorar lo que no se ve al inicio:
// espacios, caracteres de control e invisibles Unicode (ancho cero, word joiner U+2060, BOM, marcas de dirección…).
const INICIO_FORMULA =
  /^[\s\p{Cc}\p{Cf}\p{Default_Ignorable_Code_Point}]*[=+\-@\uFF1D\uFF0B\uFF0D\uFF20\t\r]/u
const NUMERO_LITERAL = /^[-+]?\d+(\.\d+)?$/

/** Indica si Excel/Sheets podría leer el texto como fórmula. Lo usan la exportación y la reimportación. */
export function empiezaComoFormula(texto: string): boolean {
  return INICIO_FORMULA.test(texto)
}

/**
 * Neutraliza inyección de fórmulas (CSV injection, OWASP): un texto que empieza con
 * = + - @ tab o CR se antepone con comilla simple para que Excel/Sheets lo trate como texto.
 * Los números (tipo number) y los textos puramente numéricos (p. ej. "-5.5") no se tocan.
 */
export function neutralizarFormula(v: unknown): unknown {
  if (typeof v !== 'string') return v
  if (!empiezaComoFormula(v) || NUMERO_LITERAL.test(v)) return v
  return `'${v}`
}
