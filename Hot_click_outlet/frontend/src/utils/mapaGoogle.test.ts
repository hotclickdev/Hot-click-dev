import { describe, expect, it } from 'vitest'
import { puntoDesdeEnlaceGoogle, urlGoogleMaps } from './mapaGoogle'

describe('puntoDesdeEnlaceGoogle', () => {
  it('lee el pin de los enlaces que comparte Google Maps', () => {
    expect(puntoDesdeEnlaceGoogle('https://www.google.com/maps/@9.928069,-84.090725,17z'))
      .toEqual({ latitud: 9.928069, longitud: -84.090725 })
    expect(puntoDesdeEnlaceGoogle('https://www.google.com/maps/search/?api=1&query=9.92,-84.09'))
      .toEqual({ latitud: 9.92, longitud: -84.09 })
    expect(puntoDesdeEnlaceGoogle('https://maps.google.com/?q=9.5,-84.1'))
      .toEqual({ latitud: 9.5, longitud: -84.1 })
  })

  it('no inventa un pin si el enlace no trae coordenadas', () => {
    expect(puntoDesdeEnlaceGoogle('https://www.google.com/maps/place/Escazu')).toBeNull()
    expect(puntoDesdeEnlaceGoogle('bodega central')).toBeNull()
  })

  it('arma el enlace para abrir el pin', () => {
    expect(urlGoogleMaps(9.9, -84.1)).toContain('query=9.9,-84.1')
  })
})

describe('urlMapaIncrustado (MAN-3)', () => {
  it('usa el embed de OpenStreetMap con el pin, no Google Maps', async () => {
    const { urlMapaIncrustado } = await import('./mapaGoogle')
    const url = urlMapaIncrustado(10.3238, -84.4271)
    expect(url.startsWith('https://www.openstreetmap.org/export/embed.html?')).toBe(true)
    expect(url).toContain('marker=10.3238,-84.4271')
  })
})

describe('puntoDesdeEnlaceGoogle: pin exacto antes que centro de vista', () => {
  it('prefiere !3d!4d (el lugar) sobre @ (la vista)', () => {
    expect(puntoDesdeEnlaceGoogle('https://www.google.com/maps/place/X/@9.9,-84.0,15z/data=!3d9.934!4d-84.087'))
      .toEqual({ latitud: 9.934, longitud: -84.087 })
  })

  it('«Abrir en Google Maps» de una bodega usa lat,lng', () => {
    expect(urlGoogleMaps(9.9341, -84.0877)).toBe('https://www.google.com/maps/search/?api=1&query=9.9341,-84.0877')
  })
})
