import { describe, expect, it } from 'vitest'
import { VENTANA_ANTIRREBOTE_MS, esAgregadoRepetido } from './antirreboteAgregar'

describe('antirrebote de «Agregar» (QA C-014)', () => {
  it('el primer toque siempre agrega', () => {
    expect(esAgregadoRepetido(0, 1_000)).toBe(false)
  })

  it('toques pegados dentro de la ventana no vuelven a sumar', () => {
    expect(esAgregadoRepetido(10_000, 10_150)).toBe(true)
    expect(esAgregadoRepetido(10_000, 10_000 + VENTANA_ANTIRREBOTE_MS - 1)).toBe(true)
  })

  it('pasada la ventana es una nueva intención y suma', () => {
    expect(esAgregadoRepetido(10_000, 10_000 + VENTANA_ANTIRREBOTE_MS)).toBe(false)
  })

  it('un reloj que retrocede no bloquea el agregado', () => {
    expect(esAgregadoRepetido(10_000, 9_000)).toBe(false)
  })
})
