import { describe, expect, it } from 'vitest'
import { recuperarCarritoGuardado } from './cartStore'
import type { ItemCarrito } from '@/types/carrito'

// H-73: carritos guardados antes del arreglo pueden traer un producto «A cotizar» a ₡1; no se puede pagar
// (el servidor lo rechaza), así que al recuperar el carrito guardado esa línea se suelta.

const linea = (id: number, extra: Record<string, unknown> = {}) =>
  ({ id, nombre: `Producto ${id}`, precio: 5000, stock: 5, cantidad: 1, ...extra })

const actual = { items: [] as ItemCarrito[], cartUpdatedAt: null as number | null }

function recuperar(items: unknown[]) {
  return recuperarCarritoGuardado({ items, cartUpdatedAt: 1 }, actual).items
}

describe('carrito guardado: líneas a cotizar', () => {
  it('suelta las líneas COTIZACION y RANGO y deja las demás', () => {
    const items = recuperar([
      linea(1, { precio: 1, stock: 1, esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' }),
      linea(2, { esPersonalizado: true, modoPrecioPersonalizado: 'RANGO', precioPersonalizadoMin: 1000, precioPersonalizadoMax: 2000 }),
      linea(3),
    ])
    expect(items.map((i) => i.id)).toEqual([3])
  })

  it('conserva un personalizado de precio FIJO, con o sin modo escrito', () => {
    const items = recuperar([
      linea(1, { esPersonalizado: true, modoPrecioPersonalizado: 'FIJO' }),
      linea(2, { esPersonalizado: true }),
      linea(3, { esPersonalizado: true, modoPrecioPersonalizado: null }),
    ])
    expect(items.map((i) => i.id)).toEqual([1, 2, 3])
  })

  it('sin carrito guardado queda vacío', () => {
    expect(recuperarCarritoGuardado(undefined, actual).items).toEqual([])
  })
})
