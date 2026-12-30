import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import type { PaqueteCarrito } from '@/pages/carrito/cartHelpers'
import type { CheckoutFormState } from './useCheckoutForm'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'es' } }) }))
vi.mock('@/utils/useDivisionTerritorial', () => ({
  useDivisionTerritorial: () => ({ listo: false, error: false, provincias: [], cantonesDe: () => [], distritosDe: () => [] }),
}))

import ResumenCarrito from '@/pages/carrito/ResumenCarrito'
import { ResumenPagoMovil } from './PasoPago'
import PasoEntrega from './PasoEntrega'

const paquetes = [{
  clave: '1', negocio: 'Tienda', subtotal: 12000, envio: 0,
  items: [
    { id: 1, nombre: 'Mouse', precio: 5000, cantidad: 2, tallaSeleccionada: 'M' },
    { id: 9, nombre: 'Cable previo', precio: 2000, cantidad: 1 },
  ],
}] as unknown as PaqueteCarrito[]
const montos = { paquetes, unidades: 3, subtotal: 12000, envio: 0, envioVaria: false }

describe('resumen del pago: nombra los productos solo con compra rápida (H-5)', () => {
  it('móvil', () => {
    const con = renderToStaticMarkup(createElement(ResumenPagoMovil, { ...montos, conProductos: true }))
    expect(con).toContain('2 × Mouse · M')
    expect(con).toContain('1 × Cable previo')
    expect(renderToStaticMarkup(createElement(ResumenPagoMovil, montos))).not.toContain('Cable previo')
  })

  it('escritorio', () => {
    const base = { ...montos, total: 12000, escritorio: true, onContinuar: () => {} }
    expect(renderToStaticMarkup(createElement(ResumenCarrito, { ...base, conProductos: true }))).toContain('1 × Cable previo')
    expect(renderToStaticMarkup(createElement(ResumenCarrito, base))).not.toContain('Cable previo')
  })
})

describe('entrega: provincia y cantón vacíos quedan marcados con aria-invalid (H-2)', () => {
  afterEach(() => vi.unstubAllEnvs())

  function invalidos(bandera: string, provincia: string): number {
    vi.stubEnv('VITE_FF_COMPRA_RAPIDA', bandera)
    const form = {
      paquetes: [], metodoEnvioPorPaquete: {}, encomiendaPorPaquete: {}, necesitaDireccion: true, costoEnvio: 0, envioVaria: false,
      direccion: 'Casa 12', direccionDirty: true, direccionError: '', provincia, canton: '', distrito: '',
    } as unknown as CheckoutFormState
    const html = renderToStaticMarkup(createElement(PasoEntrega, { form, escritorio: false, onElegirEnvio: () => {} }))
    return html.match(/<select[^>]*aria-invalid="true"/g)?.length ?? 0
  }

  it('encendida: marca la provincia y, ya elegida, el cantón', () => {
    expect(invalidos('true', '')).toBe(1)
    expect(invalidos('true', 'San José')).toBe(1)
  })

  it('apagada: el marcado no cambia', () => {
    expect(invalidos('false', '')).toBe(0)
    expect(invalidos('false', 'San José')).toBe(0)
  })
})
