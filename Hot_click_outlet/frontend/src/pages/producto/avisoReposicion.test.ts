import { describe, expect, it } from 'vitest'
import { avisoYaEnviado, enviandoEnEsteProducto, mensajeFalloEnvio, validarCorreo } from './avisoReposicion'

describe('validarCorreo (aviso de reposición)', () => {
  it('recorta espacios y acepta un correo válido', () => {
    const r = validarCorreo('  ana@tienda.cr  ')
    expect(r.limpio).toBe('ana@tienda.cr')
    expect(r.valido).toBe(true)
  })

  it('rechaza un correo sin arroba', () => {
    expect(validarCorreo('ana.tienda.cr').valido).toBe(false)
  })

  it('rechaza un correo vacío o de espacios', () => {
    expect(validarCorreo('').valido).toBe(false)
    expect(validarCorreo('   ').valido).toBe(false)
  })
})

describe('mensajeFalloEnvio', () => {
  const FALBACK = 'No pudimos guardar tu aviso'

  it('con respuesta del servidor usa el mensaje del servidor', () => {
    const err = { response: { data: { message: 'Correo inválido' } } }
    expect(mensajeFalloEnvio(err, FALBACK)).toBe('Correo inválido')
  })

  it('sin respuesta del servidor (sin conexión) usa el fallback', () => {
    const err = new Error('Network Error')
    expect(mensajeFalloEnvio(err, FALBACK)).toBe(FALBACK)
  })

  it('con response en undefined también usa el fallback', () => {
    const err = { response: undefined, message: 'Network Error' }
    expect(mensajeFalloEnvio(err, FALBACK)).toBe(FALBACK)
  })
})

describe('enviandoEnEsteProducto', () => {
  it('solo bloquea el producto que se está enviando', () => {
    expect(enviandoEnEsteProducto(7, 7)).toBe(true)
    expect(enviandoEnEsteProducto(8, 7)).toBe(false)
    expect(enviandoEnEsteProducto(7, null)).toBe(false)
    expect(enviandoEnEsteProducto(undefined, null)).toBe(false)
  })
})

describe('avisoYaEnviado', () => {
  it('el mismo producto ya tiene su aviso enviado', () => {
    expect(avisoYaEnviado(7, 7)).toBe(true)
  })

  it('otro producto sigue disponible aunque el aviso venga tarde', () => {
    expect(avisoYaEnviado(8, 7)).toBe(false)
  })

  it('sin producto enviado o sin id no está enviado', () => {
    expect(avisoYaEnviado(7, null)).toBe(false)
    expect(avisoYaEnviado(null, 7)).toBe(false)
  })
})
