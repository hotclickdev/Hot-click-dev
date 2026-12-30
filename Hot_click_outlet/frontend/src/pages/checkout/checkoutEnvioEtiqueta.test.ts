import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import { formatPrice } from '@/utils/format'
import {
  SHIPPING_COSTS,
  destinoPendiente,
  metodosEnvioSegunDestino,
  opcionesEnvio,
  opcionesEnvioDestino,
  textoEnvioTotal,
} from './checkoutHelpers'
import { envioPorNegocio, type CheckoutFormState } from './useCheckoutForm'
import { PAGO_SINPE, PAGO_TARJETA, muestraMasUsado } from './pagoPrincipal'
import { MetodosPago } from './PasoPago'

const t = (clave: string) => i18n.t(clave)

describe('H-89: el envío sin dirección no muestra dos montos distintos', () => {
  it('cada opción de envío normal muestra el mismo monto que suma el total', () => {
    const precio = (valor: string) => opcionesEnvio(null).find((o) => o.value === valor)?.precio
    expect(precio('ENVIO_NORMAL_GAM')).toBe(SHIPPING_COSTS.ENVIO_NORMAL_GAM)
    expect(precio('ENVIO_NORMAL_FUERA_GAM')).toBe(SHIPPING_COSTS.ENVIO_NORMAL_FUERA_GAM)
    expect(precio('ENVIO_RAPIDO')).toBe(SHIPPING_COSTS.ENVIO_RAPIDO)
  })

  it('sin provincia y cantón el destino está pendiente', () => {
    expect(destinoPendiente('', '')).toBe(true)
    expect(destinoPendiente('San José', '')).toBe(true)
    expect(destinoPendiente('San José', 'Escazú')).toBe(false)
  })

  it('sin dirección, la opción marcada y el total usan la misma tarifa (la del GAM, como el carrito)', () => {
    const paquetes = [{ bodegaId: 'b1', items: [{ empresaId: 1 }] }]
    const metodos = metodosEnvioSegunDestino({ b1: 'ENVIO_NORMAL_GAM' }, false, true)
    const opcion = opcionesEnvioDestino(null, false, true).find((o) => o.value === metodos.b1)
    expect(opcion).toBeDefined()
    expect(envioPorNegocio(paquetes, metodos)).toBe(opcion?.precio)
  })

  it('con dirección fuera del GAM se cobra y se muestra la tarifa de fuera del GAM', () => {
    const metodos = metodosEnvioSegunDestino({ b1: 'ENVIO_NORMAL_GAM' }, false, false)
    expect(metodos.b1).toBe('ENVIO_NORMAL_FUERA_GAM')
    expect(opcionesEnvioDestino(null, false, false).map((o) => o.value)).toContain('ENVIO_NORMAL_FUERA_GAM')
  })

  it('la fila «Envío total» dice «Se calcula con tu dirección» mientras falta la dirección', () => {
    const base = { necesitaDireccion: true, destinoPendiente: true, envioVaria: false, costoEnvio: 4000 }
    expect(textoEnvioTotal(base, t)).toBe(i18n.t('checkout.f.envioSeCalcula'))
    expect(i18n.t('checkout.f.envioSeCalcula')).not.toBe('checkout.f.envioSeCalcula')
    expect(textoEnvioTotal({ ...base, destinoPendiente: false }, t)).toBe(formatPrice(4000))
    expect(textoEnvioTotal({ ...base, necesitaDireccion: false, destinoPendiente: true, costoEnvio: 0 }, t)).toBe(formatPrice(0))
  })
})

describe('H-90: «Más usado» solo en SINPE Móvil', () => {
  it('regla: SINPE disponible sí; Tarjeta nunca; sin otra opción, ninguna', () => {
    expect(muestraMasUsado(PAGO_SINPE, false, 2)).toBe(true)
    expect(muestraMasUsado(PAGO_TARJETA, false, 2)).toBe(false)
    expect(muestraMasUsado(PAGO_SINPE, true, 2)).toBe(false)
    expect(muestraMasUsado(PAGO_SINPE, false, 1)).toBe(false)
  })

  it('el paso 3 en el celular muestra la etiqueta una sola vez', () => {
    const form = {
      metodoEnvioPorPaquete: {},
      metodoPago: PAGO_TARJETA,
      setMetodoPago: () => {},
      sinpeManualHabilitado: true,
      tarjetaOnvoHabilitada: true,
      configEstado: 'lista',
      sinpeDestino: '',
    } as unknown as CheckoutFormState
    const html = renderToStaticMarkup(createElement(MetodosPago, { form, token: null, total: 1000, escritorio: false }))
    const etiqueta = i18n.t('checkout.f.masUsado')
    expect(html.split(etiqueta).length - 1).toBe(1)
  })
})
