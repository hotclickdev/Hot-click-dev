import { describe, expect, it } from 'vitest'
import { OCULTO, armarCaso, enmascarar, partirRespuesta, pideSoporte, siguienteCorte } from './asesorTexto'

describe('partirRespuesta', () => {
  it('una respuesta corta se ve completa', () => {
    expect(partirRespuesta('Te quedan 2 unidades.')).toEqual({ corto: 'Te quedan 2 unidades.', hayMas: false })
  })

  it('una larga se corta en el final de una oración', () => {
    const { corto, hayMas } = partirRespuesta('Esta semana vendiste más que la anterior. '.repeat(20))
    expect(hayMas).toBe(true)
    expect(corto.length).toBeLessThanOrEqual(281)
    expect(corto.endsWith('anterior.')).toBe(true)
  })

  it('no deja una negrita abierta', () => {
    const { corto } = partirRespuesta(`Primera parte con texto suficiente para llegar a sesenta letras. ${'**Café. Molido** y más texto. '.repeat(20)}`)
    expect((corto.match(/\*\*/g) ?? []).length % 2).toBe(0)
    const sinPuntos = partirRespuesta(`${'palabra '.repeat(30)}**${'negrita '.repeat(40)}**`).corto
    expect((sinPuntos.match(/\*\*/g) ?? []).length % 2).toBe(0)
  })
})

describe('siguienteCorte', () => {
  it('avanza por palabras enteras y siempre termina', () => {
    const texto = 'Lo que más vendés es café molido y tazas azules de cerámica'
    let n = 0
    let pasos = 0
    while (n < texto.length && pasos < 200) {
      const sig = siguienteCorte(texto, n)
      expect(sig).toBeGreaterThan(n)
      expect(sig === texto.length || texto[sig] === ' ').toBe(true)
      n = sig
      pasos++
    }
    expect(n).toBe(texto.length)
  })
})

describe('pideSoporte', () => {
  it.each(['Quiero hablar con una persona', 'soporte', '¡Humano!', 'necesito contactar a soporte', 'I want to talk to a human', 'quero falar com uma pessoa'])('«%s» sí', (t) => {
    expect(pideSoporte(t)).toBe(true)
  })
  it.each(['¿Qué se me agota?', '¿Cuántas personas me compraron?', '¿Cómo escribo una descripción?', 'Un cliente quiere hablar conmigo'])('«%s» no', (t) => {
    expect(pideSoporte(t)).toBe(false)
  })
})

describe('enmascarar', () => {
  it.each([
    ['mi correo es persona@example.com'],
    ['llamame al 8000-0000'],
    ['tarjeta 4000 0000 0000 0000'],
    ['cédula 1-0000-0000'],
    ['contraseña: hola123'],
    ['Bearer abcdefghijkl'],
    [`la llave a1${'b2'.repeat(20)}`],
  ])('oculta el dato de «%s»', (t) => {
    expect(enmascarar(t)).toContain(OCULTO)
    expect(enmascarar(t)).not.toMatch(/example\.com|0000|hola123|abcdefghijkl|b2b2/)
  })

  it.each(['El pedido #1042 cuesta ₡18.500', 'Vendí ₡1.250.000 en 30 días', 'Fue el 2026-12-27', 'ORD-2026-00123 no abre'])('deja igual «%s»', (t) => {
    expect(enmascarar(t)).toBe(t)
  })
})

describe('armarCaso', () => {
  const base = { negocio: 'Café Demo', plan: 'Plan PYME', pantalla: '/pyme/pedidos' }

  it('lleva la etiqueta [ASESOR], el contexto fijo y el resumen ya enmascarado', () => {
    const caso = armarCaso({ ...base, resumen: ' No puedo emitir la factura.\nMi correo es persona@example.com ' })
    expect(caso.titulo).toBe('[ASESOR] No puedo emitir la factura.')
    expect(caso.descripcion).toBe(`Origen: Asesor · Negocio: Café Demo · Rol: Dueño · Plan: Plan PYME · Pantalla: /pyme/pedidos\n\nNo puedo emitir la factura.\nMi correo es ${OCULTO}`)
  })

  it('el título cabe en el límite del ticket (150) aunque el resumen sea largo', () => {
    expect(armarCaso({ ...base, resumen: 'a '.repeat(500) }).titulo.length).toBeLessThanOrEqual(150)
  })
})
