import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

describe('ficha · la carga usa el mismo layout que la ficha (CLS, F4-003)', () => {
  it('el estado loading monta MainLayout con {...layout}, sin el header de portada que luego desaparece', () => {
    const src = readFileSync(resolve(__dirname, '../ProductDetailPage.tsx'), 'utf8')
    const carga = /if \(loading\) \{[\s\S]*?<MainLayout([^>]*)>/.exec(src)
    expect(carga?.[1]).toContain('{...layout}')
    expect(src).toContain("variante: 'propia'")
  })
})
