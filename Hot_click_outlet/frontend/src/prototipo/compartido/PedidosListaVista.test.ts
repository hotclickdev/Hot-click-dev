import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import PedidosListaVista from './PedidosListaVista'
import type { PedidoMock } from './mock'
import { hoyCR, sumarDias } from './pedidosFechas'

function pedido(i: number, dia: string, estado: PedidoMock['estado'] = 'Entregado', total = 1000): PedidoMock {
  return { id: String(i), cliente: `Cliente ${i}`, total, estado, fecha: `${dia}T10:00:00`, direccion: '', items: [] }
}

function pintar(pedidos: PedidoMock[]): string {
  return renderToStaticMarkup(
    createElement(
      StaticRouter,
      { location: '/pedidos' },
      createElement(PedidosListaVista, {
        pedidos,
        cargando: false,
        error: null,
        hrefPedido: (id: string) => `/pedidos/${id}`,
        encabezado: null,
      }),
    ),
  )
}

describe('PedidosListaVista', () => {
  const hoy = hoyCR()
  const viejo = sumarDias(hoy, -60)

  it('con 50 pedidos o menos abre en Todos (sin etiqueta de filtro) y muestra fecha, día y total', () => {
    const html = pintar([pedido(1, viejo), pedido(2, sumarDias(hoy, -1), 'Pendiente', 2500)])
    expect(html).toContain('Cliente 1')
    expect(html).toContain('<time')
    expect(html).toContain('Ayer')
    expect(html).toContain('2 pedidos')
    expect(html).not.toContain('Quitar filtro:')
  })

  it('con más de 50 pedidos abre en Últimos 7 días: oculta los viejos y ofrece quitar el filtro', () => {
    const muchos = Array.from({ length: 51 }, (_, i) => pedido(i + 1, viejo))
    const html = pintar(muchos)
    expect(html).toContain('No hay pedidos en este rango')
    expect(html).toContain('Quitar filtro de fechas')
    expect(html).toContain('Quitar filtro: Últimos 7 días')
  })

  it('con más de 50 pedidos y alguno reciente solo cuenta los del rango; el total excluye cancelados', () => {
    const muchos = Array.from({ length: 51 }, (_, i) => pedido(i + 1, viejo))
    muchos.push(pedido(100, hoy, 'Entregado', 4000), pedido(101, hoy, 'Cancelado', 9999))
    const html = pintar(muchos)
    expect(html).toContain('2 pedidos · total')
    expect(html).toContain('2 pedidos · total ₡4.000')
    expect(html).not.toContain('13.999')
    expect(html).not.toContain('Cliente 1<')
  })

  it('los chips de estado y fecha exponen aria-pressed', () => {
    const html = pintar([pedido(1, hoy)])
    expect(html).toContain('aria-pressed="true"')
    expect(html).toContain('Rango personalizado')
  })
})
