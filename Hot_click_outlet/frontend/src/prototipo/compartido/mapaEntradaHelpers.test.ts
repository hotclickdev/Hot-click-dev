import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  ESPERA_NOMINATIM_MS,
  buscarLugar,
  consultaCentroDivision,
  esperarTurnoNominatim,
  parsearResultadosNominatim,
  puntoDesdeCoordenadas,
  puntoDesdeTexto,
  urlBuscarEnGoogleMaps,
  urlNominatim,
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

describe('consultaCentroDivision', () => {
  it('usa el nivel más específico elegido con Costa Rica al final', () => {
    expect(consultaCentroDivision({ provincia: 'Heredia', canton: 'Belén', distrito: 'San Antonio' }))
      .toBe('San Antonio, Belén, Heredia, Costa Rica')
    expect(consultaCentroDivision({ provincia: 'Heredia', canton: 'Belén', distrito: '' }))
      .toBe('Belén, Heredia, Costa Rica')
    expect(consultaCentroDivision({ provincia: '', canton: '', distrito: '' })).toBeNull()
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

describe('esperarTurnoNominatim', () => {
  afterEach(() => { vi.useRealTimers() })

  it('deja pasar la primera consulta y separa las siguientes un segundo', async () => {
    vi.useFakeTimers()
    const listas: number[] = []
    const inicio = Date.now()
    const turnos = [1, 2, 3].map(() => esperarTurnoNominatim().then(() => { listas.push(Date.now() - inicio) }))
    await vi.advanceTimersByTimeAsync(ESPERA_NOMINATIM_MS * 3)
    await Promise.all(turnos)
    expect(listas).toEqual([0, ESPERA_NOMINATIM_MS, ESPERA_NOMINATIM_MS * 2])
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
