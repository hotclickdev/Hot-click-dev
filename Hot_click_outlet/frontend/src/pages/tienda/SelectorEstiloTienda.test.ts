import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import SelectorEstiloTienda from './SelectorEstiloTienda'
import { CLAVES_ESTILO_TIENDA } from './tiendaTheme'

const pintar = (valor: string) => renderToStaticMarkup(
  createElement(I18nextProvider, { i18n }, createElement(SelectorEstiloTienda, {
    valor, onCambiar: () => undefined, nombreNegocio: 'Café', categoria: 'Cafetería', conVistaPrevia: false,
  })),
)

describe('SelectorEstiloTienda: patrones visuales', () => {
  it('es un radiogroup con una muestra visual por patrón, más «Automático», y nombre visible', () => {
    const html = pintar('')
    expect(html).toContain('role="radiogroup"')
    expect(html.match(/role="radio"/g)).toHaveLength(CLAVES_ESTILO_TIENDA.length + 1)
    expect(html.match(/data-testid="muestra-patron"/g)).toHaveLength(CLAVES_ESTILO_TIENDA.length + 1)
    expect(html).toContain('Según tu categoría')
  })

  it('solo el elegido está marcado (aria-checked) y es el que entra con Tab', () => {
    const html = pintar('moda')
    expect(html.match(/aria-checked="true"/g)).toHaveLength(1)
    expect(html.match(/tabindex="0"/g)).toHaveLength(1)
  })

  it('la muestra usa la trama real del patrón, no colores de marca', () => {
    const html = pintar('cafe')
    expect(html).toContain('repeating-linear-gradient(135deg')
    expect(html).not.toContain('--t-primary')
  })
})
