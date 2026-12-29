import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

vi.mock('leaflet', () => ({ default: { divIcon: () => ({}) } }))
vi.mock('leaflet/dist/leaflet.css', () => ({}))

const { default: MapaBodega } = await import('./MapaBodega')

describe('MapaBodega (formulario de ubicación de la bodega)', () => {
  it('no muestra campos de latitud ni longitud editables', () => {
    const html = renderToStaticMarkup(createElement(MapaBodega, { latitud: null, longitud: null, onCambio: vi.fn() }))
    expect(html).not.toMatch(/inputmode="decimal"|name="lat|name="lng/)
    expect(html).not.toMatch(/Latitud|Longitud/)
    expect(html).toContain('Usar mi ubicación')
    expect(html).toContain('Todavía no marcaste el punto')
  })

  it('con un punto ya guardado solo dice «Ubicación guardada» y no emite cambios (conserva el valor)', () => {
    const onCambio = vi.fn()
    const html = renderToStaticMarkup(createElement(MapaBodega, { latitud: 9.9341, longitud: -84.0795, onCambio, guardado: true }))
    expect(html).toContain('Ubicación guardada')
    expect(html).not.toContain('9.9341')
    expect(html).not.toContain('-84.0795')
    expect(onCambio).not.toHaveBeenCalled()
  })

  it('con punto fijado pero sin guardar NO dice «guardada»', () => {
    const html = renderToStaticMarkup(createElement(MapaBodega, { latitud: 9.9341, longitud: -84.0795, onCambio: vi.fn() }))
    expect(html).toContain('falta guardar')
    expect(html).not.toContain('Ubicación guardada')
  })

  it('ofrece alternativas sin mapa: buscar en Google Maps, pegar enlace/coordenadas y buscador', () => {
    const html = renderToStaticMarkup(createElement(MapaBodega, { latitud: null, longitud: null, onCambio: vi.fn() }))
    expect(html).toContain('Buscar en Google Maps')
    expect(html).toContain('rel="noopener noreferrer"')
    expect(html).toContain('Pegá el enlace de Google Maps o las coordenadas')
    expect(html).toContain('Buscar dirección o lugar en Costa Rica')
    expect(html).toContain('maps.app.goo.gl')
  })

  it('con mostrarControles=false deja solo el mapa (el alta pone sus propios controles)', () => {
    const html = renderToStaticMarkup(createElement(MapaBodega, {
      latitud: null,
      longitud: null,
      onCambio: vi.fn(),
      mostrarControles: false,
    }))
    expect(html).toContain('data-testid="mapa-bodega"')
    expect(html).not.toContain('Usar mi ubicación')
    expect(html).not.toContain('Buscar dirección o lugar en Costa Rica')
    expect(html).not.toContain('Pegá el enlace de Google Maps')
  })

  it('los tres idiomas tienen las mismas claves de ubicación y sin claves de latitud/longitud', () => {
    const claves = (o: unknown) => Object.keys((o as { admin: { vendedor: { bodega: object } } }).admin.vendedor.bodega).filter((k) => /^geo|^mapa|usarUbicacion/.test(k)).sort()
    expect(claves(en)).toEqual(claves(es))
    expect(claves(pt)).toEqual(claves(es))
    expect(claves(es)).toContain('geoFueraCR')
    const bodega = (es as unknown as { admin: { vendedor: { bodega: Record<string, string> } } }).admin.vendedor.bodega
    expect(bodega.latitud).toBeUndefined()
    expect(bodega.longitud).toBeUndefined()
  })

  it('la pantalla única de bodega tiene las mismas claves en es, en y pt', () => {
    const claves = (o: unknown) => Object.keys((o as { admin: { vendedor: { bodega: object } } }).admin.vendedor.bodega).sort()
    expect(claves(en)).toEqual(claves(es))
    expect(claves(pt)).toEqual(claves(es))
    const bodega = (es as unknown as { admin: { vendedor: { bodega: Record<string, string> } } }).admin.vendedor.bodega
    expect(bodega.nombreSugerido).toBe('Bodega principal')
    expect(bodega.masOpciones).toBe('Más opciones')
    expect(bodega.guardarBodega).toBe('Guardar bodega')
  })
})
