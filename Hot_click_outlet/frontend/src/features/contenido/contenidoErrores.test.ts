import { describe, expect, it } from 'vitest'
import { claveErrorContenido, clasificarErrorContenido } from './contenidoErrores'

const err = (status: number, data: unknown) => ({ response: { status, data } })

describe('clasificarErrorContenido', () => {
  it.each(['TEXTO_SUPERPUESTO', 'MENORES', 'CONTENIDO_NO_PERMITIDO'])('400 con codigo %s es un rechazo', (codigo) => {
    const e = clasificarErrorContenido(err(400, { message: 'No va', data: { codigo, rechazado: true } }))
    expect(e).toEqual({ categoria: 'RECHAZO', mensaje: 'No va', codigo })
  })

  it('400 con mensaje y sin codigo es un archivo o dato inválido', () => {
    expect(clasificarErrorContenido(err(400, { message: 'El archivo no es una imagen' })).categoria).toBe('INVALIDO')
  })

  it('403 es cupo de videos lleno', () => {
    const e = clasificarErrorContenido(err(403, { message: 'Cupo' }))
    expect(e.categoria).toBe('CUPO_VIDEOS')
    expect(claveErrorContenido(e)).toBe('cupoVideos')
  })

  it('429 es demasiadas subidas seguidas', () => {
    const e = clasificarErrorContenido(err(429, { data: { codigo: 'DEMASIADAS_SUBIDAS' } }))
    expect(e.categoria).toBe('DEMASIADAS_SUBIDAS')
    expect(claveErrorContenido(e)).toBe('demasiadasSubidas')
  })

  it('409 CONTENIDO_CAMBIO (admin) se distingue de otros 409', () => {
    expect(clasificarErrorContenido(err(409, { data: { codigo: 'CONTENIDO_CAMBIO' } })).categoria).toBe('CONTENIDO_CAMBIO')
    expect(clasificarErrorContenido(err(409, {})).categoria).toBe('OTRO')
  })

  it('413 es archivo demasiado grande', () => {
    expect(claveErrorContenido(clasificarErrorContenido(err(413, {})))).toBe('grande')
  })

  it('503 con VIDEO_NO_DISPONIBLE (en data o arriba) sugiere enlace', () => {
    expect(clasificarErrorContenido(err(503, { data: { codigo: 'VIDEO_NO_DISPONIBLE' } })).categoria).toBe('VIDEO_NO_DISPONIBLE')
    expect(clasificarErrorContenido(err(503, { codigo: 'VIDEO_NO_DISPONIBLE' })).categoria).toBe('VIDEO_NO_DISPONIBLE')
  })

  it('un 503 distinto, un error de red o un valor raro caen en OTRO', () => {
    expect(clasificarErrorContenido(err(503, {})).categoria).toBe('OTRO')
    expect(clasificarErrorContenido(new Error('red')).categoria).toBe('OTRO')
    expect(clasificarErrorContenido(null).categoria).toBe('OTRO')
    expect(claveErrorContenido(clasificarErrorContenido(null))).toBe('generico')
  })
})
