// @vitest-environment jsdom
import { renderHook, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { orderService } from '@/services/orderService'
import { pedidoDesdeEntidad, usePedidoFueraDeLista } from './usePedidoFueraDeLista'

vi.mock('@/services/orderService', () => ({ orderService: { getById: vi.fn() } }))

const entidad = {
  id: 7,
  estado: 1,
  estadoPedido: 'PAGADO',
  totalPedido: 5000,
  usuarioFinal: { nombre: 'Ana', correo: 'ana@example.com', telefono: null },
  items: [{ cantidad: 2, precioUnitarioMomento: 2500, producto: { id: 3, nombreProducto: 'Taza' } }],
}

describe('pedido que ya no viene en el listado', () => {
  // Con llaves: si el gancho devolviera el mock, vitest lo llamaría como limpieza al terminar la prueba.
  beforeEach(() => {
    vi.mocked(orderService.getById).mockReset()
  })

  it('lee comprador y productos de la entidad', () => {
    const pedido = pedidoDesdeEntidad(entidad)
    expect(pedido).toMatchObject({ id: '7', cliente: 'Ana', total: 5000, correo: 'ana@example.com', estado: 'Pendiente' })
    expect(pedido.productos).toEqual([{ id: '3', nombre: 'Taza', cantidad: 2, precio: 2500 }])
  })

  it('lo pide por id', async () => {
    vi.mocked(orderService.getById).mockResolvedValue({ data: entidad } as never)
    const { result } = renderHook(() => usePedidoFueraDeLista('7', true))
    await waitFor(() => expect(result.current.pedido?.id).toBe('7'))
    expect(result.current.cargando).toBe(false)
  })

  it('si el backend lo niega, queda sin pedido y sin cargar', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    vi.mocked(orderService.getById).mockRejectedValue(new Error('403'))
    const { result } = renderHook(() => usePedidoFueraDeLista('8', true))
    await waitFor(() => expect(result.current.cargando).toBe(false))
    expect(result.current.pedido).toBeUndefined()
  })

  it.each([['7', false], ['abc', true]])('no llama con id=%s y buscar=%s', (id, buscar) => {
    renderHook(() => usePedidoFueraDeLista(id, buscar))
    expect(orderService.getById).not.toHaveBeenCalled()
  })
})
