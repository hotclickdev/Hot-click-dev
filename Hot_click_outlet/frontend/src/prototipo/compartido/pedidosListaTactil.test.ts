import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import PedidosListaVista from './PedidosListaVista'
import type { PedidoMock } from './mock'
import { hoyCR, sumarDias } from './pedidosFechas'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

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

describe('la lista de pedidos del vendedor es fácil de tocar y de leer en el celular', () => {
  const hoy = hoyCR()
  const viejo = sumarDias(hoy, -60)

  it('no queda letra menor de 12 px en el archivo', () => {
    expect(leer('./PedidosListaVista.tsx')).not.toMatch(/text-\[(?:9|10|11)px\]/)
  })

  it('las ayudas del resumen (ayuda y aviso de límite) y los detalles del pedido quedan en text-xs', () => {
    const src = leer('./PedidosListaVista.tsx')
    expect(src).toContain('text-xs text-hc-muted">{t(\'pedidosVendedor.resumen.ayuda\')}</p>')
    expect(src).toContain('text-xs text-hc-warning')
    expect(src).toContain('<time dateTime={pedido.fecha} className="text-xs text-hc-muted">')
    expect(src).toContain('text-xs text-hc-blue-600')
    expect(src).toContain('text-xs font-medium text-hc-muted')
  })

  it('la etiqueta activa de filtro se toca con 44 px (min-h-11) y su texto mide 12 px', () => {
    const muchos = Array.from({ length: 51 }, (_, i) => pedido(i + 1, viejo))
    const html = pintar(muchos)
    expect(html).toContain('Quitar filtro:')
    const etiqueta = html.match(/<button[^>]*class="inline-flex min-h-11[^"]*"/)
    expect(etiqueta).not.toBeNull()
    expect(etiqueta?.[0]).toContain('text-xs')
  })

  it('los botones del estado vacío se tocan con 44 px (min-h-11)', () => {
    const muchos = Array.from({ length: 51 }, (_, i) => pedido(i + 1, viejo))
    const html = pintar(muchos)
    expect(html).toContain('min-h-11 rounded-full bg-hc-primary-boton')
    expect(html).toContain('min-h-11 rounded-full border border-hc-border bg-hc-surface')
  })

  it('el estado del pedido queda en text-xs y a 360 px el monto puede bajar de línea (flex-wrap)', () => {
    const html = pintar([pedido(1, hoy), pedido(2, hoy, 'Cancelado', 125000)])
    expect(html).toContain('rounded-full px-2.5 py-1 text-xs font-medium')
    expect(html).toContain('flex flex-wrap items-center justify-between gap-3 md:flex-col md:items-end')
  })
})
