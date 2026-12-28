import { beforeEach, describe, expect, it, vi } from 'vitest'
import { instalarStorageEnMemoria } from '@/test-utils/storageEnMemoria'
import type { Producto } from '@/types/producto'

// El pedido de la tienda suma el mismo precio efectivo que muestra la ficha (oferta) y no pasa del stock.
type Mod = { tienda: typeof import('./tiendaStore').default }
async function cargar(): Promise<Mod> {
  instalarStorageEnMemoria()
  vi.resetModules()
  return { tienda: (await import('./tiendaStore')).default }
}

const base = { id: 621, nombre: 'Prod', stock: 10, precio: 10000, precioVenta: 10000 }
const prod = (extra: Record<string, unknown>) => ({ ...base, ...extra }) as unknown as Producto

describe('tiendaStore — precio de oferta y tope de unidades', () => {
  let m: Mod
  beforeEach(async () => { m = await cargar() })

  it('dos unidades con oferta de 8000 sobre lista de 10000 suman 16000', () => {
    m.tienda.getState().agregarAlCarrito(prod({ enOferta: true, precioOferta: 8000 }), 2)
    expect(m.tienda.getState().totalImporte()).toBe(16000)
  })

  it('precioEfectivo del backend tiene prioridad si viene en el JSON', () => {
    m.tienda.getState().agregarAlCarrito(prod({ enOferta: true, precioOferta: 8000, precioEfectivo: 7500 }), 1)
    expect(m.tienda.getState().totalImporte()).toBe(7500)
  })

  it('oferta apagada, ≥ lista o ≤ 0 → precio de lista', () => {
    m.tienda.getState().agregarAlCarrito(prod({ id: 1, enOferta: false, precioOferta: 8000 }), 1)
    m.tienda.getState().agregarAlCarrito(prod({ id: 2, enOferta: true, precioOferta: 12000 }), 1)
    m.tienda.getState().agregarAlCarrito(prod({ id: 3, enOferta: true, precioOferta: 0 }), 1)
    expect(m.tienda.getState().totalImporte()).toBe(10000 * 3)
  })

  it('no agrega más unidades que el stock, ni con una sola vez ni sumando', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 3 }), 5)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(3)
    m.tienda.getState().agregarAlCarrito(prod({ stock: 3 }), 5)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(3)
  })

  it('con stock 0 no agrega una línea nueva ni suma a la existente', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 0 }), 1)
    expect(m.tienda.getState().carrito).toEqual([])
    m.tienda.setState({ carrito: [{ producto: prod({ stock: 0 }), cantidad: 1 }] })
    m.tienda.getState().agregarAlCarrito(prod({ stock: 0 }), 1)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(1)
  })

  it('actualizarCantidad no pasa del stock', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 2 }), 1)
    m.tienda.getState().actualizarCantidad(621, 9)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(2)
  })

  it('los personalizados se piden por encargo: conservan lo que hoy se permite', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 0, esPersonalizado: true }), 3)
    m.tienda.getState().actualizarCantidad(621, 50)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(50)
  })

  it('al agregar de nuevo un producto que ya estaba guarda sus datos nuevos', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 5 }), 1)
    m.tienda.getState().agregarAlCarrito(prod({ precio: 12000, precioVenta: 12000, enOferta: true, precioOferta: 9000, precioEfectivo: 7500, stock: 4, imagenUrl: '/nueva.png' }), 1)
    const guardado = m.tienda.getState().carrito[0].producto
    expect(guardado.precio).toBe(12000)
    expect(guardado.precioVenta).toBe(12000)
    expect(guardado.enOferta).toBe(true)
    expect(guardado.precioOferta).toBe(9000)
    expect(guardado.precioEfectivo).toBe(7500)
    expect(guardado.stock).toBe(4)
    expect(guardado.imagenUrl).toBe('/nueva.png')
    expect(m.tienda.getState().carrito[0].cantidad).toBe(2)
    expect(m.tienda.getState().totalImporte()).toBe(7500 * 2)
  })

  it('cantidad 0 o negativa no agrega líneas ni resta de la existente', () => {
    m.tienda.getState().agregarAlCarrito(prod({ stock: 5 }), 0)
    expect(m.tienda.getState().carrito).toEqual([])
    m.tienda.getState().agregarAlCarrito(prod({ stock: 5 }), 2)
    m.tienda.getState().agregarAlCarrito(prod({ stock: 5 }), -1)
    expect(m.tienda.getState().carrito[0].cantidad).toBe(2)
  })

  it('la rehidratación ajusta cantidades al stock guardado y descarta líneas sin producto', async () => {
    localStorage.setItem('tienda-carrito', JSON.stringify({
      state: {
        slug: 't',
        empresa: null,
        carrito: [
          { producto: prod({ id: 1, stock: 2 }), cantidad: 9 },
          { producto: prod({ id: 2, stock: 5 }), cantidad: 3 },
          { cantidad: 4 },
          { producto: null, cantidad: 2 },
        ],
      },
      version: 0,
    }))
    await m.tienda.persist.rehydrate()
    const carrito = m.tienda.getState().carrito
    expect(carrito.length).toBe(2)
    expect(carrito[0].cantidad).toBe(2)
    expect(carrito[1].cantidad).toBe(3)
  })
})
