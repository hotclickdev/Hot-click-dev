import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ESPERA_NOMINATIM_MS,
  buscarLugar,
  invertirUbicacion,
  parsearDireccionNominatim,
  parsearResultadosNominatim,
  puntoDesdeCoordenadas,
  puntoDesdeTexto,
  reiniciarPoliticaNominatim,
  reservarConsultaNominatim,
  urlBuscarEnGoogleMaps,
  urlNominatim,
  urlNominatimInverso,
} from './mapaEntradaHelpers'

describe('puntoDesdeCoordenadas', () => {
  it.each([
    ['9.9341, -84.0877', 9.9341, -84.0877],
    ['9.9341,-84.0877', 9.9341, -84.0877],
    ['  9.9341 -84.0877 ', 9.9341, -84.0877],
    ['(9.9341; -84.0877)', 9.9341, -84.0877],
    ['10, -84', 10, -84],
  ])('lee %s', (texto, lat, lng) => {
    expect(puntoDesdeCoordenadas(texto)).toEqual({ latitud: lat, longitud: lng })
  })

  it('rechaza lo que no son dos coordenadas válidas', () => {
    expect(puntoDesdeCoordenadas('hola')).toBeNull()
    expect(puntoDesdeCoordenadas('9.9341')).toBeNull()
    expect(puntoDesdeCoordenadas('95, -84')).toBeNull()
    expect(puntoDesdeCoordenadas('9.9, -200')).toBeNull()
    expect(puntoDesdeCoordenadas('9.9, -84, 3')).toBeNull()
  })
})

describe('puntoDesdeTexto', () => {
  it('acepta coordenadas y enlaces largos de Google Maps dentro de Costa Rica', () => {
    expect(puntoDesdeTexto('9.9341, -84.0877')).toEqual({ punto: { latitud: 9.9341, longitud: -84.0877 } })
    expect(puntoDesdeTexto('https://www.google.com/maps/place/X/@9.93,-84.08,17z/data=!3d9.934123!4d-84.087654'))
      .toEqual({ punto: { latitud: 9.934123, longitud: -84.087654 } })
    expect(puntoDesdeTexto('https://www.google.com/maps/search/?api=1&query=9.5,-84.1')).toEqual({ punto: { latitud: 9.5, longitud: -84.1 } })
  })

  it('explica que los enlaces cortos no traen coordenadas', () => {
    expect(puntoDesdeTexto('https://maps.app.goo.gl/abc123')).toEqual({ error: 'entradaEnlaceCorto' })
    expect(puntoDesdeTexto('goo.gl/maps/xyz')).toEqual({ error: 'entradaEnlaceCorto' })
  })

  it('vacío, texto sin punto y fuera de Costa Rica', () => {
    expect(puntoDesdeTexto('   ')).toEqual({ error: 'entradaVacia' })
    expect(puntoDesdeTexto('https://www.google.com/maps/place/Escazu')).toEqual({ error: 'entradaNoReconocida' })
    expect(puntoDesdeTexto('40.4168, -3.7038')).toEqual({ error: 'geoFueraCR' })
    expect(puntoDesdeTexto('https://www.google.com/maps/@25.76,-80.19,12z')).toEqual({ error: 'geoFueraCR' })
  })
})

describe('urls', () => {
  it('Google Maps: abre una búsqueda con el texto codificado, o Costa Rica si no hay texto', () => {
    expect(urlBuscarEnGoogleMaps('Bodega Central, Heredia')).toBe('https://www.google.com/maps/search/?api=1&query=Bodega%20Central%2C%20Heredia')
    expect(urlBuscarEnGoogleMaps('  ')).toContain('query=Costa%20Rica')
  })

  it('Nominatim: solo Costa Rica, 5 resultados máximo, sin autocompletar', () => {
    const u = new URL(urlNominatim(' Heredia centro '))
    expect(u.origin).toBe('https://nominatim.openstreetmap.org')
    expect(u.searchParams.get('countrycodes')).toBe('cr')
    expect(u.searchParams.get('limit')).toBe('5')
    expect(u.searchParams.get('q')).toBe('Heredia centro')
  })
})

