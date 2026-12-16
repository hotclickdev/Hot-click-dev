import { describe, expect, it } from 'vitest'
import {
  METODO_ENVIO_PROPIO,
  costoEnvioPaquete,
  metodoPorDefecto,
  opcionesEnvio,
  opcionesEnvioDestino,
  paquetesDesdeItems,
} from './checkoutHelpers'
import type { ItemCheckout } from './checkoutHelpers'
import { envioPorNegocio } from './useCheckoutForm'

const itemPropio: ItemCheckout = {
  id: 1, cantidad: 1, precio: 10000, bodegaId: 'A', bodegaNombre: 'Tienda A', empresaId: 5,
  bodegaEnvioPropio: true, bodegaEnvioPropioTarifa: 3500,
}
const itemNormal: ItemCheckout = { id: 2, cantidad: 1, precio: 10000, bodegaId: 'B', bodegaNombre: 'Tienda B', empresaId: 6 }

describe('envío propio del negocio en el checkout', () => {
  it('el paquete de una bodega con envío propio lleva su tarifa; el otro no', () => {
    const [a, b] = paquetesDesdeItems([itemPropio, itemNormal])
    expect(a.envioPropio).toEqual({ tarifa: 3500 })
    expect(b.envioPropio).toBeNull()
  })

  it('con envío propio la opción es «Envío del negocio» con la tarifa (sin envíos de HotClick)', () => {
    const opciones = opcionesEnvioDestino(null, true, false, { tarifa: 3500 })
    expect(opciones.map((o) => o.value)).toEqual([METODO_ENVIO_PROPIO])
    expect(opciones[0]).toMatchObject({ precio: 3500, needsAddress: true })
  })

  it('tarifa 0 es gratis; el retiro se mantiene si la bodega lo permite', () => {
    const retiro = { id: 'A', nombre: 'Tienda A' }
    const opciones = opcionesEnvio(retiro, { tarifa: 0 })
    expect(opciones.map((o) => o.value)).toEqual([METODO_ENVIO_PROPIO, 'RETIRO_EN_TIENDA'])
    expect(opciones[0].precio).toBe(0)
  })

  it('sin envío propio las opciones no cambian', () => {
    expect(opcionesEnvioDestino(null, true, false).map((o) => o.value)).toEqual(['ENVIO_NORMAL_GAM', 'ENVIO_RAPIDO', 'ENCOMIENDA_PROPIA'])
  })

  it('el método inicial y el costo salen del negocio', () => {
    expect(metodoPorDefecto({ envioPropio: { tarifa: 1 } })).toBe(METODO_ENVIO_PROPIO)
    expect(metodoPorDefecto({})).toBe('ENVIO_NORMAL_GAM')
    expect(costoEnvioPaquete({ envioPropio: { tarifa: 3500 } }, METODO_ENVIO_PROPIO)).toBe(3500)
    expect(costoEnvioPaquete({}, 'ENVIO_NORMAL_GAM')).toBe(4000)
  })

  it('el total suma el envío propio aparte del de HotClick (un envío por negocio)', () => {
    const paquetes = paquetesDesdeItems([itemPropio, itemNormal])
    const metodos = { A: METODO_ENVIO_PROPIO, B: 'ENVIO_NORMAL_GAM' }
    expect(envioPorNegocio(paquetes, metodos)).toBe(3500 + 4000)
  })
})
