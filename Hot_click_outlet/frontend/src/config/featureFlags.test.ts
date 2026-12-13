import { afterEach, describe, expect, it, vi } from 'vitest'
import { contenidoActivo, fichaV2Activa, interruptor, navegacionV2Activa } from './featureFlags'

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

/** Diseño nuevo encendido (2026-12-13): en producción sin valor = encendido; 'false' lo apaga; 'true' lo enciende. */
describe('interruptor del diseño nuevo (valor por defecto según el compilado)', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('«true» enciende y «false» apaga, sea cual sea el valor por defecto', () => {
    expect(interruptor('true', false)).toBe(true)
    expect(interruptor('true', true)).toBe(true)
    expect(interruptor('false', true)).toBe(false)
    expect(interruptor('false', false)).toBe(false)
  })

  it('sin valor (vacío, ausente u otro texto) usa el valor por defecto', () => {
    expect(interruptor('', true)).toBe(true)
    expect(interruptor(undefined, true)).toBe(true)
    expect(interruptor('1', true)).toBe(true)
    expect(interruptor('', false)).toBe(false)
    expect(interruptor(undefined, false)).toBe(false)
  })

  it('en las pruebas unitarias (no es producción) el diseño nuevo sigue apagado sin valor, y «false» lo apaga', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', '')
    vi.stubEnv('VITE_FF_FICHA_V2', 'false')
    expect(navegacionV2Activa()).toBe(false)
    expect(fichaV2Activa()).toBe(false)
  })
})

/** El dueño apagó la navegación nueva el 2026-12-13 (no seguía el prototipo): solo el valor exacto 'true' la enciende. */
describe('VITE_FF_NAVEGACION_V2 solo se enciende con «true»', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('«false», «1», vacío o ausente la dejan apagada', () => {
    for (const valor of ['false', '1', 'TRUE', '']) {
      vi.stubEnv('VITE_FF_NAVEGACION_V2', valor)
      expect(navegacionV2Activa()).toBe(false)
    }
  })

  it('«true» la enciende', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', 'true')
    expect(navegacionV2Activa()).toBe(true)
  })
})
