import { describe, expect, it } from 'vitest'
import { abrirModal, bloqueoBody, cerrarModal, modalArriba } from './modalApilado'

describe('pila de ventanas apiladas', () => {
  it('una ventana: queda arriba y al cerrarse la pila queda vacía', () => {
    const pila = abrirModal([], 'a')
    expect(pila).toEqual(['a'])
    expect(modalArriba(pila)).toBe('a')
    expect(modalArriba(cerrarModal(pila, 'a'))).toBeNull()
  })

  it('dos ventanas: la de arriba es la última abierta, la otra no responde a Escape', () => {
    const pila = abrirModal(abrirModal([], 'a'), 'b')
    expect(pila).toEqual(['a', 'b'])
    expect(modalArriba(pila)).toBe('b')
  })

  it('cierre en desorden: cerrar la de abajo deja la otra arriba', () => {
    const pila = cerrarModal(abrirModal(abrirModal([], 'a'), 'b'), 'a')
    expect(pila).toEqual(['b'])
    expect(modalArriba(pila)).toBe('b')
  })

  it('reapertura con onClose nuevo en cada dibujo: conserva su lugar y no se duplica', () => {
    const pila = abrirModal(abrirModal([], 'a'), 'b')
    expect(abrirModal(pila, 'a')).toBe(pila)
    expect(abrirModal(pila, 'a')).toEqual(['a', 'b'])
  })

  it('desmontaje abierta: sale de la pila aunque esté en medio y la de arriba pasa a ser la otra', () => {
    const pila = cerrarModal(abrirModal(abrirModal(abrirModal([], 'a'), 'b'), 'c'), 'b')
    expect(pila).toEqual(['a', 'c'])
    expect(modalArriba(pila)).toBe('c')
  })
})

describe('bloqueo del desplazamiento del body', () => {
  it('guarda el valor que tenía el body (aunque lo haya puesto otro componente) para devolverlo al liberar', () => {
    expect(bloqueoBody('scroll')).toEqual({ overflow: 'hidden', guardado: 'scroll' })
  })

  it('sin valor previo devuelve cadena vacía', () => {
    expect(bloqueoBody('')).toEqual({ overflow: 'hidden', guardado: '' })
    expect(bloqueoBody(null)).toEqual({ overflow: 'hidden', guardado: '' })
  })
})
