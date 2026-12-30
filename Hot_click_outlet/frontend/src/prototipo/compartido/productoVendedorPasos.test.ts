import { describe, expect, it } from 'vitest'
import {
  pasosProducto,
  validarPasoProducto,
  type DatosPasoProducto,
} from './productoVendedorPasos'

const base: DatosPasoProducto = {
  personalizado: false,
  nombre: '',
  categoriaId: '',
  compra: '',
  venta: '',
  stock: '',
  descripcion: '',
  instrucciones: '',
  modoPrecio: 'COTIZACION',
  precioMin: '',
  precioMax: '',
}

describe('productoVendedorPasos', () => {
  it('pasosProducto distingue catálogo, personalizado y editar', () => {
    expect(pasosProducto(false, false).map((p) => p.id)).toEqual(['foto', 'identidad', 'precios', 'detalle'])
    expect(pasosProducto(true, false).map((p) => p.id)).toEqual(['foto', 'identidad', 'cobro', 'detalle'])
    expect(pasosProducto(false, true).at(-1)?.id).toBe('estado')
  })

  it('bloquea identidad sin nombre ni categoría', () => {
    expect(validarPasoProducto(1, base, false)).toBe('Escribí el nombre del producto.')
    expect(
      validarPasoProducto(1, { ...base, nombre: 'Camiseta' }, false),
    ).toBe('Seleccioná una categoría.')
  })

  it('bloquea precios de catálogo sin venta', () => {
    expect(
      validarPasoProducto(2, { ...base, nombre: 'X', categoriaId: '1', venta: '0' }, false),
    ).toBe('Indicá el precio de venta.')
  })

  it('exige stock en detalle de catálogo', () => {
    expect(
      validarPasoProducto(3, { ...base, nombre: 'X', categoriaId: '1', venta: '1000', stock: '0' }, false),
    ).toBe('Indicá el stock (mínimo 1 para que se vea en el catálogo).')
  })

  it('permite editar stock 0 y bloquea vacío, negativo y decimales', () => {
    const datos = { ...base, nombre: 'X', categoriaId: '1', venta: '1000' }
    expect(validarPasoProducto(3, { ...datos, stock: '0' }, true)).toBeNull()
    expect(validarPasoProducto(3, { ...datos, stock: '' }, true)).toBe('Indicá el stock (podés usar 0 si está agotado).')
    expect(validarPasoProducto(3, { ...datos, stock: '-1' }, true)).toBe('El stock no puede ser negativo.')
    expect(validarPasoProducto(3, { ...datos, stock: '1.5' }, true)).toBe('El stock va en unidades enteras, sin decimales.')
  })

  it('no deja avanzar con precios o stock sobre el tope ni con decimales', () => {
    expect(validarPasoProducto(2, { ...base, venta: '50000000' }, false)).toBeNull()
    expect(validarPasoProducto(2, { ...base, venta: '50000001' }, false)).toContain('precio de venta no puede superar')
    expect(validarPasoProducto(2, { ...base, compra: '10.5', venta: '1000' }, false)).toContain('sin decimales')
    expect(validarPasoProducto(3, { ...base, stock: '1000001' }, false)).toContain('El stock no puede superar')
  })

  it('en personalizados revisa solo los campos del modo de cobro elegido', () => {
    const pers = { ...base, personalizado: true, precioMin: '100', precioMax: '50000001' }
    expect(validarPasoProducto(2, { ...pers, modoPrecio: 'RANGO' }, false)).toContain('precio máximo no puede superar')
    expect(validarPasoProducto(2, { ...pers, modoPrecio: 'COTIZACION' }, false)).toBeNull()
    expect(validarPasoProducto(2, { ...pers, modoPrecio: 'FIJO', venta: '1000.5' }, false)).toContain('sin decimales')
  })
})
