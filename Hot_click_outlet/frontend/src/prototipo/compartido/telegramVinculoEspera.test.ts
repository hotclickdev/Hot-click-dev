import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { decidirConsultaEspera, type EsperaVinculo } from './telegramVinculoEspera'

const espera = (generadaEn: number, expiraEnMin = 10): EsperaVinculo => ({
  link: { deepLink: 'https://t.me/hotclick_bot?start=ABC', expiraEnMin },
  generadaEn,
})

const MIN = 60_000

beforeEach(() => { vi.useFakeTimers() })
afterEach(() => { vi.useRealTimers() })

describe('decidirConsultaEspera', () => {
  it('consulta mientras el enlace está vigente y la pestaña está visible', () => {
    vi.setSystemTime(0)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('consultar')
    vi.setSystemTime(9 * MIN)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('consultar')
  })

  it('se detiene al cumplirse expiraEnMin y un instante antes sigue', () => {
    vi.setSystemTime(10 * MIN - 1)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('consultar')
    vi.setSystemTime(10 * MIN)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
    vi.setSystemTime(10 * MIN + 5 * MIN)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
  })

  it('no consulta con la pestaña oculta, aun con enlace vigente', () => {
    vi.setSystemTime(MIN)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: false, ahora: Date.now() }))
      .toBe('detener')
  })

  it('se detiene si ya está vinculado', () => {
    vi.setSystemTime(MIN)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: true, visible: true, ahora: Date.now() }))
      .toBe('detener')
  })

  it('se detiene si no hay enlace en espera', () => {
    vi.setSystemTime(MIN)
    expect(decidirConsultaEspera({ espera: null, vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('detener')
  })

  it('respeta el expiraEnMin de cada enlace, con el reloj avanzando', () => {
    vi.setSystemTime(0)
    const corta = espera(Date.now(), 5)
    vi.advanceTimersByTime(4 * MIN)
    expect(decidirConsultaEspera({ espera: corta, vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('consultar')
    vi.advanceTimersByTime(MIN)
    expect(decidirConsultaEspera({ espera: corta, vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
  })

  it('marca vencido si expiraEnMin no es finito o no es positivo', () => {
    vi.setSystemTime(MIN)
    expect(decidirConsultaEspera({ espera: espera(0, Number.NaN), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
    expect(decidirConsultaEspera({ espera: espera(0, 0), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
    expect(decidirConsultaEspera({ espera: espera(0, -1), vinculado: false, visible: true, ahora: Date.now() }))
      .toBe('vencido')
  })

  it('no consulta recién generado el enlace hasta pasar el primer POLL_MS', () => {
    vi.setSystemTime(0)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now(), minEsperaMs: 4000 }))
      .toBe('detener')
    vi.setSystemTime(3999)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now(), minEsperaMs: 4000 }))
      .toBe('detener')
    vi.setSystemTime(4000)
    expect(decidirConsultaEspera({ espera: espera(0), vinculado: false, visible: true, ahora: Date.now(), minEsperaMs: 4000 }))
      .toBe('consultar')
  })
})
