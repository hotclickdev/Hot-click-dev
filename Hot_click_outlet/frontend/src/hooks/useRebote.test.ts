import { describe, expect, it } from 'vitest'
import { siguienteRebote } from './useRebote'

describe('siguienteRebote', () => {
  it('anima solo cuando el valor sube', () => {
    const a = siguienteRebote({ valor: 0, golpes: 0 }, 1)
    expect(a).toEqual({ valor: 1, golpes: 1 })
    expect(siguienteRebote(a, 1)).toBe(a)
    expect(siguienteRebote(a, 0)).toEqual({ valor: 0, golpes: 1 })
    expect(siguienteRebote({ valor: 0, golpes: 1 }, 3).golpes).toBe(2)
  })
})
