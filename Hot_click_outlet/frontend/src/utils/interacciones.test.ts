import { describe, expect, it } from 'vitest'
import { diametroOnda } from './interacciones'

describe('diametroOnda', () => {
  it('cubre la esquina más lejana desde el punto de contacto', () => {
    expect(diametroOnda({ width: 100, height: 40 }, 0, 0)).toBe(Math.ceil(Math.hypot(100, 40) * 2))
    expect(diametroOnda({ width: 100, height: 40 }, 50, 20)).toBe(Math.ceil(Math.hypot(50, 20) * 2))
  })
})
