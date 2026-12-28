import { describe, expect, it } from 'vitest'
import { cifraResumen, montoIngresos, serieConDato } from './cifrasSinDato'

/*
 * QA: un 0 no es lo mismo que «no hay dato». Mientras carga o si el API falló,
 * la pantalla muestra «—» o un aviso; un 0 real sigue dibujándose como 0.
 */
describe('cifras sin dato', () => {
  it('el resumen dice «—» mientras carga y solo con la respuesta muestra la cifra', () => {
    expect(cifraResumen(0, true)).toBe('—')
    expect(cifraResumen(null, true)).toBe('—')
    expect(cifraResumen(0, false)).toBe('0')
    expect(cifraResumen(12500, false)).toBe('12.500')
    expect(cifraResumen(null, false)).toBe('—')
    expect(cifraResumen(NaN, false)).toBe('—')
    expect(cifraResumen(Infinity, false)).toBe('—')
  })

  it('la serie carga, avisa o se dibuja; un 0 real sigue en la serie', () => {
    expect(serieConDato([{ etiqueta: 'Visita', valor: null }], true).estado).toBe('carga')
    expect(serieConDato([{ etiqueta: 'Visita', valor: null }], false).estado).toBe('sinDato')
    const lista = serieConDato([
      { etiqueta: 'Visita', valor: 0 },
      { etiqueta: 'Pago', valor: 3, tono: 'verde' },
    ], false)
    expect(lista.estado).toBe('conDato')
    expect(lista.serie).toEqual([
      { etiqueta: 'Visita', valor: 0 },
      { etiqueta: 'Pago', valor: 3, tono: 'verde' },
    ])
  })

  it('una serie con algún campo nulo no se dibuja, aunque el resto tengan valor', () => {
    const lista = serieConDato([
      { etiqueta: 'Visita', valor: 10 },
      { etiqueta: 'Pago', valor: undefined },
    ], false)
    expect(lista.estado).toBe('sinDato')
    expect(lista.serie).toEqual([])
  })

  it('los ingresos del ranking usan ₡ y si no es número quedan en «—»', () => {
    expect(montoIngresos(20500)).toBe('₡20.500')
    expect(montoIngresos(0)).toBe('₡0')
    expect(montoIngresos('20500')).toBe('—')
    expect(montoIngresos(null)).toBe('—')
    expect(montoIngresos(Infinity)).toBe('—')
  })
})
