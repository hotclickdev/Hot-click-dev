import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import CampoAnimado from './CampoAnimado'

/**
 * QA: los errores de los formularios del vendedor se anuncian y se leen. El campo lleva
 * aria-invalid y aria-describedby hacia el error o la ayuda que se muestra; la etiqueta y el
 * contador quedan en 12 px sin pisar el texto; el botón «✕» ocupa 44 px con nombre accesible.
 */
const render = (props: Parameters<typeof CampoAnimado>[0]) =>
  renderToStaticMarkup(createElement(CampoAnimado, props))

const idDescripto = (html: string) => /aria-describedby="([^"]+)"/.exec(html)?.[1] ?? null

describe('CampoAnimado accesible', () => {
  it('con error: aria-invalid y aria-describedby hacia el error con role="alert"', () => {
    const html = render({
      etiqueta: 'Nombre del negocio',
      value: 'abc',
      onChange: () => {},
      estado: 'error',
      errorMensaje: 'Escribe al menos 5 letras',
      maxLength: 10,
      clearable: true,
    })
    expect(html).toContain('aria-invalid="true"')
    const id = idDescripto(html)
    expect(id, 'el campo describe hacia el error').not.toBeNull()
    const tagError = new RegExp(`<p[^>]*id="${id}"[^>]*>`).exec(html)?.[0] ?? ''
    expect(tagError, 'el error se anuncia').toContain('role="alert"')
  })

  it('con error: etiqueta y contador en 12 px, botón «✕» de 44 px con nombre accesible', () => {
    const html = render({
      etiqueta: 'Nombre del negocio',
      value: 'abc',
      onChange: () => {},
      estado: 'error',
      errorMensaje: 'Escribe al menos 5 letras',
      maxLength: 10,
      clearable: true,
    })
    expect(html).toContain('hc-wizard-campo-label')
    expect(html).not.toContain('text-[10px]')
    expect(html).toContain('text-[12px]')
    expect(html).toContain('pt-6')
    expect(html).toContain('3/10')
    expect(html).toContain('aria-label="Limpiar"')
    expect(html).toContain('size-11')
  })

  it('con ayuda: aria-describedby hacia la ayuda y sin aria-invalid', () => {
    const html = render({
      etiqueta: 'Tienda',
      value: '',
      onChange: () => {},
      help: 'Sin espacios ni tildes',
    })
    const id = idDescripto(html)
    expect(id, 'el campo describe hacia la ayuda').not.toBeNull()
    expect(html).toContain(`id="${id}"`)
    expect(html).not.toContain('aria-invalid')
    expect(html).not.toContain('role="alert"')
  })

  it('sin error ni ayuda: no pone aria-describedby ni aria-invalid', () => {
    const html = render({ etiqueta: 'Correo', value: 'a@b.co', onChange: () => {} })
    expect(html).not.toContain('aria-describedby')
    expect(html).not.toContain('aria-invalid')
    expect(html).not.toContain('role="alert"')
  })
})
