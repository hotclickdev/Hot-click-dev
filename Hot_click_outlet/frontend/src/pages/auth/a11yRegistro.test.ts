import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import CasillasRegistro from './CasillasRegistro'
import ErrMsg from './ErrMsg'
import { SELECTOR_BOTON_PAIS, etiquetarSelectorPais } from '@/components/ui/etiquetaSelectorPais'

const pintarCasillas = () => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(CasillasRegistro, {
  t: i18n.t,
  aceptaTerminos: false,
  onTerminos: () => {},
  declaraMayoriaEdad: false,
  onMayoriaEdad: () => {},
})))

describe('H-92: accesibilidad del registro', () => {
  it('cada casilla obligatoria se nombra con su propio texto (no «on»)', () => {
    const html = pintarCasillas()
    const casillas = html.match(/<input[^>]*type="checkbox"[^>]*>/g) ?? []
    expect(casillas).toHaveLength(2)
    for (const casilla of casillas) {
      const id = casilla.match(/aria-labelledby="([^"]+)"/)?.[1]
      expect(id, casilla).toBeTruthy()
      expect(html).toContain(`id="${id}"`)
    }
    expect(html).toMatch(new RegExp(`id="registro-mayoria-texto">${i18n.t('register.ageConfirm')}<`))
  })

  it('el selector de país recibe el nombre traducido en vez de «Country selector»', () => {
    const setAttribute = vi.fn()
    const boton = { getAttribute: () => 'Country selector', setAttribute }
    const querySelector = vi.fn(() => boton as unknown as Element)
    expect(etiquetarSelectorPais({ querySelector }, i18n.t('a11y.selectorPais'))).toBe(true)
    expect(querySelector).toHaveBeenCalledWith(SELECTOR_BOTON_PAIS)
    expect(setAttribute).toHaveBeenCalledWith('aria-label', i18n.t('a11y.selectorPais'))
    expect(etiquetarSelectorPais(null, 'x')).toBe(false)
  })

  it('la etiqueta del selector existe en es, en y pt', () => {
    for (const idioma of [es, en, pt] as Array<{ a11y: Record<string, string> }>) {
      expect(idioma.a11y.selectorPais).toBeTruthy()
      expect(idioma.a11y.selectorPais).not.toBe('Country selector')
    }
  })

  it('ErrMsg se anuncia como alerta', () => {
    const html = renderToStaticMarkup(createElement(ErrMsg, null, 'Falta el correo'))
    expect(html).toContain('role="alert"')
    expect(html).toContain('Falta el correo')
  })
})
