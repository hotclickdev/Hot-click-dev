import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { cargarHistorialComprador } from './historialComprador'
import { resumenDePedidos } from '../perfil/cuenta/cuentaHelpers'
import { filtrarPedidos, pedidoPorNumero, pedidosDelComprador } from './pedidoVistaHelpers'
import type { PedidoCliente } from './pedidoHelpers'

/**
 * QA H-60 y H-62: «Mis pedidos» pedía solo la primera página (20) y filtraba / buscaba el pedido únicamente ahí.
 *
 * El servidor responde `GET /api/pedidos/usuario/{id}?page=&size=` con `ResponseDTO.success(…, Page)`: un envoltorio
 * `{ success, message, data: { content: [...], totalPages, totalElements, number, size } }` que el interceptor de
 * `services/api.ts` desenvuelve. El adaptador de abajo pagina de verdad según `page` y `size` de la URL.
 */
const TOTAL = 36
// 36 compras de un paquete, de la más reciente a la más antigua. Las 4 entregadas, las 6 enviadas y la «PQA-2-05»
// quedan en la página 2.
const ENTREGADOS = [26, 29, 31, 34]
const ENVIADOS = [21, 22, 27, 28, 30, 35]
const PEDIDOS: PedidoCliente[] = Array.from({ length: TOTAL }, (_, i) => ({
  id: 1000 - i,
  numeroPedido: i === 24 ? 'PQA-2-05' : `PQA-${i + 1}`,
  fechaPedido: '2026-12-01T10:00:00',
  estadoPedido: ENTREGADOS.includes(i) ? 'ENTREGADO' : ENVIADOS.includes(i) ? 'ENVIADO' : 'PAGADO',
  totalPedido: 5000,
  items: [{ cantidad: 1, nombreProducto: `Producto ${i + 1}` }],
}))

function servidorConPedidos(todos: PedidoCliente[], llamadas: string[] = []): AxiosAdapter {
  return (config) => {
    const url = String(config.url)
    llamadas.push(url)
    const query = new URLSearchParams(url.split('?')[1] ?? '')
    const page = Number(query.get('page') ?? 0)
    const size = Number(query.get('size') ?? 10)
    const content = todos.slice(page * size, page * size + size)
    const data = {
      success: true,
      message: 'Pedidos obtenidos',
      data: { content, totalPages: Math.ceil(todos.length / size), totalElements: todos.length, number: page, size },
      timestamp: '2026-12-11T12:00:00',
    }
    return Promise.resolve({ status: 200, statusText: 'OK', data, headers: {}, config })
  }
}

afterEach(() => { delete api.defaults.adapter })

describe('Mis pedidos trae todo el historial del comprador (H-60 / H-62)', () => {
  it('con 36 pedidos en 2 páginas de 20 junta las dos páginas', async () => {
    const llamadas: string[] = []
    api.defaults.adapter = servidorConPedidos(PEDIDOS, llamadas)
    const todos = await cargarHistorialComprador(7, 20)
    expect(todos).toHaveLength(TOTAL)
    expect(llamadas).toHaveLength(2)
  })

  it('el filtro «Entregados» encuentra los 4 de la página 2 (antes decía «No tenés pedidos en este estado»)', async () => {
    api.defaults.adapter = servidorConPedidos(PEDIDOS)
    const pedidos = pedidosDelComprador(await cargarHistorialComprador(7, 20))
    expect(filtrarPedidos(pedidos, 'entregados')).toHaveLength(4)
    expect(filtrarPedidos(pedidos, 'enCamino')).toHaveLength(6)
    expect(filtrarPedidos(pedidos, 'enPreparacion')).toHaveLength(TOTAL - 4 - 6)
  })

  it('un enlace directo `?pedido=PQA-2-05` a un pedido de la página 2 se encuentra', async () => {
    api.defaults.adapter = servidorConPedidos(PEDIDOS)
    const pedidos = pedidosDelComprador(await cargarHistorialComprador(7, 20))
    expect(pedidoPorNumero(pedidos, 'PQA-2-05')?.paquetes[0].id).toBe(1000 - 24)
  })

  it('«Resumen» de la cuenta cuenta los 36 pedidos y los 6 en camino (H-65: decía «20 pedidos · 2 en camino»)', async () => {
    api.defaults.adapter = servidorConPedidos(PEDIDOS)
    expect(resumenDePedidos(await cargarHistorialComprador(7))).toEqual({ total: 36, enCamino: 6 })
  })

  it('con el tamaño de página por defecto (50) y 120 pedidos trae las 3 páginas', async () => {
    const muchos = Array.from({ length: 120 }, (_, i) => ({ id: 5000 - i, numeroPedido: `N-${i}`, estadoPedido: 'ENTREGADO' }))
    const llamadas: string[] = []
    api.defaults.adapter = servidorConPedidos(muchos, llamadas)
    const todos = await cargarHistorialComprador(7)
    expect(todos).toHaveLength(120)
    expect(llamadas.map((u) => u.split('?')[1])).toEqual(['page=0&size=50', 'page=1&size=50', 'page=2&size=50'])
  })

  it('un comprador con pocos pedidos hace una sola consulta', async () => {
    const llamadas: string[] = []
    api.defaults.adapter = servidorConPedidos(PEDIDOS.slice(0, 5), llamadas)
    expect(await cargarHistorialComprador(7)).toHaveLength(5)
    expect(llamadas).toHaveLength(1)
  })

  it('sin pedidos devuelve la lista vacía', async () => {
    api.defaults.adapter = servidorConPedidos([])
    expect(await cargarHistorialComprador(7)).toEqual([])
  })
})
