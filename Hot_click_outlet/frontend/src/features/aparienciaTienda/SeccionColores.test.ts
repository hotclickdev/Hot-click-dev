import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { COLORES_POR_DEFECTO, PALETAS_SUGERIDAS, type ColoresMarca } from './colores'
import SeccionColores from './SeccionColores'

function pintar(colores: ColoresMarca): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(SeccionColores, { colores, onCambiar: () => undefined })))
}

describe('SeccionColores', () => {
  it('ofrece todas las paletas sugeridas como botones con nombre, y marca la activa', () => {
    const html = pintar(COLORES_POR_DEFECTO)
    expect((html.match(/aria-label="Usar la paleta/g) ?? []).length).toBe(PALETAS_SUGERIDAS.length)
    expect(html).toContain('Usar la paleta Grafito')
    expect(html).toMatch(/aria-pressed="true"[^>]*aria-label="Usar la paleta HotClick|aria-label="Usar la paleta HotClick[^>]*aria-pressed="true"/)
  })

  it('cada color propio tiene etiqueta, selector de color y campo hexadecimal', () => {
    const html = pintar(COLORES_POR_DEFECTO)
    for (const texto of ['Principal: banner y botones', 'Secundario: fondos suaves y bordes', 'Acento: detalles y botón «+»']) expect(html).toContain(texto)
    expect((html.match(/type="color"/g) ?? []).length).toBe(3)
    expect((html.match(/placeholder="#RRGGBB"/g) ?? []).length).toBe(3)
    expect(html).toContain('cumple AA')
  })

  it('un color claro avisa que el texto pasa a oscuro; uno inválido pide el formato y se marca inválido', () => {
    expect(pintar({ ...COLORES_POR_DEFECTO, colorAcento: '#FFE08A' })).toContain('usamos texto oscuro')
    const malo = pintar({ ...COLORES_POR_DEFECTO, colorPrimario: '#12' })
    expect(malo).toContain('aria-invalid="true"')
    expect(malo).toContain('role="alert"')
    expect(malo).toContain('#RRGGBB, por ejemplo')
  })
})
