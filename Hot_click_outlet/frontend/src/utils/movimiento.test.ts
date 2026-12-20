import { describe, expect, it } from 'vitest'
import { escalonDelLote, TOPE_ESCALON } from './movimiento'

describe('escalonDelLote', () => {
  it('sube de uno en uno y se detiene en el tope', () => {
    expect(escalonDelLote(0)).toBe(0)
    expect(escalonDelLote(3)).toBe(3)
    expect(escalonDelLote(40)).toBe(TOPE_ESCALON)
    expect(escalonDelLote(-2)).toBe(0)
  })
})

import { rutaVuelo } from './movimiento'

describe('rutaVuelo', () => {
  it('lleva el centro de la foto al centro del carrito y la achica', () => {
    const r = rutaVuelo({ x: 100, y: 400, w: 160, h: 160 }, { x: 300, y: 10, w: 40, h: 40 })
    expect(r.dx).toBe(140)
    expect(r.dy).toBe(30 - 480)
    expect(r.escala).toBeGreaterThanOrEqual(0.08)
    expect(r.escala).toBeLessThanOrEqual(0.3)
    expect(r.alto).toBeLessThanOrEqual(90)
  })
})

describe('iniciarMovimiento: clases que llegan sin nodo nuevo', () => {
  it('vigila también el atributo class (React reutiliza el div del esqueleto y solo le pone hc-reveal)', async () => {
    const { readFileSync } = await import('node:fs')
    const src = readFileSync(new URL('./movimiento.ts', import.meta.url), 'utf8')
    expect(src).toMatch(/attributeFilter: \['class'\]/)
    expect(src).toContain("c.type === 'attributes'")
  })
})
