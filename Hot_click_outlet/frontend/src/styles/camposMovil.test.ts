import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

/**
 * Campos en móvil (Safari de iPhone hace zoom al enfocar campos con letra < 16 px):
 * `CLASE_ENTRADA` usa 16 px por debajo del corte lg y conserva 15 px en escritorio;
 * `.hc-input` va a 16 px de letra y 44 px de alto en pantallas < 1024 px, sin tocar `.hc-btn`.
 */
const CLASE_ENTRADA = readFileSync(new URL('../pages/auth/claseEntradaCuenta.ts', import.meta.url), 'utf8')
const INDEX_CSS = readFileSync(new URL('../index.css', import.meta.url), 'utf8')

describe('tamaño de campos en móvil (sin zoom de iPhone)', () => {
  it('CLASE_ENTRADA calcula 16 px en ancho de 390 px', () => {
    expect(CLASE_ENTRADA).toMatch(/(?<![\w-])text-\[16px\]/)
    expect(CLASE_ENTRADA).not.toMatch(/(?<!lg:)text-\[(?:14|15)px\]/)
  })

  it('CLASE_ENTRADA conserva 15 px en escritorio (desde el corte lg), igual que antes', () => {
    expect(CLASE_ENTRADA).toContain('lg:text-[15px]')
  })

  it('index.css pone .hc-input en 16 px de letra y 44 px (2.75rem) de alto en pantallas < 1024 px', () => {
    const bloque = INDEX_CSS.match(/@media \(max-width: 1023\.98px\) \{\s*\.hc-input \{([^}]*)\}\s*\}/)
    expect(bloque).not.toBeNull()
    expect(bloque![1]).toContain('font-size: 1rem;')
    expect(bloque![1]).toContain('height: 2.75rem;')
  })

  it('.hc-input en escritorio sigue en 0.875rem y 2.5rem, igual que antes', () => {
    const bloque = INDEX_CSS.match(/(^|\n)\.hc-input \{([^}]*)\}/)!
    expect(bloque[2]).toContain('font-size: 0.875rem;')
    expect(bloque[2]).toContain('height: 2.5rem;')
  })

  it('ninguna regla posterior a la media query pisa el tamaño de .hc-input', () => {
    const bloque = INDEX_CSS.match(/@media \(max-width: 1023\.98px\) \{\s*\.hc-input \{([^}]*)\}\s*\}/)!
    const despues = INDEX_CSS.slice(bloque!.index! + bloque![0].length)
    expect(despues).not.toMatch(/(^|\n)\.hc-input \{/)
  })

  it('ningún textarea usa la clase .hc-input (la altura de 44 px es solo para inputs)', () => {
    expect(INDEX_CSS).not.toMatch(/textarea[^{]*\.hc-input(?![-\w])/)
    expect(CLASE_ENTRADA).toContain('hc-input-libre')
  })

  it('no toca .hc-btn ni el foco de .hc-input', () => {
    expect(INDEX_CSS).toContain('.hc-btn {')
    expect(INDEX_CSS).toContain('.hc-input:focus {')
  })
})
