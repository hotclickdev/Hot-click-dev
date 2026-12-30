import { readFileSync } from 'node:fs'
import path from 'node:path'
import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import { ContenidoToast } from '@/components/ui/toast/ContenidoToast'
import { marcoToast } from '@/components/ui/toast/marcoToast'
import ListaPedidosComprador from './ListaPedidosComprador'
import { FILTROS_PEDIDOS, pedidosDelComprador } from './pedidoVistaHelpers'
import type { PedidoCliente } from './pedidoHelpers'

/**
 * Áreas táctiles de 44 px (WCAG 2.5.8 / HIG) sin cambiar cómo se ve la pantalla:
 * el cierre de los avisos se amplía con un `::after` transparente y los filtros de
 * «Mis pedidos» son un botón transparente de `min-h-11` con la píldora visible en un span.
 */
const fuente = (f: string) => readFileSync(path.join(__dirname, f), 'utf8')

const px = (clase: string, patron: RegExp): number =>
  Number(clase.match(patron)?.[1] ?? NaN)

const etiquetaCerrar = () => i18n.t('comprador.app.toastCerrar') as string

const botones = (html: string) =>
  [...html.matchAll(/<button\b([^>]*)>/g)].map((m) => ({
    aria: m[1].match(/aria-label="([^"]*)"/)?.[1] ?? null,
    clase: m[1].match(/class="([^"]*)"/)?.[1] ?? '',
  }))

const cierreDelAviso = (variante: 'clasica' | 'figma', conAccion: boolean) => {
  const html = renderToStaticMarkup(createElement(ContenidoToast, {
    t: { id: 1, message: 'Solo quedan 3 unidades', type: 'info', variante, ...(conAccion ? { accion: { label: 'Ver pedido', onClick: () => {} } } : {}) },
    onCerrar: () => {},
  }))
  const cierre = botones(html).find((b) => b.aria === etiquetaCerrar())
  return { html, cierre }
}

const pedido = (numero: string): PedidoCliente => ({
  id: 1, numeroPedido: numero, grupoPago: 'G', estadoPedido: 'ENTREGADO', totalPedido: 9000,
  items: [{ cantidad: 1, nombreProducto: 'Taza', subtotalItem: 9000, producto: {} }],
})

const filaDeFiltros = () => {
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ListaPedidosComprador, {
    pedidos: pedidosDelComprador([pedido('ORD-1'), pedido('ORD-2')]),
    filtro: 'todos',
    onFiltro: () => {},
  })))
  const fila = html.match(/<div\b[^>]*role="tablist"[^>]*>/)?.[0] ?? ''
  const pestañas = [...html.matchAll(/<button\b([^>]*role="tab"[^>]*)>/g)].map((m) => m[1].match(/class="([^"]*)"/)?.[1] ?? '')
  return { html, fila, pestañas }
}

describe('áreas táctiles del comprador (44 px)', () => {
  it('el cierre del aviso clásico (18 px) llega a 44 × 44 con ::after y no pisa la acción', () => {
    const { html, cierre } = cierreDelAviso('clasica', true)
    expect(html).toContain('>Ver pedido</button>')
    expect(html).toContain('class="w-3 h-3"')
    expect(cierre, 'el botón de cerrar conserva su aria-label').toBeDefined()
    const clase = cierre!.clase
    expect(clase).toContain('after:absolute')
    const alto = 18 + 2 * px(clase, /after:-inset-y-\[(\d+)px\]/)
    const ancho = 18 + px(clase, /after:-left-\[(\d+)px\]/) + 4 * px(clase, /after:-right-(\d+)/)
    expect(alto).toBeGreaterThanOrEqual(44)
    expect(ancho).toBeGreaterThanOrEqual(44)
    const marco = marcoToast({ id: 1, message: 'x', type: 'info', variante: 'clasica' }).className as string
    const hueco = 4 * px(marco, /gap-(\d+)/)
    expect(px(clase, /after:-left-\[(\d+)px\]/)).toBeLessThan(hueco)
  })

  it('el cierre del aviso figma (28 px) llega a 44 × 44 centrado y no pisa la acción', () => {
    const { html, cierre } = cierreDelAviso('figma', true)
    expect(html).toContain('class="size-4"')
    expect(cierre).toBeDefined()
    const clase = cierre!.clase
    expect(clase).toContain('after:absolute')
    expect(clase).toContain('after:size-11')
    for (const pieza of ['relative', 'after:left-1/2', 'after:top-1/2', 'after:-translate-x-1/2', 'after:-translate-y-1/2']) {
      expect(clase).toContain(pieza)
    }
    const marco = marcoToast({ id: 1, message: 'x', type: 'info', variante: 'figma' }).className as string
    const hueco = px(marco, /gap-\[(\d+)px\]/)
    const sobresale = (44 - 28) / 2
    expect(sobresale).toBeLessThan(hueco)
  })

  it('cada filtro de «Mis pedidos» mide 44 de alto y las pestañas no se pisan', () => {
    const { pestañas, fila } = filaDeFiltros()
    expect(pestañas).toHaveLength(FILTROS_PEDIDOS.length)
    for (const clase of pestañas) {
      expect(clase).toContain('min-h-11')
      expect(clase).not.toMatch(/bg-hc-|border-hc-/)
    }
    expect(fila).toContain('gap-2')
    expect(fila).toContain('overflow-x-auto')
  })

  it('la píldora visible no cambia y el relleno de la fila compensa los 11 px nuevos', () => {
    const { html, fila } = filaDeFiltros()
    expect(html).toContain('rounded-full border px-[14px] py-2')
    expect(html).toContain('border-hc-blue-600 bg-hc-blue-600 text-hc-n-0')
    expect(html).toContain('border-hc-n-200 bg-hc-n-0 text-hc-n-900')
    expect(fila).toMatch(/aria-label="/)
    expect(html).toMatch(/aria-selected="true"/)
    const rellenoAntes = 14 + 4
    const altoAntes = rellenoAntes + 33
    const altoAhora = px(fila, /pt-\[(\d+)px\]/) + 44
    expect(fila).not.toMatch(/\bpb-/)
    expect(Math.abs(altoAhora - altoAntes)).toBeLessThanOrEqual(1)
  })

  it('la rama figma del aviso sigue sin paleta vieja (condición de visitante-sin-paleta-vieja)', () => {
    const texto = fuente('../../components/ui/toast/ContenidoToast.tsx')
    const inicio = texto.indexOf('const ICONO_FIGMA')
    expect(inicio).toBeGreaterThan(-1)
    const fin = texto.indexOf('<CloseIcon className="size-4"', inicio + 'const ICONO_FIGMA'.length)
    expect(fin).toBeGreaterThan(inicio)
    const tramo = texto.slice(inicio, fin)
    expect(tramo).not.toMatch(/var\(--hc-(accent|surface|surface-2|surface-3|muted|text|border|bg)\)|amber-|#f59e0b|#fbbf24/)
    expect(tramo).not.toMatch(/hc-btn|hc-input(?!-libre)|hc-modal/)
  })
})
