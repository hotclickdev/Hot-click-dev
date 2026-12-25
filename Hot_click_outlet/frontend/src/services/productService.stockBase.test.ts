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

describe('stockBaseParaGuardar (S-2, S-4)', () => {
  it('sin guardado previo usa el stock que cargo el formulario', () => {
    expect(stockBaseParaGuardar(null, { stock: 10 })).toBe(10)
  })

  it('mismo modal tras un guardado exitoso (fallo posterior de imagenes): usa el stock ya guardado', () => {
    const editing = { stock: 10 }
    const guardado = { editing, base: 15 }
    const dto = denormalizeProduct({ nombre: 'Taza', precioVenta: 1000, stock: 15, stockBase: stockBaseParaGuardar(guardado, editing) })
    expect(dto.stockActual - ((dto as { stockBase?: number }).stockBase ?? 0)).toBe(0)
  })

  it('reabrir con stock recargado: la base vieja no se usa (la venta no se descuenta dos veces)', () => {
    const abierto1 = { stock: 10 }
    const guardado = { editing: abierto1, base: 15 } // guardo 15; luego se vendio 1 (servidor 14)
    const reabierto = { stock: 14 } // la lista se recargo: objeto nuevo
    expect(stockBaseParaGuardar(guardado, reabierto)).toBe(14)
  })
})
