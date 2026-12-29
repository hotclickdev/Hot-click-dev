import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import { urlBuscarEnGoogleMaps } from './mapaEntradaHelpers'
import { consultaBuscador } from './mapaBodegaHelpers'

vi.mock('leaflet', () => ({ default: { divIcon: () => ({}) } }))
vi.mock('leaflet/dist/leaflet.css', () => ({}))

const { default: MapaBodega } = await import('./MapaBodega')

function pintar(sugerenciaBusqueda?: string, modo?: 'bodega' | 'entrega') {
  return renderToStaticMarkup(createElement(MapaBodega, {
    latitud: null,
    longitud: null,
    onCambio: vi.fn(),
    sugerenciaBusqueda,
    modo,
  }))
}

const hrefGoogle = (consulta: string) => urlBuscarEnGoogleMaps(consulta).replaceAll('&', '&amp;')

describe('MapaBodega: sugerencia de la zona elegida', () => {
  it('prellena el buscador y el enlace de Google Maps con la sugerencia', () => {
    const sugerencia = 'Paraíso, Cartago, Costa Rica'
    const html = pintar(sugerencia)
    expect(html).toContain(`value="${sugerencia}"`)
    expect(html).toContain(`href="${hrefGoogle(sugerencia)}"`)
  })

  it('sin sugerencia deja el buscador vacío', () => {
    expect(pintar()).toContain('type="search"')
    expect(pintar()).toContain('value=""')
  })

  it('en modo entrega ignora la sugerencia', () => {
    const html = pintar('Paraíso, Cartago, Costa Rica', 'entrega')
    expect(html).not.toContain('Paraíso, Cartago, Costa Rica')
    expect(html).toContain(`href="${hrefGoogle('')}"`)
  })

  it('no pisa el texto que el usuario escribió manualmente', () => {
    expect(consultaBuscador('San José centro', true, 'Paraíso, Cartago, Costa Rica')).toBe('San José centro')
    expect(consultaBuscador('', true, 'Paraíso, Cartago, Costa Rica')).toBe('')
  })

  it('usa la sugerencia mientras el usuario no ha editado el buscador', () => {
    expect(consultaBuscador('', false, 'Paraíso, Cartago, Costa Rica')).toBe('Paraíso, Cartago, Costa Rica')
    expect(consultaBuscador('', false)).toBe('')
  })

  it('NuevaBodegaPage pasa distrito, cantón y provincia y anuncia el error con role=alert', () => {
    const src = readFileSync(new URL('./NuevaBodegaPage.tsx', import.meta.url), 'utf8')
    expect(src).toContain("sugerenciaBusqueda={[form.ubicacion.distrito, form.ubicacion.canton, form.ubicacion.provincia].filter(Boolean).join(', ')}")
    expect(src).toMatch(/<p className="text-sm text-hc-danger" role="alert">\{error\}<\/p>/)
  })
})
