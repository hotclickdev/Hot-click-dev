import { beforeEach, describe, expect, it, vi } from 'vitest'

const create = vi.hoisted(() => vi.fn())
vi.mock('@/services/productService', async (original) => {
  const real = await original<typeof import('@/services/productService')>()
  return { ...real, productService: { ...real.productService, create } }
})

import { crearClaveAlta } from '@/utils/claveAlta'
import { publicarProductoVendedor, type DatosProductoVendedor } from './catalogoVendedorApi'

const datos: DatosProductoVendedor = {
  nombre: 'PRUEBA QA doble envío',
  precioCompra: '500',
  precioVenta: '1000',
  descripcion: '',
  stock: '3',
  categoria: 'Ropa',
  categoriaId: '1',
}

const claveEnviada = (llamada: number) => create.mock.calls[llamada][1].headers['X-Idempotency-Key']

describe('publicarProductoVendedor (N-032)', () => {
  beforeEach(() => {
    create.mockReset()
    create.mockResolvedValue({ data: { visibleCatalogo: true } })
  })

  it('dos envíos del mismo formulario llevan la misma X-Idempotency-Key', async () => {
    const claveAlta = crearClaveAlta()
    await Promise.all([publicarProductoVendedor(datos, claveAlta), publicarProductoVendedor(datos, claveAlta)])
    expect(create).toHaveBeenCalledTimes(2)
    expect(claveEnviada(0)).toBeTruthy()
    expect(claveEnviada(1)).toBe(claveEnviada(0))
  })

  it('reintentar tras un corte de red conserva la clave', async () => {
    const claveAlta = crearClaveAlta()
    create.mockRejectedValueOnce(new Error('Network Error'))
    await expect(publicarProductoVendedor(datos, claveAlta)).rejects.toThrow('Network Error')
    await publicarProductoVendedor(datos, claveAlta)
    expect(claveEnviada(1)).toBe(claveEnviada(0))
  })
})
