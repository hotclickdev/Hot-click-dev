import { afterEach, describe, expect, it, vi } from 'vitest'
import { arcoDatosActivo, compraRapidaActiva,contenidoActivo, entregasPasosActivo, encendidoSalvoFalse, encontrarV3Activa, etiquetasActivo, fichaV2Activa, importarProductosActivo, navegacionV2Activa, paquetesInventarioActivo, temasTiendaActivo } from './featureFlags'

/** Desde 2026-12-18 el diseño nuevo está encendido por defecto: solo el valor exacto 'false' lo apaga. */
describe('encendidoSalvoFalse', () => {
  it('solo «false» apaga', () => {
    expect(encendidoSalvoFalse('false')).toBe(false)
    for (const v of [undefined, '', 'true', '1', 'FALSE', '0']) expect(encendidoSalvoFalse(v)).toBe(true)
  })
})

describe.each([
  ['VITE_FF_NAVEGACION_V2', navegacionV2Activa],
  ['VITE_FF_FICHA_V2', fichaV2Activa],
])('%s', (nombre, activa) => {
  afterEach(() => vi.unstubAllEnvs())

  it('está encendida por defecto (ausente o vacía)', () => {
    vi.stubEnv(nombre, '')
    expect(activa()).toBe(true)
  })

  it('«true» la enciende y solo «false» exacto la apaga', () => {
    vi.stubEnv(nombre, 'true')
    expect(activa()).toBe(true)
    vi.stubEnv(nombre, '1')
    expect(activa()).toBe(true)
    vi.stubEnv(nombre, 'false')
    expect(activa()).toBe(false)
  })
})

describe('VITE_FF_CONTENIDO', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('sigue apagada por defecto: solo «true» exacto la enciende', () => {
    vi.stubEnv('VITE_FF_CONTENIDO', '')
    expect(contenidoActivo()).toBe(false)
    vi.stubEnv('VITE_FF_CONTENIDO', '1')
    expect(contenidoActivo()).toBe(false)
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

/** D-02: la ficha/perfil de tienda y la navegación se apagan por separado. */
describe('banderas independientes', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('apagar la navegación no apaga la ficha, y al revés', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', 'false')
    vi.stubEnv('VITE_FF_FICHA_V2', '')
    expect(navegacionV2Activa()).toBe(false)
    expect(fichaV2Activa()).toBe(true)
    vi.stubEnv('VITE_FF_NAVEGACION_V2', '')
    vi.stubEnv('VITE_FF_FICHA_V2', 'false')
    expect(navegacionV2Activa()).toBe(true)
    expect(fichaV2Activa()).toBe(false)
  })
})

describe('VITE_FF_COMPRA_RAPIDA', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('está apagada por defecto: solo «true» exacto la enciende', () => {
    vi.stubEnv('VITE_FF_COMPRA_RAPIDA', '')
    expect(compraRapidaActiva()).toBe(false)
    for (const v of ['1', 'TRUE', 'false', 'yes']) {
      vi.stubEnv('VITE_FF_COMPRA_RAPIDA', v)
      expect(compraRapidaActiva()).toBe(false)
    }
    vi.stubEnv('VITE_FF_COMPRA_RAPIDA', 'true')
    expect(compraRapidaActiva()).toBe(true)
  })
})

/** «Encontrar» y los paquetes de inventario nacen APAGADOS: solo el valor exacto 'true' los enciende. */
describe.each([
  ['VITE_FF_ENCONTRAR_V3', encontrarV3Activa],
  ['VITE_FF_PAQUETES_INVENTARIO', paquetesInventarioActivo],
  ['VITE_FF_ENTREGAS_PASOS', entregasPasosActivo],
])('%s', (nombre, activa) => {
  afterEach(() => vi.unstubAllEnvs())

  it('está apagada por defecto (ausente, vacía o cualquier otro valor)', () => {
    vi.stubEnv(nombre, '')
    expect(activa()).toBe(false)
    for (const v of ['1', 'TRUE', 'false', 'si']) {
      vi.stubEnv(nombre, v)
      expect(activa()).toBe(false)
    }
  })

  it('solo «true» exacto la enciende', () => {
    vi.stubEnv(nombre, 'true')
    expect(activa()).toBe(true)
  })
})

/** Etiquetas de producto nacen APAGADAS: solo el valor exacto 'true' las enciende. */
describe('VITE_FF_ETIQUETAS', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('está apagada por defecto (ausente, vacía o cualquier otro valor)', () => {
    vi.stubEnv('VITE_FF_ETIQUETAS', '')
    expect(etiquetasActivo()).toBe(false)
    for (const v of ['1', 'TRUE', 'false', 'si']) {
      vi.stubEnv('VITE_FF_ETIQUETAS', v)
      expect(etiquetasActivo()).toBe(false)
    }
  })

  it('solo «true» exacto la enciende', () => {
    vi.stubEnv('VITE_FF_ETIQUETAS', 'true')
    expect(etiquetasActivo()).toBe(true)
  })
})

/** Importar productos nace APAGADO: solo el valor exacto 'true' lo enciende. */
describe('VITE_FF_IMPORTAR_PRODUCTOS', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('solo «true» exacto la enciende', () => {
    for (const v of ['', '1', 'TRUE', 'false', 'si']) {
      vi.stubEnv('VITE_FF_IMPORTAR_PRODUCTOS', v)
      expect(importarProductosActivo()).toBe(false)
    }
    vi.stubEnv('VITE_FF_IMPORTAR_PRODUCTOS', 'true')
    expect(importarProductosActivo()).toBe(true)
  })
})

/** Temas de tienda nacen APAGADOS: solo el valor exacto true los enciende. */
describe('VITE_FF_TEMAS_TIENDA', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('solo «true» exacto la enciende', () => {
    for (const v of ['', '1', 'TRUE', 'false', 'si']) {
      vi.stubEnv('VITE_FF_TEMAS_TIENDA', v)
      expect(temasTiendaActivo()).toBe(false)
    }
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    expect(temasTiendaActivo()).toBe(true)
  })
})
