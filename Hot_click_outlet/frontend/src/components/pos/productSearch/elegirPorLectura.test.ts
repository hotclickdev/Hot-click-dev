import { describe, expect, it } from 'vitest'
import { elegirPorLectura, type ProductoPos } from './posProductSearchHelpers'

const p = (id: number, extra: Partial<ProductoPos> = {}) =>
  ({ id, nombre: `P${id}`, barcode: null, sku: null, stockActual: 5, ...extra }) as ProductoPos

describe('elegirPorLectura (Enter en el buscador de la caja)', () => {
  it('manda el código de barras exacto aunque haya otros parecidos por nombre', () => {
    const martillo = p(2, { barcode: '7501002' })
    expect(elegirPorLectura([p(1, { nombre: 'Caja 7501002' }), martillo], ' 7501002 '))
      .toEqual({ tipo: 'agregar', producto: martillo })
  })

  it('el código de barras gana al SKU de otro producto', () => {
    const porBarras = p(1, { barcode: '1234' })
    expect(elegirPorLectura([p(2, { sku: '1234' }), porBarras], '1234')).toEqual({ tipo: 'agregar', producto: porBarras })
  })

  it('sin código exacto agrega solo si hay un único resultado', () => {
    const unico = p(1)
    expect(elegirPorLectura([unico], 'mouse')).toEqual({ tipo: 'agregar', producto: unico })
    expect(elegirPorLectura([p(1), p(2)], 'mouse').tipo).toBe('varios')
    expect(elegirPorLectura([], 'mouse')).toEqual({ tipo: 'ninguno' })
  })

  it('dos productos con el mismo código no se eligen al azar', () => {
    expect(elegirPorLectura([p(1, { barcode: '99' }), p(2, { barcode: '99' }), p(3)], '99'))
      .toMatchObject({ tipo: 'varios', lista: [{ id: 1 }, { id: 2 }] })
  })

  it('sin existencias no se agrega', () => {
    expect(elegirPorLectura([p(1, { barcode: '99', stockActual: 0 })], '99').tipo).toBe('sinStock')
  })
})
