import { describe, expect, it } from 'vitest'
import {
  claveErrorGeolocalizacion,
  dentroDeCostaRica,
  leerCoordenada,
  puntoDesdeTexto,
  redondearCoordenada,
} from './mapaBodegaHelpers'

describe('mapaBodegaHelpers', () => {
  it('lee coordenadas con punto o coma y rechaza basura', () => {
    expect(leerCoordenada(' 9,9341 ')).toBe(9.9341)
    expect(leerCoordenada('-84.0795')).toBe(-84.0795)
    expect(leerCoordenada('abc')).toBeNull()
    expect(leerCoordenada('')).toBeNull()
    expect(leerCoordenada('1e3')).toBeNull()
  })

  it('solo acepta puntos dentro de Costa Rica', () => {
    expect(puntoDesdeTexto('9.9341', '-84.0795')).toEqual({ latitud: 9.9341, longitud: -84.0795 })
    expect(puntoDesdeTexto('40.4', '-3.7')).toBeNull()
    expect(puntoDesdeTexto('9.9', '')).toBeNull()
    expect(dentroDeCostaRica(9.7489, -83.7534)).toBe(true)
  })

  it('redondea a 6 decimales', () => {
    expect(redondearCoordenada(9.93412345678)).toBe(9.934123)
  })

  it('traduce los códigos de error del navegador', () => {
    expect(claveErrorGeolocalizacion(1)).toBe('geoDenegado')
    expect(claveErrorGeolocalizacion(2)).toBe('geoNoDisponible')
    expect(claveErrorGeolocalizacion(3)).toBe('geoTiempo')
    expect(claveErrorGeolocalizacion(undefined)).toBe('geoDesconocido')
  })
})
