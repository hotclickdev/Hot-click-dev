import { describe, expect, it } from 'vitest'
import { errorRecuperar } from './errorRecuperar'

const conStatus = (status: number) => ({ response: { status } })

describe('errorRecuperar (paso 1: pedir código)', () => {
  it('400 y 404 dan el mismo texto sin revelar si el correo tiene cuenta', () => {
    expect(errorRecuperar(conStatus(400), 'correo').clave).toBe('forgot.errorGeneric')
    expect(errorRecuperar(conStatus(404), 'correo').clave).toBe('forgot.errorGeneric')
  })

  it('429 dice que hubo demasiados intentos', () => {
    expect(errorRecuperar(conStatus(429), 'correo')).toEqual({ clave: 'forgot.tooMany', borrarCodigo: false })
  })

  it('500 y sin respuesta piden revisar la conexión o lo genérico', () => {
    expect(errorRecuperar(conStatus(500), 'correo').clave).toBe('forgot.errorGeneric')
    expect(errorRecuperar(new Error('sin red'), 'correo').clave).toBe('comprador.seguimiento.errorTexto')
    expect(errorRecuperar('no es objeto', 'correo').clave).toBe('comprador.seguimiento.errorTexto')
  })
})

describe('errorRecuperar (paso 2: verificar código)', () => {
  it('400 y 404 marcan código incorrecto y borran el escrito', () => {
    expect(errorRecuperar(conStatus(400), 'codigo')).toEqual({ clave: 'forgot.badCode', borrarCodigo: true })
    expect(errorRecuperar(conStatus(404), 'codigo')).toEqual({ clave: 'forgot.badCode', borrarCodigo: true })
  })

  it('401 marca código incorrecto igual que los otros 4xx', () => {
    expect(errorRecuperar(conStatus(401), 'codigo')).toEqual({ clave: 'forgot.badCode', borrarCodigo: true })
  })

  it('429 conserva el código y pide esperar', () => {
    expect(errorRecuperar(conStatus(429), 'codigo')).toEqual({ clave: 'forgot.tooMany', borrarCodigo: false })
  })

  it('500, sin respuesta y error que no es objeto conservan el código', () => {
    expect(errorRecuperar(conStatus(500), 'codigo')).toEqual({ clave: 'forgot.errorGeneric', borrarCodigo: false })
    expect(errorRecuperar(new Error('sin red'), 'codigo')).toEqual({ clave: 'comprador.seguimiento.errorTexto', borrarCodigo: false })
    expect(errorRecuperar(undefined, 'codigo')).toEqual({ clave: 'comprador.seguimiento.errorTexto', borrarCodigo: false })
  })
})

describe('errorRecuperar (paso 3: guardar contraseña)', () => {
  it('un 4xx sigue mostrando el error de cambio', () => {
    expect(errorRecuperar(conStatus(400), 'nueva').clave).toBe('forgot.errorChange')
    expect(errorRecuperar(conStatus(401), 'nueva').clave).toBe('forgot.errorChange')
    expect(errorRecuperar(conStatus(404), 'nueva').clave).toBe('forgot.errorChange')
  })

  it('429, 500, sin respuesta y error que no es objeto', () => {
    expect(errorRecuperar(conStatus(429), 'nueva').clave).toBe('forgot.tooMany')
    expect(errorRecuperar(conStatus(500), 'nueva').clave).toBe('forgot.errorGeneric')
    expect(errorRecuperar(new Error('sin red'), 'nueva').clave).toBe('comprador.seguimiento.errorTexto')
    expect(errorRecuperar('no es objeto', 'nueva').clave).toBe('comprador.seguimiento.errorTexto')
    expect(errorRecuperar(conStatus(400), 'nueva').borrarCodigo).toBe(false)
  })
})
