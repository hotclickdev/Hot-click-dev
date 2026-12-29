import { beforeEach, describe, expect, it, vi } from 'vitest'
import { aProductoEmprendedor, cargarProductosVendedor } from './catalogoVendedorApi'

const get = vi.hoisted(() => vi.fn())
vi.mock('@/services/api', () => ({ default: { get } }))

const crudo = { id: 1, nombreProducto: 'Taza', precioVenta: 1000, stockActual: 7 }

async function cargar(datos: object) {
  get.mockResolvedValueOnce({ data: { content: [datos] } })
  const [producto] = await cargarProductosVendedor()
  return aProductoEmprendedor(producto)
}

describe('costos ocultos al equipo, pasando por adminGetAll', () => {
  beforeEach(() => get.mockReset())

  it('si el servidor no envía el precio de compra, se marca como oculto', async () => {
    expect((await cargar(crudo)).ocultaCostos).toBe(true)
  })

  it('un precio de compra en cero sigue siendo visible', async () => {
    expect((await cargar({ ...crudo, precioCompra: 0 })).ocultaCostos).toBe(false)
  })

  it('un precio de compra enviado se muestra', async () => {
    const producto = await cargar({ ...crudo, precioCompra: 600 })
    expect(producto.ocultaCostos).toBe(false)
    expect(producto.precioCompra).toBe(600)
  })
})
