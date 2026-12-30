import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const dir = dirname(fileURLToPath(import.meta.url))

/** Devuelve los bloques `<input ... />` del archivo. */
function inputs(fuente: string): string[] {
  return fuente.match(/<input\b[\s\S]*?\/>/g) ?? []
}

describe('buscador del header de escritorio: ARIA válido (barrido a11y B17)', () => {
  it('el input type="search" (rol searchbox) no lleva aria-expanded, que axe marca como crítico', () => {
    const fuente = readFileSync(resolve(dir, 'HeaderEscritorio.tsx'), 'utf8')
    const buscador = inputs(fuente).find((b) => b.includes('type="search"')) ?? ''
    expect(buscador).not.toBe('')
    // Sin role="combobox", aria-expanded no está permitido en un searchbox (axe aria-allowed-attr).
    if (!buscador.includes('role="combobox"')) expect(buscador).not.toContain('aria-expanded')
    // F4-002: aria-controls solo cuando el panel existe (abierto); si no, apuntaría a un id inexistente.
    expect(buscador).toContain("aria-controls={visible ? 'resultados-busqueda' : undefined}")
  })

  it('el panel que controla existe con ese id', () => {
    const panel = readFileSync(resolve(dir, 'DesplegableBusqueda.tsx'), 'utf8')
    expect(panel).toContain('id="resultados-busqueda"')
  })
})
