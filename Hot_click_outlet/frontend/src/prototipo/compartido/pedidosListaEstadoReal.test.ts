import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import type { Pedido } from '@/types/pedido'
import PedidosListaVista from './PedidosListaVista'
import { aPedidoEmprendedor, aPedidoSeller } from './pedidosVendedorApi'
import { FILTROS_PEDIDOS, filtrarPedidos } from './pedidosListaHelpers'

/**
 * QA H-83: la lista de pedidos del vendedor juntaba PAGADO, EN_PREPARACION y LISTO_RETIRO
 * bajo «Pendiente» y no tenía chip de cancelados. Cada tarjeta debe mostrar el estado real
 * (traducido) y debe existir el chip «Cancelados».
 */
const pedido = (id: number, estado: string, extra: Partial<Pedido> = {}): Pedido =>
  ({ id, estado, nombreCliente: 'Ana', total: 1000, items: [], ...extra }) as Pedido

const pedidos = [
  pedido(1, 'PAGADO'),
  pedido(2, 'EN_PREPARACION'),
  pedido(3, 'LISTO_RETIRO'),
  pedido(4, 'ENVIADO'),
  pedido(5, 'ENTREGADO'),
  pedido(6, 'CANCELADO'),
  pedido(7, 'PENDIENTE_COMPROBANTE', { metodoPago: 'SINPE_MOVIL', metodoEnvio: 'DOMICILIO' }),
].map((p) => aPedidoSeller(aPedidoEmprendedor(p)))

const vista = (lng: string, variante: 'emp' | 'seller' = 'seller') =>
  renderToStaticMarkup(
    createElement(
      I18nextProvider,
      { i18n: i18n.cloneInstance({ lng }) },
      createElement(
        MemoryRouter,
        null,
        createElement(PedidosListaVista, {
          pedidos,
          cargando: false,
          error: null,
          hrefPedido: (id: string) => `/p/${id}`,
          encabezado: null,
          variante,
        }),
      ),
    ),
  )

describe('Lista de pedidos del vendedor con estado real (H-83)', () => {
  it.each(['emp', 'seller'] as const)('es (%s): cada tarjeta muestra su estado real', (variante) => {
    const html = vista('es', variante)
    expect(html).toContain('>Pagado<')
    expect(html).toContain('>En preparación<')
    expect(html).toContain('>Listo para retirar<')
    expect(html).toContain('>Enviado<')
    expect(html).toContain('>Entregado<')
    expect(html).toContain('>Cancelado<')
    expect(html).toContain('>Esperando pago<')
    expect(html).not.toContain('>Pendiente<')
  })

  it('es: hay chip «Cancelados»', () => {
    expect(vista('es')).toContain('>Cancelados<')
  })

  it('en y pt salen traducidos', () => {
    const en = vista('en')
    expect(en).toContain('>Paid<')
    expect(en).toContain('>Ready for pickup<')
    expect(en).toContain('>Cancelled<')
    const pt = vista('pt')
    expect(pt).toContain('>Pago<')
    expect(pt).toContain('>Em preparação<')
    expect(pt).toContain('>Cancelados<')
    for (const html of [en, pt]) expect(html).not.toMatch(/pedidosVendedor\./)
  })

  it('el chip «Cancelados» filtra solo los cancelados y los demás chips no cambian', () => {
    expect(FILTROS_PEDIDOS).toContain('Cancelados')
    expect(filtrarPedidos(pedidos, 'Cancelados').map((p) => p.id)).toEqual(['6'])
    expect(filtrarPedidos(pedidos, 'Enviados').map((p) => p.id)).toEqual(['4'])
    expect(filtrarPedidos(pedidos, 'Entregados').map((p) => p.id)).toEqual(['5'])
    expect(filtrarPedidos(pedidos, 'Pendientes').map((p) => p.id)).toEqual(['1', '2', '3', '7'])
  })
})
