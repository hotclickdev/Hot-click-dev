import { describe, expect, it } from 'vitest'
import {
  coordenadasValidas,
  direccionEntregaObligatoria,
  direccionEntregaParaEnviar,
  interpretarDireccionEntrega,
  puntoDesdeTexto,
  urlGoogleEntrega,
  urlWaze,
} from './ubicacionEntrega'
import { validarPasoRecoleccion } from './recoleccionPasos'
import { ZONA_GAM } from './zonaLogistica'
import type { RecoleccionCreatePayload } from './recoleccionTipos'

const PUNTO = { latitud: 9.9341, longitud: -84.0877 }
const form: RecoleccionCreatePayload = {
  zona: ZONA_GAM, direccionRecoleccion: 'A', contactoRecoleccion: 'B', telefonoRecoleccion: '8',
  direccionEntrega: '', contactoEntrega: 'Ana', telefonoEntrega: '8888', notas: '',
}

describe('enlaces de entrega', () => {
  it('arma Google Maps y Waze con coordenadas válidas', () => {
    expect(urlGoogleEntrega(9.9341, -84.0877)).toBe('https://www.google.com/maps/search/?api=1&query=9.9341,-84.0877')
    expect(urlWaze(9.9341, -84.0877)).toBe('https://waze.com/ul?ll=9.9341,-84.0877&navigate=yes')
  })
  it('rechaza coordenadas fuera de rango o no numéricas', () => {
    expect(coordenadasValidas(91, 0)).toBe(false)
    expect(coordenadasValidas(0, 181)).toBe(false)
    expect(coordenadasValidas(Number.NaN, 0)).toBe(false)
    expect(urlWaze(100, 0)).toBeNull()
    expect(urlGoogleEntrega(0, -200)).toBeNull()
  })
})

describe('puntoDesdeTexto', () => {
  it('lee enlace de Google, de Waze y coordenadas sueltas', () => {
    expect(puntoDesdeTexto('https://www.google.com/maps/@9.9341,-84.0877,17z')).toEqual(PUNTO)
    expect(puntoDesdeTexto('https://waze.com/ul?ll=9.9341%2C-84.0877&navigate=yes')).toEqual(PUNTO)
    expect(puntoDesdeTexto('9.9341, -84.0877')).toEqual(PUNTO)
  })
  it('devuelve null con texto sin coordenadas o fuera de rango', () => {
    expect(puntoDesdeTexto('')).toBeNull()
    expect(puntoDesdeTexto('https://maps.app.goo.gl/abc')).toBeNull()
    expect(puntoDesdeTexto('99.5, -84.0877')).toBeNull()
  })
})

describe('dirección derivada', () => {
  it('sin mapa la dirección escrita es obligatoria y viaja tal cual', () => {
    expect(direccionEntregaObligatoria(null)).toBe(true)
    expect(direccionEntregaParaEnviar(null, '  Casa azul  ')).toBe('Casa azul')
  })
  it('con mapa es opcional y se deriva el enlace (con referencias si hay)', () => {
    expect(direccionEntregaObligatoria(PUNTO)).toBe(false)
    expect(direccionEntregaParaEnviar(PUNTO, '')).toBe('Ubicación en mapa: https://www.google.com/maps/search/?api=1&query=9.9341,-84.0877')
    expect(direccionEntregaParaEnviar(PUNTO, 'Portón negro')).toMatch(/ \| Referencias: Portón negro$/)
  })
  it('no pasa de 500 caracteres', () => {
    expect(direccionEntregaParaEnviar(PUNTO, 'x'.repeat(900)).length).toBeLessThanOrEqual(500)
  })
  it('se interpreta de vuelta para la lista', () => {
    const texto = direccionEntregaParaEnviar(PUNTO, 'Portón negro')
    expect(interpretarDireccionEntrega(texto)).toEqual({ punto: PUNTO, referencias: 'Portón negro' })
    expect(interpretarDireccionEntrega('Ubicación en mapa: https://www.google.com/maps/search/?api=1&query=9.9341,-84.0877').referencias).toBe('')
    expect(interpretarDireccionEntrega('San José, casa 5')).toEqual({ punto: null, referencias: 'San José, casa 5' })
    expect(interpretarDireccionEntrega('Ubicación en mapa: https://evil.example').punto).toBeNull()
  })
})

describe('validación del paso de entrega', () => {
  it('sin mapa exige dirección; con mapa no', () => {
    expect(validarPasoRecoleccion(2, form)).toMatch(/cliente/)
    expect(validarPasoRecoleccion(2, form, PUNTO)).toBeNull()
  })
  it('con mapa igual exige nombre y teléfono del cliente', () => {
    expect(validarPasoRecoleccion(2, { ...form, contactoEntrega: '' }, PUNTO)).toMatch(/cliente/)
  })
})
