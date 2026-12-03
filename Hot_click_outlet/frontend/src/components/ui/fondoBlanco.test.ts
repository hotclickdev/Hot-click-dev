import { describe, expect, it } from 'vitest'
import { claveErrorFondoBlanco, codigoDeError } from './fondoBlanco'

describe('fondoBlanco', () => {
  it('traduce los códigos del backend a claves de texto', () => {
    expect(claveErrorFondoBlanco('SIN_CUPO')).toBe('fondoBlancoSinCupo')
    expect(claveErrorFondoBlanco('COLA_LLENA')).toBe('fondoBlancoOcupado')
    expect(claveErrorFondoBlanco('NO_DISPONIBLE')).toBe('fondoBlancoNoDisponible')
  })

  it('usa el error genérico con un código desconocido o vacío', () => {
    expect(claveErrorFondoBlanco('OTRO')).toBe('fondoBlancoError')
    expect(claveErrorFondoBlanco(undefined)).toBe('fondoBlancoError')
  })

  it('lee el código de un error de axios', () => {
    expect(codigoDeError({ response: { data: { data: { codigo: 'SIN_CUPO' } } } })).toBe('SIN_CUPO')
    expect(codigoDeError(new Error('x'))).toBeUndefined()
    expect(codigoDeError(null)).toBeUndefined()
  })
})
