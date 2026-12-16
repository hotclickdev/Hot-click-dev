import { describe, expect, it } from 'vitest'
import { aplicarEnvioPropioVigente } from './useEnvioPropioVigente'
import { opcionesEnvioDestino, type PaqueteCheckout } from './checkoutHelpers'

const paquete = (bodegaId: string, envioPropio: PaqueteCheckout['envioPropio']): PaqueteCheckout => ({
  bodegaId, bodegaNombre: 'T', bodegaPermiteRetiro: false, items: [], subtotal: 0, envioPropio,
})

describe('revalidar el envío propio con el servidor', () => {
  it('reemplaza la tarifa vieja del carrito por la vigente', () => {
    const [p] = aplicarEnvioPropioVigente([paquete('1', { tarifa: 3000 })], { 1: { activo: true, tarifa: 4500 } })
    expect(p.envioPropio).toEqual({ tarifa: 4500 })
  })

  it('si el negocio lo apagó, vuelven los envíos de HotClick', () => {
    const [p] = aplicarEnvioPropioVigente([paquete('1', { tarifa: 3000 })], { 1: { activo: false, tarifa: 0 } })
    expect(p.envioPropio).toBeNull()
    expect(opcionesEnvioDestino(null, true, false, p.envioPropio).map((o) => o.value)).toContain('ENVIO_NORMAL_GAM')
  })

  it('si el negocio lo activó después de agregar al carrito, aparece', () => {
    const [p] = aplicarEnvioPropioVigente([paquete('1', null)], { 1: { activo: true, tarifa: 0 } })
    expect(p.envioPropio).toEqual({ tarifa: 0 })
  })

  it('sin respuesta del servidor deja lo del carrito', () => {
    const original = paquete('1', { tarifa: 3000 })
    expect(aplicarEnvioPropioVigente([original], {})[0]).toBe(original)
  })
})