describe('parsearResultadosNominatim', () => {
  it('convierte la respuesta, redondea y descarta lo fuera de Costa Rica o malformado', () => {
    const r = parsearResultadosNominatim([
      { display_name: 'Heredia, Costa Rica', lat: '9.99907', lon: '-84.11702' },
      { display_name: 'Madrid', lat: '40.4', lon: '-3.7' },
      { display_name: '', lat: '9.9', lon: '-84.1' },
      { display_name: 'Sin coords', lat: 'x', lon: 'y' },
      null,
      'texto',
    ])
    expect(r).toEqual([{ nombre: 'Heredia, Costa Rica', latitud: 9.99907, longitud: -84.11702 }])
    expect(parsearResultadosNominatim({ error: 'x' })).toEqual([])
  })
})

describe('buscarLugar (con respuesta simulada)', () => {
  const resp = (status: number, cuerpo: unknown) => vi.fn().mockResolvedValue({ ok: status < 400, status, json: async () => cuerpo })

  it('devuelve los resultados', async () => {
    const pedir = resp(200, [{ display_name: 'San José', lat: '9.93', lon: '-84.08' }])
    const r = await buscarLugar('San José', pedir as unknown as typeof fetch)
    expect(r).toEqual({ resultados: [{ nombre: 'San José', latitud: 9.93, longitud: -84.08 }] })
    expect(pedir).toHaveBeenCalledTimes(1)
  })

  it('consulta corta: no llama a la red', async () => {
    const pedir = resp(200, [])
    expect(await buscarLugar('ab', pedir as unknown as typeof fetch)).toEqual({ error: 'buscarVacio' })
    expect(pedir).not.toHaveBeenCalled()
  })

  it('sin resultados, límite 429, error HTTP, JSON roto y red caída', async () => {
    expect(await buscarLugar('xyzxyz', resp(200, []) as unknown as typeof fetch)).toEqual({ error: 'buscarSinResultados' })
    expect(await buscarLugar('xyzxyz', resp(429, {}) as unknown as typeof fetch)).toEqual({ error: 'buscarLimite' })
    expect(await buscarLugar('xyzxyz', resp(500, {}) as unknown as typeof fetch)).toEqual({ error: 'buscarError' })
    const roto = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => { throw new Error('x') } })
    expect(await buscarLugar('xyzxyz', roto as unknown as typeof fetch)).toEqual({ error: 'buscarError' })
    const caida = vi.fn().mockRejectedValue(new TypeError('net'))
    expect(await buscarLugar('xyzxyz', caida as unknown as typeof fetch)).toEqual({ error: 'buscarError' })
  })
})

const CATALOGO = [
  {
    nombre: 'Heredia',
    cantones: [{ nombre: 'Belén', distritos: ['San Antonio', 'La Ribera'] }],
  },
  {
    nombre: 'San José',
    cantones: [{ nombre: 'Escazú', distritos: ['San Rafael'] }],
  },
]

