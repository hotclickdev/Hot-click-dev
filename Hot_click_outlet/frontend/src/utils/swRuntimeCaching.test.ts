import { describe, expect, it } from 'vitest'
import { reglasRuntimeCaching } from '../../vite.config'

type Regla = {
  urlPattern: (options: { url: URL }) => boolean
  handler: string
  method?: string
  options?: { cacheName?: string }
}

const reglas = reglasRuntimeCaching as Regla[]

/** Simula el orden del SW: gana la primera regla que matchea. Devuelve los caches en los que la ruta podría quedar. */
const enCache = (ruta: string, method = 'GET'): string[] => {
  const url = new URL(`https://hotclick.lat${ruta}`)
  const regla = reglas.find((r) => (r.method ?? 'GET') === method && r.urlPattern({ url }))
  if (!regla || regla.handler === 'NetworkOnly') return []
  return [regla.options?.cacheName ?? regla.handler]
}

describe('runtimeCaching del service worker', () => {
  it('rutas privadas de productos no entran al cache (NetworkOnly antes de api-productos)', () => {
    for (const ruta of [
      '/api/productos/admin/listado',
      '/api/productos/pos/stock',
      '/api/productos/buscar',
      '/api/productos/en-oferta',
      '/api/productos/fondo-blanco',
      '/api/productos/42/kardex',
      '/api/productos/7/kardex',
    ]) {
      expect(enCache(ruta), ruta).toEqual([])
    }
  })

  it('marcas y categorias autenticadas no entran al cache', () => {
    for (const ruta of ['/api/marcas', '/api/categorias']) {
      expect(enCache(ruta), ruta).toEqual([])
    }
    expect(enCache('/api/marcas/bulk', 'POST')).toEqual([])
    expect(enCache('/api/categorias/bulk', 'POST')).toEqual([])
  })

  it('catálogo público sigue cacheado', () => {
    for (const ruta of ['/api/marcas/publicas', '/api/categorias/publicas', '/api/categorias/publicas/3']) {
      expect(enCache(ruta), ruta).toEqual(['api-catalog'])
    }
    expect(enCache('/api/productos/123')).toEqual(['api-productos'])
  })

  it('las privadas de productos tienen regla NetworkOnly y van antes de api-productos', () => {
    const privadas = reglas.filter((r) => r.handler === 'NetworkOnly' && r.urlPattern({ url: new URL('https://hotclick.lat/api/productos/admin/x') }))
    expect(privadas).toHaveLength(1)
    const idxPrivada = reglas.findIndex((r) => r === privadas[0])
    const idxProductos = reglas.findIndex((r) => r.options?.cacheName === 'api-productos')
    expect(idxPrivada).toBeGreaterThanOrEqual(0)
    expect(idxPrivada).toBeLessThan(idxProductos)
  })
})
