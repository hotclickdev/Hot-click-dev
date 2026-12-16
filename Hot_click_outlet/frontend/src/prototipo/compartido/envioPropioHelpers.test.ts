import { describe, expect, it } from 'vitest'
import {
  ENVIO_PROPIO_INICIAL,
  MENSAJE_TARIFA_INVALIDA,
  errorTarifaEnvioPropio,
  payloadEnvioPropio,
} from './envioPropioHelpers'

describe('envío propio de la bodega', () => {
  it('apagado no manda nada y no valida la tarifa', () => {
    expect(payloadEnvioPropio(ENVIO_PROPIO_INICIAL)).toEqual({})
    expect(payloadEnvioPropio(undefined)).toEqual({})
    expect(errorTarifaEnvioPropio({ activo: false, tarifa: 'abc' })).toBeNull()
  })

  it('activo con tarifa vacía es envío gratis (0)', () => {
    expect(payloadEnvioPropio({ activo: true, tarifa: '' })).toEqual({ envioPropio: 'true', envioPropioTarifaCrc: '0' })
    expect(errorTarifaEnvioPropio({ activo: true, tarifa: '' })).toBeNull()
  })

  it('acepta puntos de miles y espacios', () => {
    expect(payloadEnvioPropio({ activo: true, tarifa: '3.500' }).envioPropioTarifaCrc).toBe('3500')
    expect(payloadEnvioPropio({ activo: true, tarifa: ' 2 500 ' }).envioPropioTarifaCrc).toBe('2500')
  })

  it('apagar una bodega existente manda envioPropio=false', () => {
    expect(payloadEnvioPropio({ activo: false, tarifa: '' }, true)).toEqual({ envioPropio: 'false' })
  })

  it('rechaza decimales (con punto o coma), texto, negativos y montos sobre el tope', () => {
    for (const tarifa of ['12,5', '3.5', '3.50', '1.2345', 'abc', '-100', '100001']) {
      expect(errorTarifaEnvioPropio({ activo: true, tarifa })).toBe(MENSAJE_TARIFA_INVALIDA)
    }
    expect(errorTarifaEnvioPropio({ activo: true, tarifa: '100000' })).toBeNull()
  })
})
