import { describe, expect, it } from 'vitest'
import { decidirCarga, paradasHechas } from './repartidorCarga'

function errorConEstado(status?: number): unknown {
  return { response: status === undefined ? undefined : { status } }
}

describe('decidirCarga', () => {
  it('sin respuesta (fallo de red) conserva la ruta cargada; en la primera carga pide reintentar', () => {
    expect(decidirCarga(errorConEstado(), true)).toBe('sinSenal')
    expect(decidirCarga(new Error('Network Error'), true)).toBe('sinSenal')
    expect(decidirCarga(errorConEstado(), false)).toBe('fallo')
  })

  it('404 es enlace no disponible aunque hubiera una ruta cargada', () => {
    expect(decidirCarga(errorConEstado(404), true)).toBe('invalido')
    expect(decidirCarga(errorConEstado(404), false)).toBe('invalido')
  })

  it('429 conserva la ruta cargada; en la primera carga pide reintentar', () => {
    expect(decidirCarga(errorConEstado(429), true)).toBe('sinSenal')
    expect(decidirCarga(errorConEstado(429), false)).toBe('fallo')
  })

  it('500 conserva la ruta cargada; en la primera carga pide reintentar', () => {
    expect(decidirCarga(errorConEstado(500), true)).toBe('sinSenal')
    expect(decidirCarga(errorConEstado(500), false)).toBe('fallo')
  })

  it('401, 403 y 410 también son enlace no disponible', () => {
    expect(decidirCarga(errorConEstado(401), false)).toBe('invalido')
    expect(decidirCarga(errorConEstado(403), false)).toBe('invalido')
    expect(decidirCarga(errorConEstado(410), false)).toBe('invalido')
  })
})

describe('paradasHechas', () => {
  it('cuenta como hechas todas las paradas menos las PENDIENTE', () => {
    expect(paradasHechas([])).toBe(0)
    expect(paradasHechas([
      { resultado: 'PENDIENTE' },
      { resultado: 'ENTREGADO' },
      { resultado: 'NO_ENTREGADO' },
      { resultado: 'ENTREGADO' },
    ])).toBe(3)
  })
})
