import { describe, expect, it } from 'vitest'
import { NAVIGATE_FALLBACK_DENYLIST } from './pwaNavigateFallback'

// Workbox evalúa cada regex contra pathname + search.
const sinFallbackDeSpa = (urlRelativa: string) => NAVIGATE_FALLBACK_DENYLIST.some((r) => r.test(urlRelativa))

describe('navigateFallbackDenylist del service worker', () => {
  it.each([
    '/para-negocios',
    '/para-negocios/',
    '/para-negocios?plan=pyme',
    '/para-negocios?plan=pymes',
    '/para-negocios?utm_source=qa',
    '/para-negocios/?plan=negocio-plus',
    '/para-negocios/css/landing.css',
    '/pos',
    '/pos/caja',
    '/pos/historial/',
    '/pos/caja?utm_source=qa',
  ])('la landing no cae a la SPA: %s', (url) => {
    expect(sinFallbackDeSpa(url)).toBe(true)
  })

  it.each(['/', '/productos', '/productos?search=cuadro', '/para-negociosx', '/para-negocios-viejo', '/tienda/para-negocios', '/pos/pago/abc', '/posada'])(
    'una ruta de la SPA sigue usando el fallback: %s',
    (url) => {
      expect(sinFallbackDeSpa(url)).toBe(false)
    },
  )
})
