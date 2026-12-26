import { afterEach, describe, expect, it, vi } from 'vitest'
import { ocasionesActivas } from '@/config/featureFlags'

describe('bandera VITE_FF_OCASIONES', () => {
  afterEach(() => vi.unstubAllEnvs())
  it('apagada por defecto y solo el valor exacto true la enciende', () => {
    vi.stubEnv('VITE_FF_OCASIONES', '')
    expect(ocasionesActivas()).toBe(false)
    vi.stubEnv('VITE_FF_OCASIONES', '1')
    expect(ocasionesActivas()).toBe(false)
    vi.stubEnv('VITE_FF_OCASIONES', 'true')
    expect(ocasionesActivas()).toBe(true)
  })
})
