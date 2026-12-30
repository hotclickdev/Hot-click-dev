import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { ProvinciaOficial } from '@/utils/divisionTerritorialOficial'
import { direccionDePunto, parsearDireccionNominatim, urlNominatimInverso } from './direccionInversa'

const cargar = vi.hoisted(() => vi.fn())
vi.mock('@/services/divisionTerritorialService', () => ({ cargarDivisionTerritorial: () => cargar() }))
vi.mock('./mapaEntradaHelpers', () => ({ esperarTurnoNominatim: () => Promise.resolve() }))

const CATALOGO: ProvinciaOficial[] = [
  {
    nombre: 'San José',
    cantones: [
      { nombre: 'San José', distritos: ['Carmen', 'Merced'] },
      { nombre: 'Escazú', distritos: ['Escazú', 'San Antonio', 'San Rafael'] },
    ],
  },
  { nombre: 'Heredia', cantones: [{ nombre: 'Belén', distritos: ['San Antonio', 'La Ribera'] }] },
]
const PUNTO = { latitud: 9.9189, longitud: -84.1399 }

function respuesta(address: Record<string, string>) {
  return { address: { country_code: 'cr', ...address } }
}

describe('parsearDireccionNominatim', () => {
  it('quita los prefijos y devuelve los nombres oficiales', () => {
    expect(parsearDireccionNominatim(
      respuesta({ state: 'Provincia de Heredia', county: 'Cantón de Belen', city_district: 'Distrito San Antonio' }),
      CATALOGO,
    )).toEqual({ provincia: 'Heredia', canton: 'Belén', distrito: 'San Antonio' })
  })

  it('no confunde la provincia San José con el cantón San José', () => {
    expect(parsearDireccionNominatim(
      { display_name: 'Calle 1, Provincia San José, Costa Rica', ...respuesta({ state: 'Provincia San José' }) },
      CATALOGO,
    )).toEqual({ provincia: 'San José', canton: '', distrito: '' })
    expect(parsearDireccionNominatim(
      respuesta({ state: 'San José', county: 'Cantón Nuevo', city: 'San José' }),
      CATALOGO,
    )?.canton).toBe('')
  })

  it('usa la ciudad como distrito solo si no hay un lugar más preciso', () => {
    const base = { state: 'San José', county: 'Escazú', city: 'Escazú' }
    expect(parsearDireccionNominatim(respuesta(base), CATALOGO)?.distrito).toBe('Escazú')
    expect(parsearDireccionNominatim(respuesta({ ...base, suburb: 'San Rafael' }), CATALOGO)?.distrito).toBe('San Rafael')
    expect(parsearDireccionNominatim(respuesta({ ...base, suburb: 'Barrio Inventado' }), CATALOGO)?.distrito).toBe('')
  })

  it('sin catálogo completa provincia y cantón, y nunca inventa el distrito', () => {
    expect(parsearDireccionNominatim(respuesta({ state: 'San José', county: 'Escazú', suburb: 'San Rafael', road: 'Calle 2' })))
      .toEqual({ provincia: 'San José', canton: 'Escazú', distrito: '' })
  })

  it('descarta otro país, provincia desconocida y respuestas sin dirección', () => {
    expect(parsearDireccionNominatim({ address: { country_code: 'ni', state: 'San José' } }, CATALOGO)).toBeNull()
    expect(parsearDireccionNominatim(respuesta({ state: 'Atlántida' }), CATALOGO)).toBeNull()
    expect(parsearDireccionNominatim({ error: 'Unable to geocode' }, CATALOGO)).toBeNull()
    expect(parsearDireccionNominatim(null)).toBeNull()
  })
})

describe('direccionDePunto', () => {
  const pedir = vi.fn()
  const consultar = (senal?: AbortSignal) => direccionDePunto(PUNTO, senal, pedir as unknown as typeof fetch)

  beforeEach(() => {
    pedir.mockReset()
    cargar.mockReset().mockResolvedValue(CATALOGO)
  })

  it('pide el punto exacto a Nominatim y devuelve la división', async () => {
    pedir.mockResolvedValue({ ok: true, status: 200, json: async () => respuesta({ state: 'San José', county: 'Escazú', suburb: 'San Rafael' }) })
    expect(await consultar()).toEqual({ direccion: { provincia: 'San José', canton: 'Escazú', distrito: 'San Rafael' } })
    const url = new URL(pedir.mock.calls[0][0] as string)
    expect(url.href).toBe(urlNominatimInverso(PUNTO))
    expect(url.pathname).toBe('/reverse')
    expect(url.searchParams.get('lat')).toBe('9.9189')
    expect(url.searchParams.get('lon')).toBe('-84.1399')
  })

  it('si el catálogo falla igual completa provincia y cantón', async () => {
    cargar.mockRejectedValue(new Error('500'))
    pedir.mockResolvedValue({ ok: true, status: 200, json: async () => respuesta({ state: 'Heredia', county: 'Belén' }) })
    expect(await consultar()).toEqual({ direccion: { provincia: 'Heredia', canton: 'Belén', distrito: '' } })
  })

  it('traduce límite, error HTTP, red caída y punto sin dirección', async () => {
    pedir.mockResolvedValueOnce({ ok: false, status: 429 })
    expect(await consultar()).toEqual({ error: 'direccionLimite' })
    pedir.mockResolvedValueOnce({ ok: false, status: 500 })
    expect(await consultar()).toEqual({ error: 'direccionError' })
    pedir.mockRejectedValueOnce(new TypeError('net'))
    expect(await consultar()).toEqual({ error: 'direccionError' })
    pedir.mockResolvedValueOnce({ ok: true, status: 200, json: async () => ({ error: 'Unable to geocode' }) })
    expect(await consultar()).toEqual({ error: 'direccionSinResultados' })
  })

  it('cancelada antes de salir no llama a la red', async () => {
    const control = new AbortController()
    control.abort()
    await consultar(control.signal)
    expect(pedir).not.toHaveBeenCalled()
  })
})
