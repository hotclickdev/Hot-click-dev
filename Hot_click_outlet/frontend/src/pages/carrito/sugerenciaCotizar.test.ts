import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { sugerenciaDeLaTienda, type PaqueteCarrito } from './cartHelpers'

// H-73: el carrito sugería «Taza personalizada · ₡1 · Agregar», un producto «A cotizar» con ₡1 y stock 1 de relleno
// que no se puede comprar directo (el servidor rechaza el pago). Se piden como encargo desde su ficha.

const paquete = { clave: 1, negocio: 'Tienda QA', items: [], subtotal: 0, envio: 0, envioVaria: true } as unknown as PaqueteCarrito
const prod = (id: number, extra: Record<string, unknown> = {}) =>
  ({ id, nombre: `Producto ${id}`, precio: 5000, stock: 5, empresaNombre: 'Tienda QA', ...extra }) as unknown as Producto
const sinCarrito = new Set<Producto['id']>()

describe('sugerenciaDeLaTienda no ofrece productos a cotizar', () => {
  it('COTIZACION con ₡1 y stock 1 de relleno no se sugiere; se sugiere el siguiente normal', () => {
    const cotizar = prod(1, { precio: 1, stock: 1, esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' })
    const normal = prod(2)
    expect(sugerenciaDeLaTienda(paquete, [cotizar, normal], sinCarrito)?.id).toBe(2)
  })

  it('RANGO tampoco se sugiere', () => {
    const rango = prod(1, { esPersonalizado: true, modoPrecioPersonalizado: 'RANGO', precioPersonalizadoMin: 25000, precioPersonalizadoMax: 60000 })
    expect(sugerenciaDeLaTienda(paquete, [rango], sinCarrito)).toBeNull()
  })

  it('si solo hay productos a cotizar no hay sugerencia', () => {
    const cotizar = prod(1, { precio: 1, stock: 1, esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' })
    expect(sugerenciaDeLaTienda(paquete, [cotizar], sinCarrito)).toBeNull()
  })

  it('un personalizado de precio FIJO y un producto normal sí se pueden sugerir', () => {
    const fijo = prod(1, { esPersonalizado: true, modoPrecioPersonalizado: 'FIJO' })
    expect(sugerenciaDeLaTienda(paquete, [fijo], sinCarrito)?.id).toBe(1)
    expect(sugerenciaDeLaTienda(paquete, [prod(3)], sinCarrito)?.id).toBe(3)
  })

  it('conserva las reglas de siempre: no repite lo que ya está en el carrito, exige stock y misma tienda', () => {
    expect(sugerenciaDeLaTienda(paquete, [prod(1)], new Set([1]))).toBeNull()
    expect(sugerenciaDeLaTienda(paquete, [prod(1, { stock: 0 })], sinCarrito)).toBeNull()
    expect(sugerenciaDeLaTienda(paquete, [prod(1, { empresaNombre: 'Otra' })], sinCarrito)).toBeNull()
  })
})
