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