describe('dirección inversa de Nominatim', () => {
  beforeEach(() => { reiniciarPoliticaNominatim() })

  it('arma la URL de reverse con latitud, longitud y dirección detallada en español', () => {
    const u = new URL(urlNominatimInverso(9.9341, -84.0795))
    expect(u.origin).toBe('https://nominatim.openstreetmap.org')
    expect(u.pathname).toBe('/reverse')
    expect(u.searchParams.get('lat')).toBe('9.9341')
    expect(u.searchParams.get('lon')).toBe('-84.0795')
    expect(u.searchParams.get('format')).toBe('jsonv2')
    expect(u.searchParams.get('addressdetails')).toBe('1')
    expect(u.searchParams.get('accept-language')).toBe('es')
  })

  it('traduce provincia, cantón y distrito del IGN aunque vengan con prefijo', () => {
    const json = {
      display_name: 'San Antonio, Cantón de Belén, Provincia de Heredia, Costa Rica',
      address: {
        country_code: 'cr',
        state: 'Provincia de Heredia',
        county: 'Cantón de Belén',
        city_district: 'Distrito San Antonio',
      },
    }
    expect(parsearDireccionNominatim(json, CATALOGO)).toEqual({
      provincia: 'Heredia',
      canton: 'Belén',
      distrito: 'San Antonio',
    })
  })

  it('sin catálogo del IGN conserva provincia y cantón locales y no bloquea por el distrito', () => {
    const json = {
      address: { country_code: 'cr', state: 'Heredia', county: 'Belén', suburb: 'San Antonio' },
    }
    expect(parsearDireccionNominatim(json)).toEqual({
      provincia: 'Heredia',
      canton: 'Belén',
      distrito: 'San Antonio',
    })
    expect(parsearDireccionNominatim({
      address: { country_code: 'cr', state: 'Heredia', county: 'Belén' },
    })).toEqual({ provincia: 'Heredia', canton: 'Belén', distrito: '' })
  })


  it('descarta respuestas fuera de Costa Rica o sin dirección reconocible', () => {
    expect(parsearDireccionNominatim({
      address: { country_code: 'es', state: 'Madrid' },
    }, CATALOGO)).toBeNull()
    expect(parsearDireccionNominatim({ address: { country_code: 'cr', state: 'Atlantis' } }, CATALOGO)).toBeNull()
    expect(parsearDireccionNominatim(null, CATALOGO)).toBeNull()
  })

  it('sin catálogo usa el nombre visible para provincia, cantón y distrito', () => {
    const json = {
      display_name: 'Calle 1, San Antonio, Cantón de Belén, Provincia de Heredia, Costa Rica',
      address: { country_code: 'cr', state: 'Heredia', county: 'Belén' },
    }
    expect(parsearDireccionNominatim(json)).toEqual({
      provincia: 'Heredia',
      canton: 'Belén',
      distrito: 'San Antonio',
    })
    expect(parsearDireccionNominatim({
      display_name: 'San Rafael, Escazú, San José, Costa Rica',
      address: { country_code: 'cr', state: 'San José', county: 'Escazú' },
    })).toEqual({
      provincia: 'San José',
      canton: 'Escazú',
      distrito: 'San Rafael',
    })
  })

  it('no inventa un distrito si no reconoce el cantón', () => {
    expect(parsearDireccionNominatim({
      address: { country_code: 'cr', state: 'Heredia', county: 'Cantón Desconocido', suburb: 'San Antonio' },
    })).toEqual({ provincia: 'Heredia', canton: '', distrito: '' })
  })

  it('invertirUbicacion devuelve la dirección o un error claro', async () => {
    const ok = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({
        address: { country_code: 'cr', state: 'Heredia', county: 'Belén', city_district: 'San Antonio' },
      }),
    })
    expect(await invertirUbicacion(9.93, -84.08, ok as unknown as typeof fetch, undefined, CATALOGO))
      .toEqual({ direccion: { provincia: 'Heredia', canton: 'Belén', distrito: 'San Antonio' } })
    expect(ok).toHaveBeenCalledWith(urlNominatimInverso(9.93, -84.08), expect.objectContaining({
      headers: { Accept: 'application/json' },
    }))

    expect(await invertirUbicacion(40.4, -3.7, ok as unknown as typeof fetch)).toEqual({ error: 'geoFueraCR' })
    const limite = vi.fn().mockResolvedValue({ ok: false, status: 429 })
    expect(await invertirUbicacion(9.93, -84.08, limite as unknown as typeof fetch)).toEqual({ error: 'reversoLimite' })
    const caida = vi.fn().mockRejectedValue(new TypeError('net'))
    expect(await invertirUbicacion(9.93, -84.08, caida as unknown as typeof fetch)).toEqual({ error: 'reversoError' })
    const vacio = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({}) })
    expect(await invertirUbicacion(9.93, -84.08, vacio as unknown as typeof fetch))
      .toEqual({ error: 'reversoSinResultados' })
  })

  it('la política de Nominatim comparte el turno entre búsqueda y dirección inversa (1 por segundo)', () => {
    expect(reservarConsultaNominatim(10_000)).toBe(true)
    expect(reservarConsultaNominatim(10_500)).toBe(false)
    expect(reservarConsultaNominatim(10_000 + ESPERA_NOMINATIM_MS)).toBe(true)
    expect(reservarConsultaNominatim(10_000 + ESPERA_NOMINATIM_MS + 1)).toBe(false)
  })
})

describe('rendimiento del parser de coordenadas (sin ReDoS)', () => {
  it('entrada de 40.000 caracteres se resuelve en menos de 50 ms', () => {
    for (const entrada of ['1' + ' '.repeat(40000) + 'x', '1.1' + ' '.repeat(40000) + 'x', '('.repeat(40000)]) {
      const t0 = performance.now()
      expect(puntoDesdeCoordenadas(entrada)).toBeNull()
      puntoDesdeTexto(entrada)
      expect(performance.now() - t0).toBeLessThan(50)
    }
  })
})
