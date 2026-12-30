import { describe, expect, it } from 'vitest'
import { etiquetaPrecioChat, ofertaUsable, requiereFichaEncargo } from './chatProductoPrecio'

describe('ofertaChat', () => {
  it('oferta menor que el precio se usa y se tacha el precio normal', () => {
    const p = { precio: 15000, precioOferta: 12000 }
    expect(ofertaUsable(p)).toBe(12000)
    expect(etiquetaPrecioChat(p)).toContain('12')
  })

  it('oferta igual o mayor que el precio se ignora y muestra el precio sin tachado', () => {
    expect(ofertaUsable({ precio: 10000, precioOferta: 10000 })).toBeNull()
    expect(ofertaUsable({ precio: 10000, precioOferta: 12000 })).toBeNull()
    expect(etiquetaPrecioChat({ precio: 10000, precioOferta: 12000 })).toContain('10')
  })

  it('oferta 0 o nula no se usa', () => {
    expect(ofertaUsable({ precio: 10000, precioOferta: 0 })).toBeNull()
    expect(ofertaUsable({ precio: 10000, precioOferta: null })).toBeNull()
    expect(etiquetaPrecioChat({ precio: 10000, precioOferta: 0 })).toContain('10')
  })

  it('sin precio de venta válido conserva la oferta mayor que 0', () => {
    const p = { precio: null, precioOferta: 8000 }
    expect(ofertaUsable(p)).toBe(8000)
    expect(etiquetaPrecioChat(p)).toContain('8')
  })

  it('precioEtiqueta propio manda y no tacha otro precio', () => {
    const p = { precio: 15000, precioOferta: 12000, precioEtiqueta: 'A convenir' }
    expect(etiquetaPrecioChat(p)).toBe('A convenir')
  })

  it('encargo a cotizar no usa oferta ni carrito', () => {
    const p = {
      precio: 15000,
      precioOferta: 12000,
      esPersonalizado: true,
      modoPrecioPersonalizado: 'COTIZACION' as const,
    }
    expect(etiquetaPrecioChat(p)).toBe('A cotizar')
    expect(requiereFichaEncargo(p)).toBe(true)
  })
})
