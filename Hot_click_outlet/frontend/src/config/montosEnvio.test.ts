import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { aplicarMontosEnvio, cargarMontosEnvio, cotizarZonaEnvio } from './montosEnvio'
import { SHIPPING_COSTS } from '@/pages/checkout/checkoutHelpers'
import { COSTO_ENVIO, ENVIO } from '@/pages/checkout/paquetesCompra'
import { envioPorNegocio } from '@/pages/checkout/useCheckoutForm'

describe('montos de envío configurables (A-2)', () => {
  it('aplica los montos del ADMIN a las dos tablas del checkout', () => {
    aplicarMontosEnvio({ montoGamCrc: 3500, montoFueraGamCrc: 7000, montoRapidoCrc: 6500 })
    expect(SHIPPING_COSTS.ENVIO_NORMAL_FUERA_GAM).toBe(7000)
    expect(COSTO_ENVIO[ENVIO.NORMAL_GAM]).toBe(3500)
    expect(COSTO_ENVIO[ENVIO.RAPIDO]).toBe(6500)
    aplicarMontosEnvio({ montoGamCrc: 4000, montoFueraGamCrc: 5500, montoRapidoCrc: 5000 })
  })
  it('un envío por negocio aunque tenga dos bodegas (MED-3 b)', () => {
    const paquetes = [
      { bodegaId: '1', items: [{ empresaId: 7 }] },
      { bodegaId: '2', items: [{ empresaId: 7 }] },
      { bodegaId: '3', items: [{ empresaId: 9 }] },
    ]
    const metodos = { 1: 'ENVIO_NORMAL_GAM', 2: 'ENVIO_RAPIDO', 3: 'ENVIO_NORMAL_GAM' }
    expect(envioPorNegocio(paquetes, metodos)).toBe(5000 + 4000)
  })
})

/**
 * El checkout público mostraba los montos de respaldo (₡4.000 / ₡5.500 / ₡5.000) en vez de los del ADMIN,
 * y la zona del envío nunca venía del servidor: `montosEnvio.ts` leía `data.data`, pero el interceptor real
 * de `services/api.ts` ya deja `response.data` = contenido de `ResponseDTO.success(...)`. Mismo patrón que H-23 / C-20.
 * Estas pruebas pasan por ese interceptor con el cuerpo como lo arma `AdminConfigEnvioController`.
 */
const servidor = (datos: unknown): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: 'Envío', data: datos, timestamp: '2026-12-12T11:05:00' },
  headers: {},
  config,
})

describe('checkout: montos de envío del ADMIN con la respuesta real', () => {
  afterEach(() => {
    delete api.defaults.adapter
    aplicarMontosEnvio({ montoGamCrc: 4000, montoFueraGamCrc: 5500, montoRapidoCrc: 5000 })
  })

  it('aplica los montos de /public/envio/montos (no los de respaldo)', async () => {
    api.defaults.adapter = servidor({ montoGamCrc: 3500, montoFueraGamCrc: 6000, montoRapidoCrc: 7000 })
    await cargarMontosEnvio()
    expect(SHIPPING_COSTS.ENVIO_NORMAL_GAM).toBe(3500)
    expect(SHIPPING_COSTS.ENVIO_NORMAL_FUERA_GAM).toBe(6000)
    expect(SHIPPING_COSTS.ENVIO_RAPIDO).toBe(7000)
    expect(COSTO_ENVIO[ENVIO.NORMAL_GAM]).toBe(3500)
    expect(COSTO_ENVIO[ENVIO.NORMAL_FUERA_GAM]).toBe(6000)
    expect(COSTO_ENVIO[ENVIO.RAPIDO]).toBe(7000)
  })

  it('la zona de /public/envio/cotizar llega al checkout', async () => {
    api.defaults.adapter = servidor({ zona: 'GAM', metodoEnvio: 'ENVIO_NORMAL_GAM', montoCrc: 3500 })
    await expect(cotizarZonaEnvio('San José', 'Escazú')).resolves.toBe('GAM')
  })
})
