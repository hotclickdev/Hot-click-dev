import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { neutralizarFormula, quitarApostrofoExport } from './importExport'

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

describe('neutralizarFormula invisibles y ancho completo', () => {
  const PELIGROSOS = [
    ' =1+1', '\u00A0=1', '\uFEFF@x', '\u200B+cmd', '\uFF1D1+1',
    '\uFF0Bcmd', '\uFF0Dcmd', '\uFF20SUM(A1)', '\uFF0B1',
    '\u2060=1+1', '\u2060\uFF1D1', '\u200E=1', '\u202E=1', '\u2066@x', '\u00AD-cmd', '\u180E=1', '\uFE0F=1',
    '\u0000=1', '\u001F+cmd', ' \u2060\u200B =1',
  ]
  it.each(PELIGROSOS)('prefija %j', (v) => {
    expect(neutralizarFormula(v)).toBe(`'${v}`)
  })
  it.each(PELIGROSOS)('reimportar %j devuelve el valor original', (v) => {
    expect(quitarApostrofoExport(neutralizarFormula(v))).toBe(v)
  })
  it.each(['\u2060Camisa', '\u200BHola =x', 'Talla M \uFF0B L', '😀 Gorra', 'Ñandú', ''])('no toca %j', (v) => {
    expect(neutralizarFormula(v)).toBe(v)
  })
})

describe('quitarApostrofoExport', () => {
  it('quita el apóstrofo agregado ante activadores y teléfonos +', () => {
    expect(quitarApostrofoExport("'=1+1")).toBe('=1+1')
    expect(quitarApostrofoExport("'-Nombre")).toBe('-Nombre')
    expect(quitarApostrofoExport("'+506 8888-8888")).toBe('+506 8888-8888')
    expect(quitarApostrofoExport("'@x")).toBe('@x')
  })
  it('no toca apóstrofos legítimos ni no-texto', () => {
    expect(quitarApostrofoExport("'hola")).toBe("'hola")
    expect(quitarApostrofoExport("D'Angelo")).toBe("D'Angelo")
    expect(quitarApostrofoExport(5)).toBe(5)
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
  it('cita campos con CR y punto y coma', async () => {
    let blob: Blob | undefined
    URL.createObjectURL = ((b: Blob) => { blob = b; return 'blob:x' }) as typeof URL.createObjectURL
    URL.revokeObjectURL = () => {}
    vi.stubGlobal('document', { createElement: () => ({ click: () => {} }) })
    const { exportCSV } = await import('./importExport')
    exportCSV([{ a: 'a\r=1+1', b: 'x;=1+1' }], 'f')
    const txt = await blob!.text()
    expect(txt).toContain('"a\r=1+1","x;=1+1"')
  })
})

describe('Carga masiva', () => {
  it('el encabezado de productos no enlaza a la ruta inexistente', () => {
    const src = readFileSync(resolve(__dirname, '../pages/admin/productos/ProductosHeader.tsx'), 'utf8')
    expect(src).not.toContain('carga-masiva')
  })
})
