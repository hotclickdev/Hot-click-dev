import { describe, expect, it } from 'vitest'
import { cumpleContraste, esColorClaro, razonContraste } from './contraste'

describe('contraste', () => {
  it('negro sobre blanco es 21:1 y es simétrico', () => {
    expect(razonContraste('#000000', '#ffffff')).toBeCloseTo(21, 1)
    expect(razonContraste('#ffffff', '#000')).toBeCloseTo(21, 1)
  })
  it('acento por defecto del backend no llega a 4,5:1 sobre blanco', () => {
    expect(razonContraste('#4f7cff', '#ffffff')).toBeCloseTo(3.71, 1)
    expect(cumpleContraste('#4f7cff', ['#f8f9fb'])).toBe(false)
  })
  it('azul de enlace del manual pasa en claro', () => {
    expect(cumpleContraste('#1747A8', ['#f8f9fb', '#ffffff'])).toBe(true)
  })
  it('valores inválidos no pasan', () => {
    expect(razonContraste('rojo', '#fff')).toBeNull()
    expect(cumpleContraste('url(x)', ['#fff'])).toBe(false)
  })
  it('detecta fondos claros de tienda', () => {
    expect(esColorClaro('#efe4d2')).toBe(true)
    expect(esColorClaro('#1f1611')).toBe(false)
    expect(esColorClaro('#0b1324')).toBe(false)
  })
})
