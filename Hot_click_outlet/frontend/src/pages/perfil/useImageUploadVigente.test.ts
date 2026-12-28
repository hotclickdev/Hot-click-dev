import { describe, it, expect } from 'vitest'
import { crearSubidaVigente } from './subidaVigente'

describe('subidaVigente (foto de opinión)', () => {
  it('quitar la foto a mitad de la subida deja la respuesta sin efecto', () => {
    const subida = crearSubidaVigente()
    const turno = subida.iniciar()
    subida.invalidar()
    expect(subida.esVigente(turno)).toBe(false)
  })

  it('la respuesta de la subida vigente sí se aplica', () => {
    const subida = crearSubidaVigente()
    const turno = subida.iniciar()
    expect(subida.esVigente(turno)).toBe(true)
  })

  it('una subida vieja no apaga el indicador de una nueva ni muestra su error', () => {
    const subida = crearSubidaVigente()
    const vieja = subida.iniciar()
    const nueva = subida.iniciar()
    expect(subida.esVigente(vieja)).toBe(false)
    expect(subida.esVigente(nueva)).toBe(true)
  })

  it('cada nueva subida invalida a todas las anteriores', () => {
    const subida = crearSubidaVigente()
    const primera = subida.iniciar()
    subida.iniciar()
    const tercera = subida.iniciar()
    expect(subida.esVigente(primera)).toBe(false)
    expect(subida.esVigente(tercera)).toBe(true)
  })

  it('quitar y volver a subir arranca con turno limpio', () => {
    const subida = crearSubidaVigente()
    const primera = subida.iniciar()
    subida.invalidar()
    const segunda = subida.iniciar()
    expect(subida.esVigente(primera)).toBe(false)
    expect(subida.esVigente(segunda)).toBe(true)
  })
})
