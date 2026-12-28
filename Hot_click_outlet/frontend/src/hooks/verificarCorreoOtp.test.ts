import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { crearEnfriamientoReenvio } from './enfriamientoReenvio'
import { COOLDOWN_REENVIO_SEG } from '@/pages/auth/reenvioVerificacion'

describe('espera entre reenvíos del código de verificación', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('sin envío previo se puede pedir un código enseguida', () => {
    expect(crearEnfriamientoReenvio().faltan()).toBe(0)
  })

  it('tras un envío exitoso arranca la espera completa', () => {
    vi.setSystemTime(0)
    const enfriamiento = crearEnfriamientoReenvio()
    enfriamiento.iniciar()
    expect(enfriamiento.faltan()).toBe(COOLDOWN_REENVIO_SEG)
  })

  it('si se toca antes, avisa cuántos segundos faltan', () => {
    vi.setSystemTime(0)
    const enfriamiento = crearEnfriamientoReenvio()
    enfriamiento.iniciar()
    vi.advanceTimersByTime(20_000)
    expect(enfriamiento.faltan()).toBe(40)
  })

  it('pasada la espera se puede reintentar', () => {
    vi.setSystemTime(0)
    const enfriamiento = crearEnfriamientoReenvio()
    enfriamiento.iniciar()
    vi.advanceTimersByTime(COOLDOWN_REENVIO_SEG * 1000)
    expect(enfriamiento.faltan()).toBe(0)
  })

  it('una marca nueva tras vencer la espera arranca la espera de nuevo completa', () => {
    vi.setSystemTime(0)
    const enfriamiento = crearEnfriamientoReenvio()
    enfriamiento.iniciar()
    vi.advanceTimersByTime(COOLDOWN_REENVIO_SEG * 1000)
    enfriamiento.iniciar()
    vi.advanceTimersByTime(10_000)
    expect(enfriamiento.faltan()).toBe(50)
  })
})
