import { createRequire } from 'node:module'
import { describe, expect, it } from 'vitest'
import {
  PATRONES_CODE128,
  PATRON_PARADA_CODE128,
  anchosCode128,
  barrasCode128,
  esCodigoValido,
  valoresCode128,
} from './code128'

describe('tabla Code 128', () => {
  it('tiene 106 símbolos de datos/inicio, todos distintos', () => {
    expect(PATRONES_CODE128).toHaveLength(106)
    expect(new Set(PATRONES_CODE128).size).toBe(106)
  })

  it.each(PATRONES_CODE128.map((p, i) => [i, p] as const))('símbolo %i (%s): 11 módulos, 3 barras y 3 espacios, paridad par de barras', (_i, p) => {
    const d = [...p].map(Number)
    expect(d).toHaveLength(6)
    expect(d.reduce((a, b) => a + b, 0)).toBe(11)
    // Posiciones pares = barras: en Code 128 la suma de módulos negros es par.
    expect((d[0] + d[2] + d[4]) % 2).toBe(0)
  })

  it('la parada suma 13 módulos', () => {
    expect([...PATRON_PARADA_CODE128].map(Number).reduce((a, b) => a + b, 0)).toBe(13)
  })
})

describe('codificación', () => {
  it('calcula el dígito de control (inicio B + suma ponderada módulo 103)', () => {
    // "A": 104 + 33*1 = 137 -> 137 mod 103 = 34
    expect(valoresCode128('A')).toEqual([104, 33, 34])
    // "12": 104 + 17*1 + 18*2 = 157 -> 54
    expect(valoresCode128('12')).toEqual([104, 17, 18, 54])
  })

  it('valida solo ASCII imprimible y hasta 40 caracteres', () => {
    expect(esCodigoValido('SKU-001 ab')).toBe(true)
    expect(esCodigoValido('')).toBe(false)
    expect(esCodigoValido('camión')).toBe(false)
    expect(esCodigoValido('a\tb')).toBe(false)
    expect(esCodigoValido('x'.repeat(41))).toBe(false)
    expect(() => anchosCode128('camión')).toThrow()
  })

  it('el total de módulos es 11 por símbolo + parada + silencio', () => {
    const valor = '7501031311309'
    const { modulos } = barrasCode128(valor)
    expect(modulos).toBe((valor.length + 2) * 11 + 13 + 20)
  })
})

describe('lectura real con ZXing', () => {
  const requerirDesdeBrowser = createRequire(createRequire(import.meta.url).resolve('@zxing/browser'))
  // @zxing/library llega como dependencia de @zxing/browser (la usa el lector de cámara); solo se carga en la prueba.
  const zx = requerirDesdeBrowser('@zxing/library') as {
    RGBLuminanceSource: new (px: Uint8ClampedArray, ancho: number, alto: number) => object
    HybridBinarizer: new (fuente: object) => object
    BinaryBitmap: new (b: object) => object
    MultiFormatReader: new () => { setHints(h: Map<unknown, unknown>): void; decode(m: object): { getText(): string } }
    DecodeHintType: { POSSIBLE_FORMATS: unknown }
    BarcodeFormat: { CODE_128: unknown }
  }

  function decodificar(valor: string): string {
    const { barras, modulos } = barrasCode128(valor)
    const escala = 4
    const ancho = modulos * escala
    const alto = 40
    const px = new Uint8ClampedArray(ancho * alto).fill(255)
    for (const b of barras) {
      for (let y = 0; y < alto; y++) for (let x = b.x * escala; x < (b.x + b.ancho) * escala; x++) px[y * ancho + x] = 0
    }
    const fuente = new zx.RGBLuminanceSource(px, ancho, alto)
    const mapa = new zx.BinaryBitmap(new zx.HybridBinarizer(fuente))
    const lector = new zx.MultiFormatReader()
    lector.setHints(new Map([[zx.DecodeHintType.POSSIBLE_FORMATS, [zx.BarcodeFormat.CODE_128]]]))
    return lector.decode(mapa).getText()
  }

  it.each(['7501031311309', 'SKU-AB 01/x', 'Hot Click 2026', '~{}|[]', '1', '00012345'])('lee «%s» tal cual', (valor) => {
    expect(decodificar(valor)).toBe(valor)
  })
})
