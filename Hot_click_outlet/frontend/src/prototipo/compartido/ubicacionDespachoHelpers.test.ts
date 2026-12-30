import { describe, expect, it } from 'vitest'
import {
  MAX_DIRECCION_EXACTA,
  UBICACION_INICIAL,
  conCanton,
  conProvincia,
  erroresUbicacion,
  payloadUbicacion,
  payloadUbicacionRegistro,
  ubicacionCompleta,
  type UbicacionDespacho,
} from './ubicacionDespachoHelpers'

const COMPLETA: UbicacionDespacho = {
  provincia: 'Heredia',
  canton: 'Belén',
  direccionExacta: '  Del Automercado 100 m sur  ',
  permiteRetiroCliente: true,
}

describe('erroresUbicacion', () => {
  it('marca provincia, cantón y dirección cuando están vacíos', () => {
    expect(erroresUbicacion(UBICACION_INICIAL)).toEqual({
      provincia: 'Elegí la provincia.',
      canton: 'Elegí el cantón.',
      direccionExacta: 'Escribí la dirección exacta.',
    })
  })

  it('rechaza un cantón que no pertenece a la provincia', () => {
    expect(erroresUbicacion({ ...COMPLETA, canton: 'Escazú' })).toEqual({ canton: 'Elegí el cantón.' })
  })

  it('no marca errores con la ubicación completa', () => {
    expect(erroresUbicacion(COMPLETA)).toEqual({})
    expect(ubicacionCompleta(COMPLETA)).toBe(true)
  })

  it('considera incompleta una dirección con solo espacios', () => {
    expect(ubicacionCompleta({ ...COMPLETA, direccionExacta: '   ' })).toBe(false)
  })
})

describe('conProvincia', () => {
  const CON_DISTRITO: UbicacionDespacho = { ...COMPLETA, distrito: 'San Antonio' }

  it('limpia el cantón si no pertenece a la nueva provincia y también el distrito', () => {
    expect(conProvincia(CON_DISTRITO, 'Limón')).toMatchObject({ provincia: 'Limón', canton: '', distrito: '' })
  })

  it('al cambiar de provincia siempre limpia el distrito, aunque el cantón siga siendo válido', () => {
    const sinCanton: UbicacionDespacho = { ...CON_DISTRITO, canton: '' }
    expect(conProvincia(sinCanton, 'Limón')).toMatchObject({ provincia: 'Limón', canton: '', distrito: '' })
    expect(conProvincia(CON_DISTRITO, 'Limón').distrito).toBe('')
  })

  it('conserva el cantón si sigue siendo válido', () => {
    expect(conProvincia(COMPLETA, 'Heredia').canton).toBe('Belén')
  })
})

describe('conCanton', () => {
  it('limpia el distrito al cambiar de cantón', () => {
    const conDistrito = { ...COMPLETA, distrito: 'San Antonio' }
    expect(conCanton(conDistrito, 'Barva')).toMatchObject({ provincia: 'Heredia', canton: 'Barva', distrito: '' })
    expect(conCanton(conDistrito, '')).toMatchObject({ canton: '', distrito: '' })
  })
})

describe('erroresUbicacion — distrito opcional', () => {
  it('no bloquea ni marca error de distrito aunque el IGN no haya cargado', () => {
    const errores = erroresUbicacion({ ...COMPLETA, distrito: '' })
    expect(errores).toEqual({})
    expect('distrito' in errores).toBe(false)
    expect(erroresUbicacion({ ...COMPLETA, distrito: undefined })).toEqual({})
  })
})

describe('payloadUbicacion', () => {
  it('manda strings (el backend recibe Map<String, String>) y recorta la dirección', () => {
    expect(payloadUbicacion(COMPLETA)).toEqual({
      provincia: 'Heredia',
      canton: 'Belén',
      direccionExacta: 'Del Automercado 100 m sur',
      permiteRetiroCliente: 'true',
    })
  })

  it('manda permiteRetiroCliente=false cuando el retiro está apagado', () => {
    expect(payloadUbicacion({ ...COMPLETA, permiteRetiroCliente: false }).permiteRetiroCliente).toBe('false')
  })

  it('incluye el pin solo cuando latitud y longitud son números', () => {
    expect(payloadUbicacion({ ...COMPLETA, latitud: 9.928069, longitud: -84.090725 })).toMatchObject({
      latitud: '9.928069',
      longitud: '-84.090725',
    })
    expect(payloadUbicacion({ ...COMPLETA, latitud: 9.9 }).latitud).toBeUndefined()
  })
})

describe('payloadUbicacionRegistro', () => {
  it('manda boolean real (DTO de alta) y recorta la dirección', () => {
    expect(payloadUbicacionRegistro(COMPLETA)).toEqual({
      provincia: 'Heredia',
      canton: 'Belén',
      direccionExacta: 'Del Automercado 100 m sur',
      permiteRetiroCliente: true,
    })
  })
})

describe('erroresUbicacion — largo de la dirección', () => {
  it(`rechaza direcciones de más de ${MAX_DIRECCION_EXACTA} caracteres`, () => {
    const larga = { ...COMPLETA, direccionExacta: 'd'.repeat(MAX_DIRECCION_EXACTA + 1) }
    expect(erroresUbicacion(larga).direccionExacta).toBe('La dirección no puede superar 255 caracteres.')
  })

  it('acepta justo el máximo (sin contar espacios de los extremos)', () => {
    const justa = { ...COMPLETA, direccionExacta: ` ${'d'.repeat(MAX_DIRECCION_EXACTA)} ` }
    expect(erroresUbicacion(justa)).toEqual({})
  })
})
