import { describe, expect, it } from 'vitest'
import { denormalizeProduct } from './productService'
import { stockBaseParaGuardar } from '@/pages/admin/productos/productosHelpers'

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

describe('stockBaseParaGuardar (S-2)', () => {
  it('sin guardado previo usa el stock que cargo el formulario', () => {
    expect(stockBaseParaGuardar(null, { id: 1, stock: 10 })).toBe(10)
  })

  it('tras un guardado exitoso (aunque falle la sincronizacion de imagenes) usa el stock ya guardado', () => {
    // primer guardado: base 10, usuario pone 15 -> delta 5; update ok => base pasa a 15
    const guardado = { id: 1, base: 15 }
    const dto = denormalizeProduct({ nombre: 'Taza', precioVenta: 1000, stock: 15, stockBase: stockBaseParaGuardar(guardado, { id: 1, stock: 10 }) })
    expect(dto.stockActual - ((dto as { stockBase?: number }).stockBase ?? 0)).toBe(0)
  })

  it('el guardado de otro producto no se mezcla', () => {
    expect(stockBaseParaGuardar({ id: 1, base: 15 }, { id: 2, stock: 3 })).toBe(3)
  })
})
