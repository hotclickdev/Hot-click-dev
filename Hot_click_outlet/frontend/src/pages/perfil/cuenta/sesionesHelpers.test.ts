import { describe, expect, it } from 'vitest'
import { fechaSesion, sesionesDe } from './sesionesHelpers'

describe('sesiones abiertas', () => {
  it('solo acepta una lista de sesiones', () => {
    expect(sesionesDe(null)).toEqual([])
    expect(sesionesDe({ success: false })).toEqual([])
    expect(sesionesDe([{ id: 1, dispositivo: null, ultimaActividad: '', actual: true }, null, {}])).toHaveLength(1)
  })

  it('no muestra una fecha inválida', () => {
    expect(fechaSesion('', 'es')).toBe('')
    expect(fechaSesion('2026-12-30T10:00:00-06:00', 'es')).toContain('2026')
  })
})
