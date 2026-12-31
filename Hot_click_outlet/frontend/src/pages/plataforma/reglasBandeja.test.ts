import { describe, expect, it } from 'vitest'
import { crearCandado, estadosQuePidenConfirmar, paginaSegura, pideConfirmacion } from './reglasBandeja'

describe('Bandeja de encargos: reglas', () => {
  it('solo los dos estados de cierre piden confirmación, entre los cinco estados', () => {
    expect(estadosQuePidenConfirmar()).toEqual(['CANCELADO', 'NO_ENCONTRADO'])
    const estados = ['PENDIENTE', 'EN_BUSQUEDA', 'ENCONTRADO', 'NO_ENCONTRADO', 'CANCELADO']
    expect(estados.filter((e) => pideConfirmacion(e))).toEqual(['NO_ENCONTRADO', 'CANCELADO'])
  })

  it('sin páginas se queda en la primera y nunca pide una negativa', () => {
    expect(paginaSegura(0, 0)).toBe(0)
    expect(paginaSegura(3, 0)).toBe(0)
    expect(paginaSegura(-2, 4)).toBe(0)
  })

  it('una página fuera de rango vuelve a la última que existe', () => {
    expect(paginaSegura(3, 2)).toBe(1)
    expect(paginaSegura(1, 2)).toBe(1)
    expect(paginaSegura(0, 2)).toBe(0)
  })

  it('el candado deja pasar una sola llamada a la vez', () => {
    const candado = crearCandado()
    expect(candado.tomar()).toBe(true)
    expect(candado.tomar()).toBe(false)
    candado.liberar()
    expect(candado.tomar()).toBe(true)
  })

  it('el candado se libera tras un fallo', () => {
    const candado = crearCandado()
    expect(candado.tomar()).toBe(true)
    try {
      throw new Error('fallo')
    } catch {
      candado.liberar()
    }
    expect(candado.tomar()).toBe(true)
  })
})
