import { describe, expect, it } from 'vitest'
import {
  PRECIO_MAX,
  STOCK_MAX,
  errorPrecioProducto,
  errorStockProducto,
  errorTopesProducto,
} from './limitesProducto'

describe('limitesProducto', () => {
  it('acepta el tope exacto, el cero y el campo vacío', () => {
    expect(errorPrecioProducto('precio de venta', String(PRECIO_MAX))).toBeNull()
    expect(errorPrecioProducto('precio de compra', 0)).toBeNull()
    expect(errorPrecioProducto('precio de compra', '')).toBeNull()
    expect(errorStockProducto(STOCK_MAX)).toBeNull()
    expect(errorStockProducto(undefined)).toBeNull()
  })

  it('rechaza lo que pasa del tope diciendo cuál es', () => {
    expect(errorPrecioProducto('precio de venta', PRECIO_MAX + 1)).toBe('El precio de venta no puede superar ₡50.000.000.')
    expect(errorStockProducto(String(STOCK_MAX + 1))).toBe('El stock no puede superar 1.000.000 de unidades.')
  })

  it('rechaza decimales en vez de truncarlos', () => {
    expect(errorPrecioProducto('precio de venta', '1500.75')).toBe('El precio de venta va en colones enteros, sin decimales.')
    expect(errorStockProducto('2.5')).toBe('El stock va en unidades enteras, sin decimales.')
  })

  it('rechaza negativos', () => {
    expect(errorPrecioProducto('precio de compra', -1)).toBe('El precio de compra no puede ser negativo.')
    expect(errorStockProducto('-3')).toBe('El stock no puede ser negativo.')
  })

  it('errorTopesProducto revisa compra, venta y stock', () => {
    expect(errorTopesProducto({ precioCompra: 100, precioVenta: 200, stock: 3 })).toBeNull()
    expect(errorTopesProducto({ precioCompra: PRECIO_MAX + 1, precioVenta: 200, stock: 3 })).toContain('precio de compra')
    expect(errorTopesProducto({ precioVenta: '10.5' })).toContain('precio de venta')
    expect(errorTopesProducto({ precioVenta: 200, stock: STOCK_MAX + 1 })).toContain('stock')
  })
})
