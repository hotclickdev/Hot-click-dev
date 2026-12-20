import { describe, expect, it } from 'vitest'
import { avanceCifra } from '@/utils/movimiento'

describe('avanceCifra', () => {
  it('va de 0 a 1 sin pasarse y frena al final', () => {
    expect(avanceCifra(0)).toBe(0)
    expect(avanceCifra(1)).toBe(1)
    expect(avanceCifra(2)).toBe(1)
    expect(avanceCifra(0.5)).toBeGreaterThan(0.5)
  })
})
