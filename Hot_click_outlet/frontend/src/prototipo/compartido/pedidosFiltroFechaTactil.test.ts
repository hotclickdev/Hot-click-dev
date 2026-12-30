import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { FiltroFecha } from './pedidosFechas'

const { default: PedidosFiltroFecha } = await import('./PedidosFiltroFecha')

const RANGO: FiltroFecha = { atajo: 'rango', desde: '2026-12-01', hasta: '2026-12-26' }

const pintar = (filtro: FiltroFecha) => renderToStaticMarkup(createElement(PedidosFiltroFecha, { filtro, onChange: () => {}, hoy: '2026-12-26' }))

describe('PedidosFiltroFecha táctil (44 px y letra ≥ 12 px)', () => {
  it('los campos de fecha miden al menos 44 px (min-h-11) y no quedan de 40 px', () => {
    const html = pintar(RANGO)
    expect(html.match(/min-h-11/g)).toHaveLength(2)
    expect(html).not.toContain('min-h-10')
  })

  it('las etiquetas «desde» y «hasta» no bajan de 12 px', () => {
    const html = pintar(RANGO)
    expect(html.match(/<label[^>]*class="text-\[12px\]/g)).toHaveLength(2)
    expect(html).not.toMatch(/<label[^>]*text-\[11px\]/)
  })

  it('el tamaño de letra es base en celular y sm en computadora (evita el zoom del iPhone)', () => {
    const html = pintar(RANGO)
    expect(html.match(/text-base/g)).toHaveLength(2)
    expect(html.match(/md:text-sm/g)).toHaveLength(2)
  })

  it('a 320 px no desborda: min-w-0 y los campos pueden apilarse con flex-wrap', () => {
    const html = pintar(RANGO)
    expect(html.match(/min-w-0/g)).toHaveLength(3)
    expect(html).toContain('flex-wrap')
    expect(html.match(/basis-40/g)).toHaveLength(2)
  })

  it('conserva los límites del rango: desde ≤ hasta y hasta ≤ hoy', () => {
    const html = pintar(RANGO)
    expect(html).toContain('value="2026-12-01"')
    expect(html).toContain('max="2026-12-26"')
    expect(html).toContain('min="2026-12-01"')
  })

  it('sin rango personalizado no pinta campos de fecha', () => {
    const html = pintar({ atajo: 'hoy', desde: '', hasta: '' })
    expect(html).not.toContain('type="date"')
    expect(html).not.toContain('min-h-11')
  })
})
