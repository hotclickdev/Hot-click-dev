import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { stockPos } from '@/components/pos/productSearch/posProductSearchHelpers'
import { aProductoEmprendedor, normalizarProductoVendedor } from './catalogoVendedorApi'
import {
  aProductoListaItem,
  bodegasDeProductos,
  etiquetaBodega,
  filtrarPorBodega,
} from './productosListaHelpers'

const crudo = {
  id: 1,
  nombreProducto: 'Taza',
  precioVenta: 1000,
  precioCompra: 600,
  stockActual: 7,
  bodega: { id: 3, nombreBodega: 'Central' },
}

const fila = (datos: object) => aProductoListaItem(aProductoEmprendedor(normalizarProductoVendedor(datos as Producto)!))

describe('bodega y existencias en la lista', () => {
  it('muestra bodega y unidades', () => {
    expect(etiquetaBodega(fila(crudo))).toBe('Central · 7 u.')
  })

  it('cero unidades se muestra, no se confunde con oculto', () => {
    expect(etiquetaBodega(fila({ ...crudo, stockActual: 0 }))).toBe('Central · 0 u.')
  })

  it('lo que el servidor no envía no se inventa', () => {
    const { stockActual: _s, precioCompra: _c, ...sinDatos } = crudo
    const producto = aProductoEmprendedor(normalizarProductoVendedor(sinDatos as unknown as Producto)!)
    expect(producto.ocultaCostos).toBe(true)
    expect(producto.ocultaExistencias).toBe(true)
    expect(etiquetaBodega(aProductoListaItem(producto))).toBe('Central')
    const { bodega: _b, ...sinBodega } = crudo
    expect(etiquetaBodega(fila(sinBodega))).toBe('7 u.')
  })

  it('filtra por bodega', () => {
    const lista = [fila(crudo), fila({ ...crudo, id: 2, bodega: { id: 4, nombreBodega: 'Norte' } })]
    expect(bodegasDeProductos(lista).map((b) => b.nombre)).toEqual(['Central', 'Norte'])
    expect(filtrarPorBodega(lista, '4').map((p) => p.id)).toEqual(['2'])
    expect(filtrarPorBodega(lista, '')).toHaveLength(2)
  })

  it('en la caja, sin dato de existencias se puede vender; con cero no', () => {
    const pos = (p: object) => stockPos(p as Parameters<typeof stockPos>[0])
    expect(pos({})).toBeGreaterThan(0)
    expect(pos({ stockActual: 0 })).toBe(0)
  })
})
