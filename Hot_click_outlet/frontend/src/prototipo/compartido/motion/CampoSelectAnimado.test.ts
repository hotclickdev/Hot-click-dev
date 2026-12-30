import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import CampoSelectAnimado from './CampoSelectAnimado'

/**
 * QA: los errores del select se anuncian y se leen igual que en `CampoAnimado`. El campo lleva
 * aria-invalid y aria-describedby hacia el error con role="alert"; la etiqueta queda en 12 px
 * sin pisar el texto.
 */
const render = (props: Parameters<typeof CampoSelectAnimado>[0]) =>
  renderToStaticMarkup(createElement(CampoSelectAnimado, props))

const idDescripto = (html: string) => /aria-describedby="([^"]+)"/.exec(html)?.[1] ?? null

describe('CampoSelectAnimado accesible', () => {
  it('con error: aria-invalid y aria-describedby hacia el error con role="alert"', () => {
    const html = render({
      etiqueta: 'Tienda',
      valor: '',
      opciones: ['A', 'B'],
      onChange: () => {},
      errorMensaje: 'Elige una tienda',
    })
    expect(html).toContain('aria-invalid="true"')
    const id = idDescripto(html)
    expect(id, 'el campo describe hacia el error').not.toBeNull()
    const tagError = new RegExp(`<p[^>]*id="${id}"[^>]*>`).exec(html)?.[0] ?? ''
    expect(tagError, 'el error se anuncia').toContain('role="alert"')
  })

  it('etiqueta en 12 px sin pisar el texto', () => {
    const html = render({
      etiqueta: 'Tienda',
      valor: '',
      opciones: ['A', 'B'],
      onChange: () => {},
    })
    expect(html).toContain('hc-wizard-campo-label')
    expect(html).not.toContain('text-[10px]')
    expect(html).toContain('text-[12px]')
    expect(html).toContain('pt-6')
  })

  it('sin error: no pone aria-describedby ni aria-invalid', () => {
    const html = render({
      etiqueta: 'Tienda',
      valor: 'A',
      opciones: ['A', 'B'],
      onChange: () => {},
    })
    expect(html).not.toContain('aria-describedby')
    expect(html).not.toContain('aria-invalid')
    expect(html).not.toContain('role="alert"')
  })
})
