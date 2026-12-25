import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { neutralizarFormula } from './importExport'

describe('neutralizarFormula', () => {
  it.each(['=1+1', '+cmd|x', '-2+3', '@SUM(A1)', '\tx', '\rx'])('prefija %j', (v) => {
    expect(neutralizarFormula(v)).toBe(`'${v}`)
  })
  it('no toca números ni textos numéricos ni texto normal', () => {
    expect(neutralizarFormula(-5.5)).toBe(-5.5)
    expect(neutralizarFormula('-5.5')).toBe('-5.5')
    expect(neutralizarFormula('+12')).toBe('+12')
    expect(neutralizarFormula('Hola =x')).toBe('Hola =x')
    expect(neutralizarFormula(null)).toBeNull()
  })
})

describe('exportCSV', () => {
  it('escribe fórmulas neutralizadas y negativos numéricos intactos', async () => {
    let blob: Blob | undefined
    URL.createObjectURL = ((b: Blob) => { blob = b; return 'blob:x' }) as typeof URL.createObjectURL
    URL.revokeObjectURL = () => {}
    vi.stubGlobal('document', { createElement: () => ({ click: () => {} }) })
    const { exportCSV } = await import('./importExport')
    exportCSV([{ n: '=HYPERLINK("x")', m: -3 }], 'f')
    const txt = await blob!.text()
    expect(txt).toContain(`"'=HYPERLINK(""x"")",-3`)
  })
})

describe('Carga masiva', () => {
  it('el encabezado de productos no enlaza a la ruta inexistente', () => {
    const src = readFileSync(resolve(__dirname, '../pages/admin/productos/ProductosHeader.tsx'), 'utf8')
    expect(src).not.toContain('carga-masiva')
  })
})
