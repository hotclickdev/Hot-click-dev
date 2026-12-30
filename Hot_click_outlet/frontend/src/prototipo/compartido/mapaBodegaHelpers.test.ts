import { describe, expect, it, vi } from 'vitest'
import {
  centroProvincia,
  claveErrorGeolocalizacion,
  dentroDeCostaRica,
  obtenerUbicacionActual,
  redondearCoordenada,
} from './mapaBodegaHelpers'

describe('mapaBodegaHelpers', () => {
  it('reconoce los límites de Costa Rica', () => {
    expect(dentroDeCostaRica(9.9341, -84.0795)).toBe(true)
    expect(dentroDeCostaRica(40.4, -3.7)).toBe(false)
  })

  it('redondea a 6 decimales', () => {
    expect(redondearCoordenada(9.93412345678)).toBe(9.934123)
  })

  it('da un centro de Costa Rica para la provincia elegida, sin importar tildes', () => {
    expect(centroProvincia('San José')).toEqual([9.6, -83.75])
    expect(centroProvincia('Limón')).toEqual([9.9, -83.3])
    expect(centroProvincia('  heredia ')).toEqual([10.35, -84.05])
    expect(centroProvincia('Desconocida')).toBeNull()
  })

  it('traduce los códigos de error del navegador', () => {
    expect(claveErrorGeolocalizacion(1)).toBe('geoDenegado')
    expect(claveErrorGeolocalizacion(2)).toBe('geoNoDisponible')
    expect(claveErrorGeolocalizacion(3)).toBe('geoTiempo')
    expect(claveErrorGeolocalizacion(undefined)).toBe('geoDesconocido')
  })

  describe('obtenerUbicacionActual', () => {
    const pos = (latitude: number, longitude: number) => ({ coords: { latitude, longitude } }) as GeolocationPosition
    const geoCon = (...respuestas: Array<GeolocationPosition | { code: number }>) => {
      const fn = vi.fn((ok: PositionCallback, mal: PositionErrorCallback) => {
        const r = respuestas.shift()!
        if ('coords' in r) ok(r)
        else mal(r as GeolocationPositionError)
      })
      return { getCurrentPosition: fn } as unknown as Geolocation & { getCurrentPosition: typeof fn }
    }

    it('éxito: devuelve el punto redondeado', async () => {
      const r = await obtenerUbicacionActual(geoCon(pos(9.93412345, -84.07951234)), true)
      expect(r).toEqual({ punto: { latitud: 9.934123, longitud: -84.079512 } })
    })
    it('permiso denegado: no reintenta', async () => {
      const g = geoCon({ code: 1 })
      expect(await obtenerUbicacionActual(g, true)).toEqual({ error: 'geoDenegado' })
      expect(g.getCurrentPosition).toHaveBeenCalledTimes(1)
    })
    it('tiempo agotado con GPS: reintenta con precisión normal y funciona', async () => {
      const g = geoCon({ code: 3 }, pos(9.9, -84.1))
      expect(await obtenerUbicacionActual(g, true)).toEqual({ punto: { latitud: 9.9, longitud: -84.1 } })
      expect(g.getCurrentPosition).toHaveBeenCalledTimes(2)
    })
    it('tiempo agotado dos veces', async () => {
      expect(await obtenerUbicacionActual(geoCon({ code: 3 }, { code: 3 }), true)).toEqual({ error: 'geoTiempo' })
    })
    it('ubicación no disponible dos veces', async () => {
      expect(await obtenerUbicacionActual(geoCon({ code: 2 }, { code: 2 }), true)).toEqual({ error: 'geoNoDisponible' })
    })
    it('navegador sin geolocalización o contexto inseguro', async () => {
      expect(await obtenerUbicacionActual(undefined, true)).toEqual({ error: 'geoNoSoportado' })
      expect(await obtenerUbicacionActual(geoCon(), false)).toEqual({ error: 'geoInseguro' })
    })
    it('fuera de Costa Rica', async () => {
      expect(await obtenerUbicacionActual(geoCon(pos(40.4, -3.7)), true)).toEqual({ error: 'geoFueraCR' })
    })
  })
})
