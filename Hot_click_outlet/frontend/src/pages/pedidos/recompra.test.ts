import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { lineasDeRecompra, planearRecompra } from './recompra'
import type { PedidoComprador } from './pedidoVistaHelpers'

const producto = (extra: Partial<Producto>) => ({ id: 1, nombre: 'Mouse', precio: 6000, stock: 10, talla: null, ...extra }) as unknown as Producto

const pedido = {
  clave: 'a', numero: 'P-1', fecha: undefined, estado: 'ENTREGADO', total: 0,
  paquetes: [
    { items: [{ productoId: 1, nombreProducto: 'Mouse', cantidad: 2 }, { producto: { id: 2 }, nombreProducto: 'Cable', cantidad: 1 }] },
    { items: [{ productoId: 1, nombreProducto: 'Mouse', cantidad: 1 }, { nombreProducto: 'Sin id', cantidad: 1 }] },
  ],
} as unknown as PedidoComprador

describe('lineasDeRecompra', () => {
  it('suma un mismo producto entre paquetes y descarta ítems sin id', () => {
    expect(lineasDeRecompra(pedido)).toEqual([
      { id: 1, nombre: 'Mouse', cantidad: 3 },
      { id: 2, nombre: 'Cable', cantidad: 1 },
    ])
  })
})

describe('planearRecompra', () => {
  const lineas = [{ id: 1, nombre: 'Mouse', cantidad: 3 }, { id: 2, nombre: 'Cable', cantidad: 1 }]

  it('agrega lo vigente con la cantidad pedida', () => {
    const plan = planearRecompra(lineas, new Map([[1, producto({ id: 1 })], [2, producto({ id: 2, nombre: 'Cable' })]]))
    expect(plan.omitidos).toEqual([])
    expect(plan.agregar.map((a) => [a.producto.id, a.cantidad])).toEqual([[1, 3], [2, 1]])
  })

  it('limita la cantidad al stock de hoy', () => {
    const plan = planearRecompra(lineas, new Map([[1, producto({ id: 1, stock: 2 })], [2, producto({ id: 2 })]]))
    expect(plan.agregar[0].cantidad).toBe(2)
  })

  it('omite lo retirado, agotado, personalizado o con varias tallas, y avisa por nombre', () => {
    const plan = planearRecompra(
      [...lineas, { id: 3, nombre: 'Camisa', cantidad: 1 }, { id: 4, nombre: 'Taza', cantidad: 1 }],
      new Map<number, Producto | null>([
        [1, null],
        [2, producto({ id: 2, stock: 0 })],
        [3, producto({ id: 3, talla: 'S-M-L' })],
        [4, producto({ id: 4, esPersonalizado: true })],
      ]),
    )
    expect(plan.agregar).toEqual([])
    expect(plan.omitidos).toEqual(['Mouse', 'Cable', 'Camisa', 'Taza'])
  })

  it('con una sola talla la deja elegida', () => {
    const plan = planearRecompra([{ id: 3, nombre: 'Camisa', cantidad: 1 }], new Map([[3, producto({ id: 3, talla: 'M' })]]))
    expect((plan.agregar[0].producto as Producto & { tallaSeleccionada?: string }).tallaSeleccionada).toBe('M')
  })
})
