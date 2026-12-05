import { afterEach, describe, expect, it, vi } from 'vitest'
import { arcoDatosActivo, contenidoActivo } from './featureFlags'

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

describe('VITE_FF_ARCO_DATOS', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('está apagada por defecto y con cualquier valor que no sea "true"', () => {
    vi.stubEnv('VITE_FF_ARCO_DATOS', '')
    expect(arcoDatosActivo()).toBe(false)
    vi.stubEnv('VITE_FF_ARCO_DATOS', '1')
    expect(arcoDatosActivo()).toBe(false)
  })

  it('solo "true" la enciende', () => {
    vi.stubEnv('VITE_FF_ARCO_DATOS', 'true')
    expect(arcoDatosActivo()).toBe(true)
  })
})
