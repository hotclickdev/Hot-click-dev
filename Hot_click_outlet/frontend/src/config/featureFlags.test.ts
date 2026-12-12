import { afterEach, describe, expect, it, vi } from 'vitest'
import { contenidoActivo, fichaV2Activa, navegacionV2Activa } from './featureFlags'

/** D-02: la ficha/perfil de tienda nuevos y la navegación nueva se encienden por separado. */
describe('VITE_FF_FICHA_V2 y VITE_FF_NAVEGACION_V2 son independientes', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('apagadas por defecto', () => {
    vi.stubEnv('VITE_FF_FICHA_V2', '')
    vi.stubEnv('VITE_FF_NAVEGACION_V2', '')
    expect(fichaV2Activa()).toBe(false)
    expect(navegacionV2Activa()).toBe(false)
  })

  it('encender la navegación no enciende la ficha', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', 'true')
    vi.stubEnv('VITE_FF_FICHA_V2', '')
    expect(navegacionV2Activa()).toBe(true)
    expect(fichaV2Activa()).toBe(false)
  })

  it('encender la ficha no enciende la navegación', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', '')
    vi.stubEnv('VITE_FF_FICHA_V2', 'true')
    expect(fichaV2Activa()).toBe(true)
    expect(navegacionV2Activa()).toBe(false)
  })
})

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
