import { describe, expect, it } from 'vitest'
import { bodegaInicial } from './bodegaProductoHelpers'

const una = [{ id: '7', nombre: 'San José' }]
const varias = [...una, { id: '9', nombre: 'Cartago' }]

describe('bodegaInicial', () => {
  it('con una sola bodega la usa sin preguntar', () => {
    expect(bodegaInicial(una, '')).toBe('7')
  })
  it('con varias marca la principal (la primera) por defecto', () => {
    expect(bodegaInicial(varias, '')).toBe('7')
  })
  it('respeta la que ya estaba elegida si sigue existiendo', () => {
    expect(bodegaInicial(varias, '9')).toBe('9')
  })
  it('si la elegida ya no existe vuelve a la principal', () => {
    expect(bodegaInicial(varias, '99')).toBe('7')
  })
  it('sin bodegas devuelve vacío y el servidor decide', () => {
    expect(bodegaInicial([], '')).toBe('')
  })
})
