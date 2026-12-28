import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import AvisoCajaSinConexion from './AvisoCajaSinConexion'

afterEach(() => vi.unstubAllGlobals())

describe('AvisoCajaSinConexion', () => {
  it('muestra la franja cuando no hay conexión', () => {
    vi.stubGlobal('navigator', { onLine: false })
    const html = renderToStaticMarkup(createElement(AvisoCajaSinConexion))
    expect(html).toContain('role="status"')
    expect(html).toContain('aria-live="polite"')
    expect(html).toContain('Sin internet. No cobrés hasta que vuelva la conexión')
  })

  it('no muestra nada cuando hay conexión', () => {
    vi.stubGlobal('navigator', { onLine: true })
    const html = renderToStaticMarkup(createElement(AvisoCajaSinConexion))
    expect(html).toBe('')
  })
})
