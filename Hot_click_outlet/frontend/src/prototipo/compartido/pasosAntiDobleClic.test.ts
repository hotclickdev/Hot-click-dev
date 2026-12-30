import { describe, expect, it } from 'vitest'
import { ARMADO_FINAL_MS, finalArmado } from './pasosAntiDobleClic'

describe('finalArmado', () => {
  it('ignora la repetición de un doble clic que llega pegada al cambio de paso', () => {
    expect(finalArmado(1000, 1000 + 150, 2)).toBe(false)
    expect(finalArmado(1000, 1000 + ARMADO_FINAL_MS, 2)).toBe(true)
  })

  it('un primer clic deliberado cuenta aunque llegue enseguida (QA P1-10)', () => {
    expect(finalArmado(1000, 1000 + 50, 1)).toBe(true)
    expect(finalArmado(1000, 1000 + 50)).toBe(true)
  })

  it('el teclado (detail 0) tampoco se descarta', () => {
    expect(finalArmado(1000, 1000 + 50, 0)).toBe(true)
  })
})
