import { beforeEach, describe, expect, it, vi } from 'vitest'

const update = vi.fn()
vi.mock('@/services/productService', async (orig) => {
  const real = await orig<typeof import('@/services/productService')>()
  return { ...real, productService: { ...real.productService, update: (...a: unknown[]) => update(...a) } }
})

import { cuerpoEdicionProductoVendedor, guardarProductoVendedor, type DatosProductoVendedor } from './catalogoVendedorApi'

function datos(extra: Partial<DatosProductoVendedor> = {}): DatosProductoVendedor {
  return {
    nombre: 'Taza',
    precioCompra: '500',
    precioVenta: '1000',
    descripcion: '',
    stock: '7',
    categoria: 'Hogar',
    categoriaId: '3',
    ...extra,
  }
}

describe('edición de producto del negocio: stockBase', () => {
  beforeEach(() => update.mockReset())

  it('cambio 7→20 manda stockActual 20 y stockBase 7', () => {
    const c = cuerpoEdicionProductoVendedor(datos({ stock: '20' }), 7) as { stockActual: unknown; stockBase?: number }
    expect(Number(c.stockActual)).toBe(20)
    expect(c.stockBase).toBe(7)
  })

  it('sin cambio manda actual = base (delta 0)', () => {
    const c = cuerpoEdicionProductoVendedor(datos({ stock: '7' }), 7) as { stockActual: unknown; stockBase?: number }
    expect(Number(c.stockActual)).toBe(7)
    expect(c.stockBase).toBe(7)
  })

  it('stock 0 se conserva (no se convierte en 1) y base 0 se envía', () => {
    const c = cuerpoEdicionProductoVendedor(datos({ stock: '0' }), 0) as { stockActual: unknown; stockBase?: number }
    expect(Number(c.stockActual)).toBe(0)
    expect(c.stockBase).toBe(0)
  })

  it('personalizado (stock oculto) no manda stockBase: no genera ajuste 0→1', () => {
    const c = cuerpoEdicionProductoVendedor(
      datos({ stock: '0', esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' }),
      0,
    )
    expect('stockBase' in c).toBe(false)
  })

  it('sin stock cargado o con stock vacío no manda stockBase', () => {
    expect('stockBase' in cuerpoEdicionProductoVendedor(datos(), undefined)).toBe(false)
    expect('stockBase' in cuerpoEdicionProductoVendedor(datos({ stock: '' }), 7)).toBe(false)
  })

  it('guardarProductoVendedor envía ese cuerpo a productService.update', async () => {
    update.mockResolvedValue({})
    await guardarProductoVendedor('55', datos({ stock: '20' }), 7)
    expect(update).toHaveBeenCalledTimes(1)
    const [id, cuerpo] = update.mock.calls[0] as [string, { stockActual: unknown; stockBase: number }]
    expect(id).toBe('55')
    expect(Number(cuerpo.stockActual)).toBe(20)
    expect(cuerpo.stockBase).toBe(7)
  })
})
