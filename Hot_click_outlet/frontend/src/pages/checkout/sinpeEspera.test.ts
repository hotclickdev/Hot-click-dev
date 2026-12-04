import { describe, expect, it } from 'vitest'
import { esEstadoFinal, estadoSinpeDesde, horaPlazo, minutosRestantes, plazoSinpeMs } from './sinpeEspera'

describe('plazoSinpeMs', () => {
  it('lee el LocalDateTime del backend como hora de Costa Rica (UTC-6)', () => {
    expect(plazoSinpeMs('2026-12-01T15:30:00')).toBe(Date.parse('2026-12-01T21:30:00Z'))
    expect(plazoSinpeMs('2026-12-01T15:30:00.123456')).toBe(Date.parse('2026-12-01T21:30:00.123Z'))
  })

  it('respeta una zona explícita', () => {
    expect(plazoSinpeMs('2026-12-01T15:30:00Z')).toBe(Date.parse('2026-12-01T15:30:00Z'))
    expect(plazoSinpeMs('2026-12-01T15:30:00-06:00')).toBe(Date.parse('2026-12-01T21:30:00Z'))
  })

  it('sin plazo o ilegible: null', () => {
    expect(plazoSinpeMs(null)).toBeNull()
    expect(plazoSinpeMs(undefined)).toBeNull()
    expect(plazoSinpeMs('  ')).toBeNull()
    expect(plazoSinpeMs('mañana')).toBeNull()
  })
})

describe('minutosRestantes', () => {
  it('redondea hacia arriba y no baja de 0', () => {
    const plazo = Date.parse('2026-12-01T21:30:00Z')
    expect(minutosRestantes(plazo, plazo - 61_000)).toBe(2)
    expect(minutosRestantes(plazo, plazo - 60_000)).toBe(1)
    expect(minutosRestantes(plazo, plazo)).toBe(0)
    expect(minutosRestantes(plazo, plazo + 5_000)).toBe(0)
  })
})

describe('horaPlazo', () => {
  it('muestra la hora de Costa Rica aunque el navegador esté en otra zona', () => {
    expect(horaPlazo(Date.parse('2026-12-01T21:30:00Z'), 'es-CR')).toMatch(/15:30|03:30/)
  })
})

describe('estadoSinpeDesde', () => {
  it('mapea el estado del pago', () => {
    expect(estadoSinpeDesde({ estadoPago: 'CAPTURADO' })).toBe('pagado')
    expect(estadoSinpeDesde({ estadoPago: 'FALLIDO' })).toBe('cerrado')
    expect(estadoSinpeDesde({ estadoPago: 'CANCELADO' })).toBe('cerrado')
    expect(estadoSinpeDesde({ estadoPago: 'PENDIENTE', sinpeRechazado: true })).toBe('rechazado')
    expect(estadoSinpeDesde({ estadoPago: 'PENDIENTE', sinpeRechazado: false })).toBe('pendiente')
    expect(estadoSinpeDesde({ estadoPago: 'PENDIENTE' })).toBe('pendiente')
    expect(estadoSinpeDesde(null)).toBe('pendiente')
  })

  it('un pago ya capturado gana sobre una marca de rechazo vieja', () => {
    expect(estadoSinpeDesde({ estadoPago: 'CAPTURADO', sinpeRechazado: true })).toBe('pagado')
  })

  it('solo pagado y cerrado son finales', () => {
    expect(esEstadoFinal('pagado')).toBe(true)
    expect(esEstadoFinal('cerrado')).toBe(true)
    expect(esEstadoFinal('rechazado')).toBe(false)
    expect(esEstadoFinal('pendiente')).toBe(false)
  })
})
