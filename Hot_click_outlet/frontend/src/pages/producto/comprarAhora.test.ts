import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { decidirComprarAhora, ofreceComprarAhora } from './comprarAhora'

const base = { id: 1, nombre: 'Mouse', precio: 5000, stock: 4, talla: null } as unknown as Producto
const con = (extra: Partial<Producto>) => ({ ...base, ...extra }) as Producto

describe('decidirComprarAhora', () => {
  it('producto normal con stock: compra directa', () => {
    expect(decidirComprarAhora(base, false)).toBe('comprar')
    expect(ofreceComprarAhora(base)).toBe(true)
  })

  it('agotado: no hay nada que comprar', () => {
    expect(decidirComprarAhora(con({ stock: 0 }), true)).toBe('sin-stock')
    expect(ofreceComprarAhora(con({ stock: 0 }))).toBe(false)
  })

  it('con varias tallas pide elegir primero; ya elegida, compra', () => {
    const camisa = con({ talla: 'S-M-L' })
    expect(decidirComprarAhora(camisa, false)).toBe('elegir-talla')
    expect(decidirComprarAhora(camisa, true)).toBe('comprar')
  })

  it('con una sola talla no hace falta elegir', () => {
    expect(decidirComprarAhora(con({ talla: 'M' }), false)).toBe('comprar')
  })

  it('personalizado o a cotizar tiene su propio camino (encargo): no aplica', () => {
    expect(decidirComprarAhora(con({ esPersonalizado: true, modoPrecioPersonalizado: 'FIJO' }), true)).toBe('no-aplica')
    expect(decidirComprarAhora(con({ esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' }), true)).toBe('no-aplica')
  })
})
