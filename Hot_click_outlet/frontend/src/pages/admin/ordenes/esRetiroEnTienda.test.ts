import { describe, expect, it } from 'vitest'
import { esRetiroEnTienda } from './ordenesHelpers'

describe('esRetiroEnTienda', () => {
  it('solo retiro (o sin método) es retiro; los envíos web no', () => {
    expect(esRetiroEnTienda('RETIRO')).toBe(true)
    expect(esRetiroEnTienda('RETIRO_EN_TIENDA')).toBe(true)
    expect(esRetiroEnTienda(undefined)).toBe(true)
    expect(esRetiroEnTienda('ENVIO_A_DOMICILIO')).toBe(false)
    expect(esRetiroEnTienda('ENVIO_NORMAL_GAM')).toBe(false)
    expect(esRetiroEnTienda('ENVIO_NORMAL_FUERA_GAM')).toBe(false)
    expect(esRetiroEnTienda('ENVIO_RAPIDO')).toBe(false)
  })
})
