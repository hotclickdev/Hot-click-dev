import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import SsoTardanza from './SsoTardanza'
import { SSO_TIEMPO_MAXIMO_MS } from './tiempoSso'

describe('H-42: ingreso con Google que no termina', () => {
  it('el tiempo máximo es corto (≤ 30 s) pero deja margen al ingreso normal (≥ 10 s)', () => {
    expect(SSO_TIEMPO_MAXIMO_MS).toBeGreaterThanOrEqual(10_000)
    expect(SSO_TIEMPO_MAXIMO_MS).toBeLessThanOrEqual(30_000)
  })

  it('muestra un mensaje con rol de alerta y un enlace para volver a /login (no un spinner)', () => {
    const html = renderToStaticMarkup(createElement(SsoTardanza))
    expect(html).toContain('role="alert"')
    expect(html).toContain('No pudimos completar el ingreso con Google')
    expect(html).toContain('href="/login"')
    expect(html).toContain('Volver a iniciar sesión')
    expect(html).not.toContain('animate-spin')
  })

  it.each(['es', 'en', 'pt'])('el texto existe en %s y no es la clave cruda', (lng) => {
    for (const k of ['login.googleTarda', 'login.googleTardaVolver']) {
      const v = i18n.t(k, { lng })
      expect(v).not.toBe(k)
      expect(v.length).toBeGreaterThan(10)
    }
  })
})
