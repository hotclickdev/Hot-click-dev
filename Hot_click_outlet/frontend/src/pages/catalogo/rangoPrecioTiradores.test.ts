import { describe, expect, it } from 'vitest'

import { minimoVaArriba, posicionesRango, valorArrastreMaximo, valorArrastreMinimo } from './rangoPrecioTiradores'

describe('posicionesRango', () => {
  it('juntos al inicio: tramo vacío en el borde izquierdo y el máximo queda arriba como hoy', () => {
    const p = posicionesRango('0', '0', 30000)
    expect(p).toEqual({ minimo: 0, maximo: 0, izquierda: 0, ancho: 0 })
    expect(minimoVaArriba(p.minimo, p.maximo, 30000)).toBe(false)
  })
  it('juntos al tope: el mínimo queda arriba para poder volver a bajarlo con el dedo', () => {
    const p = posicionesRango('30000', '', 30000)
    expect(p).toEqual({ minimo: 30000, maximo: 30000, izquierda: 100, ancho: 0 })
    expect(minimoVaArriba(p.minimo, p.maximo, 30000)).toBe(true)
  })
  it('juntos en la mitad derecha: el mínimo queda arriba; en la mitad izquierda no', () => {
    const derecha = posicionesRango('20000', '20000', 30000)
    expect(minimoVaArriba(derecha.minimo, derecha.maximo, 30000)).toBe(true)
    const izquierda = posicionesRango('10000', '10000', 30000)
    expect(minimoVaArriba(izquierda.minimo, izquierda.maximo, 30000)).toBe(false)
  })
  it('cruzados: se dibujan tal cual, sin corregir los campos', () => {
    const p = posicionesRango('25000', '10000', 30000)
    expect(p).toEqual({ minimo: 25000, maximo: 10000, izquierda: (25000 / 30000) * 100, ancho: 0 })
    expect(minimoVaArriba(p.minimo, p.maximo, 30000)).toBe(false)
  })
  it('texto inválido o negativo se dibuja como si estuviera vacío', () => {
    expect(posicionesRango('abc', 'abc', 30000)).toEqual({ minimo: 0, maximo: 30000, izquierda: 0, ancho: 100 })
    expect(posicionesRango('-100', '-50', 30000)).toEqual({ minimo: 0, maximo: 30000, izquierda: 0, ancho: 100 })
    expect(posicionesRango('', '0', 30000)).toEqual({ minimo: 0, maximo: 0, izquierda: 0, ancho: 0 })
  })
  it('un valor que no es múltiplo del salto no se redondea mientras no se mueva el tirador', () => {
    const p = posicionesRango('12345', '32100', 50000)
    expect(p.minimo).toBe(12345)
    expect(p.maximo).toBe(32100)
    expect(p.izquierda).toBe((12345 / 50000) * 100)
  })
})

describe('valorArrastreMinimo y valorArrastreMaximo', () => {
  it('con los campos cruzados se mueve solo el tirador que la persona toca', () => {
    expect(valorArrastreMinimo(15000, 25000, 10000)).toBe(15000)
    expect(valorArrastreMinimo(28000, 25000, 10000)).toBe(28000)
    expect(valorArrastreMaximo(20000, 25000, 10000)).toBe(20000)
    expect(valorArrastreMaximo(5000, 25000, 10000)).toBe(5000)
  })
  it('sin cruzar, cada tirador respeta al otro como hoy', () => {
    expect(valorArrastreMinimo(28000, 10000, 20000)).toBe(20000)
    expect(valorArrastreMaximo(5000, 10000, 20000)).toBe(10000)
  })
})
