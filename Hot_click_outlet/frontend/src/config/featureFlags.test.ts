import { afterEach, describe, expect, it, vi } from 'vitest'
import { contenidoActivo } from './featureFlags'

describe('VITE_FF_CONTENIDO', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('está apagada por defecto y con cualquier valor que no sea "true"', () => {
    vi.stubEnv('VITE_FF_CONTENIDO', '')
    expect(contenidoActivo()).toBe(false)
    vi.stubEnv('VITE_FF_CONTENIDO', 'false')
    expect(contenidoActivo()).toBe(false)
    vi.stubEnv('VITE_FF_CONTENIDO', '1')
    expect(contenidoActivo()).toBe(false)
  })

  it('solo "true" la enciende', () => {
    vi.stubEnv('VITE_FF_CONTENIDO', 'true')
    expect(contenidoActivo()).toBe(true)
  })
})
