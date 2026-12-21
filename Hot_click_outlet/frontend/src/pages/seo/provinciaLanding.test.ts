import { describe, expect, it } from 'vitest'
import { esProvinciaVacia, reintentarProvincia } from './provinciaLanding'

describe('landing de provincia: vacío vs fallo (QA F1-003)', () => {
  it('solo un 404 es "sin tiendas"', () => {
    expect(esProvinciaVacia({ response: { status: 404 } })).toBe(true)
    expect(esProvinciaVacia({ response: { status: 429 } })).toBe(false)
    expect(esProvinciaVacia({ response: { status: 503 } })).toBe(false)
    expect(esProvinciaVacia({ code: 'ERR_NETWORK' })).toBe(false)
  })

  it('reintenta el 429 y la red, pero no el 404', () => {
    expect(reintentarProvincia(0, { response: { status: 429 } })).toBe(true)
    expect(reintentarProvincia(2, { response: { status: 429 } })).toBe(false)
    expect(reintentarProvincia(0, { response: { status: 404 } })).toBe(false)
  })
})
