import { describe, expect, it } from 'vitest'
import { clasificarErrorCarga, clasificarRespuesta } from './cargaEncargo'

const errorCon = (status: number) => ({ response: { status } })

describe('clasificarErrorCarga', () => {
  it('400, 404 y 410 son enlaces que no existen', () => {
    expect(clasificarErrorCarga(errorCon(400))).toBe('noEncontrado')
    expect(clasificarErrorCarga(errorCon(404))).toBe('noEncontrado')
    expect(clasificarErrorCarga(errorCon(410))).toBe('noEncontrado')
  })

  it('429 y 500 piden reintentar', () => {
    expect(clasificarErrorCarga(errorCon(429))).toBe('falloCarga')
    expect(clasificarErrorCarga(errorCon(500))).toBe('falloCarga')
  })

  it('sin respuesta (mala señal) pide reintentar', () => {
    expect(clasificarErrorCarga(new Error('Network Error'))).toBe('falloCarga')
    expect(clasificarErrorCarga(undefined)).toBe('falloCarga')
  })

  it('un error que no es objeto pide reintentar', () => {
    expect(clasificarErrorCarga('fallo')).toBe('falloCarga')
    expect(clasificarErrorCarga(null)).toBe('falloCarga')
  })
})

describe('clasificarRespuesta', () => {
  it('una respuesta sin encargo no se encuentra', () => {
    expect(clasificarRespuesta(null)).toBeNull()
    expect(clasificarRespuesta(undefined)).toBeNull()
    expect(clasificarRespuesta({})).toBeNull()
    expect(clasificarRespuesta({ data: null })).toBeNull()
    expect(clasificarRespuesta({ data: {} })).toBeNull()
  })
})
