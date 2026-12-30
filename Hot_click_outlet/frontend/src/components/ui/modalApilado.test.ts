import { afterEach, describe, expect, it, vi } from 'vitest'
import { abrirModal, bloquearBody, cerrarModal, liberarBody, modalArriba } from './modalApilado'

describe('pila de ventanas apiladas', () => {
  it('una ventana: queda arriba y al cerrarse la pila queda vacía', () => {
    const pila = abrirModal([], 'a')
    expect(pila).toEqual(['a'])
    expect(modalArriba(pila)).toBe('a')
    expect(modalArriba(cerrarModal(pila, 'a'))).toBeNull()
  })

  it('dos ventanas: la de arriba es la última abierta', () => {
    const pila = abrirModal(abrirModal([], 'a'), 'b')
    expect(pila).toEqual(['a', 'b'])
    expect(modalArriba(pila)).toBe('b')
  })

  it('cierre en desorden: cerrar la de abajo deja la otra arriba', () => {
    const pila = cerrarModal(abrirModal(abrirModal([], 'a'), 'b'), 'a')
    expect(pila).toEqual(['b'])
    expect(modalArriba(pila)).toBe('b')
  })

  it('reapertura con la misma id: conserva su lugar y no se duplica', () => {
    const pila = abrirModal(abrirModal([], 'a'), 'b')
    expect(abrirModal(pila, 'a')).toBe(pila)
    expect(abrirModal(pila, 'a')).toEqual(['a', 'b'])
  })

  it('cierre o desmontaje en medio: sale de la pila y la de arriba pasa a ser la otra', () => {
    const pila = cerrarModal(abrirModal(abrirModal(abrirModal([], 'a'), 'b'), 'c'), 'b')
    expect(pila).toEqual(['a', 'c'])
    expect(modalArriba(pila)).toBe('c')
  })
})

function cuerpoEnMemoria(overflowInicial = '') {
  const cuerpo = { style: { overflow: overflowInicial } }
  vi.stubGlobal('document', { body: cuerpo })
  return cuerpo
}

describe('bloqueo del desplazamiento del body', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('la primera pieza guarda el valor previo del body y pone «hidden»; la última lo restaura', () => {
    const cuerpo = cuerpoEnMemoria('scroll')
    bloquearBody()
    expect(cuerpo.style.overflow).toBe('hidden')
    liberarBody()
    expect(cuerpo.style.overflow).toBe('scroll')
  })

  it('dos piezas: la primera que cierra no libera el body, solo la última', () => {
    const cuerpo = cuerpoEnMemoria('')
    bloquearBody()
    bloquearBody()
    liberarBody()
    expect(cuerpo.style.overflow).toBe('hidden')
    liberarBody()
    expect(cuerpo.style.overflow).toBe('')
  })

  it('si el valor previo era «hidden» puesto por otra pieza, al liberar se devuelve «» y no queda pegado', () => {
    const cuerpo = cuerpoEnMemoria('hidden')
    bloquearBody()
    bloquearBody()
    liberarBody()
    expect(cuerpo.style.overflow).toBe('hidden')
    liberarBody()
    expect(cuerpo.style.overflow).toBe('')
  })
})
