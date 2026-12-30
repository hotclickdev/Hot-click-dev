import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import CampoAnimado from './CampoAnimado'
import CampoSelectAnimado from './CampoSelectAnimado'

function render(errorMensaje?: string | null) {
  return renderToStaticMarkup(
    createElement(CampoSelectAnimado, {
      etiqueta: 'Categoría',
      valor: '',
      opciones: ['Ropa', 'Comida'],
      onChange: () => {},
      errorMensaje,
    }),
  )
}

function tag(html: string, prueba: RegExp) {
  const m = html.match(prueba)
  expect(m, 'no se encontró la etiqueta esperada').toBeTruthy()
  return m![0]
}

describe('CampoSelectAnimado: error anunciado y vinculado', () => {
  it('con error, el mensaje se anuncia (role=alert) y el select apunta a él', () => {
    const html = render('Elegí una categoría')
    // Los lookaheads no dependen del orden de los atributos en el HTML.
    const m = html.match(
      /<p(?=[^>]*role="alert")(?=[^>]*id="([^"]+)")[^>]*>[^<]*Elegí una categoría/,
    )
    expect(m, 'el mensaje de error no se anuncia').toBeTruthy()
    const idMensaje = m![1]
    const selectTag = tag(html, /<select[^>]*>/)
    expect(selectTag).toContain(`aria-describedby="${idMensaje}"`)
    expect(selectTag).toContain('aria-invalid="true"')
  })

  it('sin error, no queda aria-describedby ni aviso', () => {
    const html = render(null)
    expect(html).not.toContain('aria-describedby')
    expect(html).not.toContain('aria-invalid')
    expect(html).not.toContain('role="alert"')
    const selectTag = tag(html, /<select[^>]*>/)
    expect(selectTag).not.toContain('aria-describedby=""')
  })

  it('cambia el mensaje y el vínculo sigue siendo el correcto', () => {
    const html = render('Elegí una comida')
    const m = html.match(/<p(?=[^>]*role="alert")(?=[^>]*id="([^"]+)")[^>]*>[^<]*Elegí una comida/)
    expect(m).toBeTruthy()
    expect(tag(html, /<select[^>]*>/)).toContain(`aria-describedby="${m![1]}"`)
  })
})

describe('CampoSelectAnimado: lectura cómoda', () => {
  it('la etiqueta pasa a 12px', () => {
    const etiquetaTag = tag(render(), /<span[^>]*hc-wizard-campo-label[^>]*>/)
    expect(etiquetaTag).toContain('text-[12px]')
    expect(etiquetaTag).not.toContain('text-[10px]')
  })

  it('el select es más alto y con texto mayor solo en celular', () => {
    const selectTag = tag(render(), /<select[^>]*>/)
    expect(selectTag).toContain('min-h-11')
    expect(selectTag).not.toContain('min-h-9')
    expect(selectTag).toContain('text-base')
    expect(selectTag).toContain('md:text-sm')
  })
})

describe('consistencia de caja con CampoAnimado', () => {
  it('el input comparte pt y tamaño de etiqueta con el select', () => {
    const html = renderToStaticMarkup(
      createElement(CampoAnimado, { etiqueta: 'Nombre', onChange: () => {} }),
    )
    const labelTag = tag(html, /<label[^>]*hc-wizard-campo[^>]*>/)
    const etiquetaTag = tag(html, /<span[^>]*hc-wizard-campo-label[^>]*>/)
    expect(labelTag).toContain('pt-6')
    expect(labelTag).not.toContain('pt-5')
    expect(etiquetaTag).toContain('text-[12px]')
    expect(etiquetaTag).not.toContain('text-[10px]')
  })

  it('el input tiene la misma altura y tamaño de texto que el select', () => {
    const html = renderToStaticMarkup(createElement(CampoAnimado, { etiqueta: 'Nombre', onChange: () => {} }))
    const inputTag = tag(html, /<input[^>]*>/)
    expect(inputTag).toContain('min-h-11')
    expect(inputTag).toContain('text-base')
    expect(inputTag).toContain('md:text-sm')
  })

  it('el color de error y de válido va en la caja, que es la que tiene borde', () => {
    const css = readFileSync(fileURLToPath(new URL('./formularioMotion.css', import.meta.url)), 'utf8')
    expect(css).toContain('.hc-wizard-campo.hc-wizard-campo--error {')
    expect(css).toContain('.hc-wizard-campo.hc-wizard-campo--ok {')
  })
})
