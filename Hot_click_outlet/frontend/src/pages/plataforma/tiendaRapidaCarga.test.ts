import { describe, expect, it } from 'vitest'
import { correoValido, falloCarga } from './tiendaRapidaCarga'

describe('fallo de la primera carga del enlace', () => {
  it('solo 404, 409 o 410 son «enlace no vigente»', () => {
    expect(falloCarga({ response: { status: 404 } })).toBe('enlace')
    expect(falloCarga({ response: { status: 409 } })).toBe('enlace')
    expect(falloCarga({ response: { status: 410 } })).toBe('enlace')
  })
  it('sin conexión, un 500 u otra cosa se puede reintentar', () => {
    expect(falloCarga(new Error('red'))).toBe('red')
    expect(falloCarga({ response: { status: 500 } })).toBe('red')
    expect(falloCarga({ response: {} })).toBe('red')
    expect(falloCarga(null)).toBe('red')
    expect(falloCarga(undefined)).toBe('red')
  })
})

describe('revisión del correo en el paso 2', () => {
  it('acepta algo antes de la @ y un dominio con punto', () => {
    expect(correoValido('ana@tienda.cr')).toBe(true)
    expect(correoValido('ana.mora@tienda.co.cr')).toBe(true)
    expect(correoValido(' ana@tienda.cr ')).toBe(true)
  })
  it('rechaza sin @, sin dueño, dominio sin punto o con espacios', () => {
    expect(correoValido('')).toBe(false)
    expect(correoValido('ana')).toBe(false)
    expect(correoValido('@tienda.cr')).toBe(false)
    expect(correoValido('ana@tienda')).toBe(false)
    expect(correoValido('ana tienda@tienda.cr')).toBe(false)
    expect(correoValido('ana@tienda.cr x')).toBe(false)
  })
})
