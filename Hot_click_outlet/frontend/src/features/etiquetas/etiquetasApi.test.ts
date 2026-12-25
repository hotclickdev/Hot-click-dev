import { beforeEach, describe, expect, it, vi } from 'vitest'

const adminGetAll = vi.hoisted(() => vi.fn())
vi.mock('@/services/productService', () => ({ productService: { adminGetAll } }))

import { cargarEtiquetables } from './etiquetasApi'

const fila = (id: number, extra = {}) => ({ id, nombre: `P${id}`, precio: 1000, barcode: null, sku: `S-${id}`, ...extra })
const filas = (desde: number, n: number) => Array.from({ length: n }, (_, i) => fila(desde + i))

describe('cargarEtiquetables', () => {
  beforeEach(() => adminGetAll.mockReset())

  it('recorre todas las páginas y no repite productos', async () => {
    adminGetAll
      .mockResolvedValueOnce({ data: { content: filas(1, 100) } })
      .mockResolvedValueOnce({ data: { content: filas(100, 30) } })
    const lista = await cargarEtiquetables()
    expect(adminGetAll.mock.calls).toEqual([[0, 100], [1, 100]])
    expect(lista).toHaveLength(129)
  })

  it('no imprime precio en productos por cotización o por rango', async () => {
    adminGetAll.mockResolvedValueOnce({
      data: { content: [
        fila(1),
        fila(2, { esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' }),
        fila(3, { esPersonalizado: true, modoPrecioPersonalizado: 'RANGO' }),
        fila(4, { esPersonalizado: true, modoPrecioPersonalizado: 'FIJO' }),
      ] },
    })
    expect((await cargarEtiquetables()).map((p) => p.precio)).toEqual([1000, null, null, 1000])
  })

  it('propaga el error de cualquier página en vez de mostrar un catálogo incompleto', async () => {
    adminGetAll
      .mockResolvedValueOnce({ data: { content: filas(1, 100) } })
      .mockRejectedValueOnce(new Error('500'))
    await expect(cargarEtiquetables()).rejects.toThrow('500')
  })
})
