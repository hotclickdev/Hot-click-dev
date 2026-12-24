import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { conStock, elegirDestacados } from './homeCompraHelpers'

const p = (id: number, stock = 5) =>
  ({ id, nombre: `P${id}`, stock } as unknown as Producto)

describe('conStock', () => {
  it('descarta agotados y sin stock informado', () => {
    expect(conStock([p(1, 0), p(2, 3), { id: 3 } as Producto]).map((x) => x.id)).toEqual([2])
  })
})

describe('elegirDestacados', () => {
  it('usa los destacados con stock hasta el máximo', () => {
    expect(elegirDestacados([p(1), p(2), p(3, 0), p(4), p(5), p(6)], [], 4).map((x) => x.id)).toEqual([1, 2, 4, 5])
  })

  it('completa con el catálogo sin repetir cuando hay pocos destacados', () => {
    expect(elegirDestacados([p(1)], [p(1), p(7), p(8, 0), p(9)], 3).map((x) => x.id)).toEqual([1, 7, 9])
  })
})
