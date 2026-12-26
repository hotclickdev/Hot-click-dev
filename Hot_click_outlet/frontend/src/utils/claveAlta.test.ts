import { afterEach, describe, expect, it, vi } from 'vitest'
import { crearClaveAlta } from './claveAlta'

const clave = (c: ReturnType<typeof crearClaveAlta>, cuerpo: unknown) =>
  c.configPara(cuerpo).headers['X-Idempotency-Key']

describe('crearClaveAlta', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('el mismo contenido repite la clave (doble clic o reintento)', () => {
    const c = crearClaveAlta()
    const primera = clave(c, { nombreProducto: 'PRUEBA QA', precioVenta: 1000 })
    expect(primera).toBeTruthy()
    expect(clave(c, { nombreProducto: 'PRUEBA QA', precioVenta: 1000 })).toBe(primera)
  })

  it('otro contenido es otra alta', () => {
    const c = crearClaveAlta()
    expect(clave(c, { nombreProducto: 'PRUEBA QA 1' })).not.toBe(clave(c, { nombreProducto: 'PRUEBA QA 2' }))
  })

  it('tras reiniciar se puede crear a propósito otro producto igual', () => {
    const c = crearClaveAlta()
    const primera = clave(c, { nombreProducto: 'PRUEBA QA' })
    c.reiniciar()
    expect(clave(c, { nombreProducto: 'PRUEBA QA' })).not.toBe(primera)
  })

  it('cada formulario tiene su propia clave', () => {
    expect(clave(crearClaveAlta(), { a: 1 })).not.toBe(clave(crearClaveAlta(), { a: 1 }))
  })

  it('funciona sin crypto.randomUUID (http sin contexto seguro)', () => {
    vi.stubGlobal('crypto', {})
    const c = crearClaveAlta()
    expect(clave(c, { a: 1 })).toMatch(/^[a-z0-9]+-[a-z0-9]+$/)
  })
})
