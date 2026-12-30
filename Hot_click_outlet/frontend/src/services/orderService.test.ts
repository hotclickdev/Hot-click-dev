import { beforeEach, describe, expect, it, vi } from 'vitest'

const get = vi.fn()
vi.mock('./api', () => ({ default: { get: (...a: unknown[]) => get(...a) } }))

import { orderService } from './orderService'

describe('orderService pedidos del negocio', () => {
  beforeEach(() => get.mockReset())

  it('getAll sigue pidiendo /pedidos sin parámetros (compatible)', () => {
    orderService.getAll()
    expect(get).toHaveBeenCalledWith('/pedidos')
  })

  it('getPage manda page y size', () => {
    orderService.getPage(2, 50)
    expect(get).toHaveBeenCalledWith('/pedidos', { params: { page: 2, size: 50 } })
  })

  it('getPage usa página 0 y tamaño 20 por defecto', () => {
    orderService.getPage()
    expect(get).toHaveBeenCalledWith('/pedidos', { params: { page: 0, size: 20 } })
  })
})
