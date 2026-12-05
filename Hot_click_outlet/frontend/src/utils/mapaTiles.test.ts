import { describe, expect, it } from 'vitest'
import {
  CENTRO_CR, aPixelMundo, dePixelMundo, posicionEnVisor, puntoEnVisor, redondearPunto, teselasVisibles, urlTesela,
} from './mapaTiles'

describe('mapaTiles', () => {
  it('ida y vuelta coordenada → píxel → coordenada', () => {
    const p = { latitud: 9.935, longitud: -84.085 }
    const v = dePixelMundo(aPixelMundo(p, 16), 16)
    expect(v.latitud).toBeCloseTo(p.latitud, 6)
    expect(v.longitud).toBeCloseTo(p.longitud, 6)
  })

  it('el centro del visor es el centro del mapa', () => {
    const c = puntoEnVisor(CENTRO_CR, 12, 400, 300, 200, 150)
    expect(c.latitud).toBeCloseTo(CENTRO_CR.latitud, 6)
    expect(c.longitud).toBeCloseTo(CENTRO_CR.longitud, 6)
  })

  it('un clic a la derecha y abajo da más este y más sur', () => {
    const c = puntoEnVisor(CENTRO_CR, 12, 400, 300, 300, 250)
    expect(c.longitud).toBeGreaterThan(CENTRO_CR.longitud)
    expect(c.latitud).toBeLessThan(CENTRO_CR.latitud)
  })

  it('la posición en el visor es la inversa del clic', () => {
    const clic = puntoEnVisor(CENTRO_CR, 14, 400, 300, 123, 77)
    const pos = posicionEnVisor(CENTRO_CR, 14, 400, 300, clic)
    expect(pos.x).toBeCloseTo(123, 3)
    expect(pos.y).toBeCloseTo(77, 3)
  })

  it('las teselas cubren el visor y la URL es de OSM', () => {
    const ts = teselasVisibles(CENTRO_CR, 12, 400, 300)
    expect(ts.length).toBeGreaterThanOrEqual(4)
    expect(Math.min(...ts.map((t) => t.izquierda))).toBeLessThanOrEqual(0)
    expect(Math.max(...ts.map((t) => t.izquierda)) + 256).toBeGreaterThanOrEqual(400)
    expect(urlTesela({ x: 1, y: 2, z: 3 })).toBe('https://tile.openstreetmap.org/3/1/2.png')
  })

  it('redondea a seis decimales', () => {
    expect(redondearPunto({ latitud: 9.12345678, longitud: -84.98765432 })).toEqual({ latitud: 9.123457, longitud: -84.987654 })
  })
})
