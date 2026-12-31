import { describe, expect, it } from 'vitest'
import { claveErrorIdentificacionSinpe, datosSinpeOnvo, tipoSinpeInicial } from './sinpeOnvo'

describe('sinpeOnvo', () => {
  it('cuenta empresa arranca con tipo 3, el resto con 0', () => {
    expect(tipoSinpeInicial(true)).toBe(3)
    expect(tipoSinpeInicial(false)).toBe(0)
  })
  it('datosSinpeOnvo arma el body o devuelve null (fail-closed)', () => {
    expect(datosSinpeOnvo(' 01-0000-0000 ', 0, '0000-0001')).toEqual({
      identificacion: '01-0000-0000', tipoIdentificacion: 0, telefono: '+50600000001',
    })
    expect(datosSinpeOnvo('01-0000-0000', 0, '')).toBeNull()
    expect(datosSinpeOnvo('01-0000-0000', 1, '00000001')).toBeNull()
  })
  it('acepta la cédula física como la escribe la gente y la manda en el formato de ONVO', () => {
    for (const escrita of ['101110111', '1-0111-0111', '01-0111-0111', '0101110111', ' 1 0111 0111 ']) {
      expect(datosSinpeOnvo(escrita, 0, '00000001')?.identificacion).toBe('01-0111-0111')
    }
  })
  it('no inventa dígitos: cédula incompleta o de otro tipo sigue sin pasar', () => {
    for (const escrita of ['10111011', '010111011', '1-0111-01111', '1-011-10111']) {
      expect(datosSinpeOnvo(escrita, 0, '00000001')).toBeNull()
    }
    expect(datosSinpeOnvo('101110111', 3, '00000001')).toBeNull()
  })
  it('dice qué está mal en vez de quedarse mudo', () => {
    expect(claveErrorIdentificacionSinpe('', 0)).toBeNull()
    expect(claveErrorIdentificacionSinpe('1-0111-0111', 0)).toBeNull()
    expect(claveErrorIdentificacionSinpe('1-0111', 0)).toBe('pos.pago.sinpeCedulaFisicaInvalida')
    expect(claveErrorIdentificacionSinpe('101110111', 3)).toBe('pos.pago.sinpeCedulaInvalida')
  })
})
