import { describe, expect, it } from 'vitest'
import { denormalizeProduct } from './productService'

describe('denormalizeProduct - stockBase (A3)', () => {
  it('envia stockBase al editar para que el backend aplique un ajuste relativo', () => {
    const dto = denormalizeProduct({ nombre: 'Taza', precioVenta: 1000, stock: 15, stockBase: 10 })
    expect(dto.stockActual).toBe(15)
    expect((dto as { stockBase?: number }).stockBase).toBe(10)
  })

  it('sin stockBase (alta, importaciones) no lo incluye', () => {
    const dto = denormalizeProduct({ nombre: 'Taza', precioVenta: 1000, stock: 5 })
    expect('stockBase' in dto).toBe(false)
  })

  it('stockBase 0 se conserva', () => {
    const dto = denormalizeProduct({ nombre: 'Taza', precioVenta: 1000, stock: 3, stockBase: 0 })
    expect((dto as { stockBase?: number }).stockBase).toBe(0)
  })
})
