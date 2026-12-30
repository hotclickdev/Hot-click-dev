import { readFileSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { SHIPPING_COSTS } from '@/pages/checkout/checkoutHelpers'
import {
  opcionesEntregaEncargo,
  paqueteDelEncargo,
  payloadCheckoutEncargo,
  totalEncargo,
} from './encargoEnvio'

const PRECIO = 25000

const CON_RETIRO = {
  id: 9,
  bodegaId: 3,
  bodegaPermiteRetiro: true,
  bodegaNombre: 'Taller Luna',
  bodegaDireccion: 'Barrio Escalante',
  empresaId: 7,
  empresaNombre: 'Taller Luna',
}
const SIN_RETIRO = { ...CON_RETIRO, bodegaPermiteRetiro: false }

const DOMICILIO = {
  metodoEnvio: 'ENVIO_NORMAL_GAM',
  direccion: 'Casa verde, Carmen, San José, San José',
  provincia: 'San José',
  canton: 'San José',
  encomienda: '',
}

describe('H-80: pago de un encargo cotizado con envío y dirección', () => {
  it('negocio con envío: manda el método elegido y la dirección, y el total suma el envío', () => {
    const payload = payloadCheckoutEncargo(DOMICILIO)
    expect(payload).toMatchObject({
      metodoEnvio: 'ENVIO_NORMAL_GAM',
      provider: 'ONVO',
      direccionEntrega: DOMICILIO.direccion,
      provincia: 'San José',
      canton: 'San José',
    })
    expect(totalEncargo(PRECIO, 'ENVIO_NORMAL_GAM')).toBe(PRECIO + SHIPPING_COSTS.ENVIO_NORMAL_GAM)
  })

  it('el envío elegido fuera del GAM o rápido también se manda tal cual y se suma', () => {
    expect(payloadCheckoutEncargo({ ...DOMICILIO, metodoEnvio: 'ENVIO_RAPIDO' }).metodoEnvio).toBe('ENVIO_RAPIDO')
    expect(totalEncargo(PRECIO, 'ENVIO_NORMAL_FUERA_GAM')).toBe(PRECIO + SHIPPING_COSTS.ENVIO_NORMAL_FUERA_GAM)
  })

  it('la encomienda elegida viaja en las notas del pedido', () => {
    const payload = payloadCheckoutEncargo({ ...DOMICILIO, metodoEnvio: 'ENCOMIENDA_PROPIA', encomienda: 'Correos de CR' })
    expect(payload.metodoEnvio).toBe('ENCOMIENDA_PROPIA')
    expect(payload.notas).toContain('Correos de CR')
  })

  it('retiro: manda RETIRO_EN_TIENDA sin dirección y el total es solo el producto', () => {
    const payload = payloadCheckoutEncargo({ ...DOMICILIO, metodoEnvio: 'RETIRO_EN_TIENDA' })
    expect(payload.metodoEnvio).toBe('RETIRO_EN_TIENDA')
    expect(payload).not.toHaveProperty('direccionEntrega')
    expect(payload).not.toHaveProperty('provincia')
    expect(totalEncargo(PRECIO, 'RETIRO_EN_TIENDA')).toBe(PRECIO)
  })

  it('negocio sin retiro habilitado: no ofrece retiro, ofrece envío', () => {
    const metodos = opcionesEntregaEncargo(paqueteDelEncargo(PRECIO, SIN_RETIRO), true, false).map((o) => o.value)
    expect(metodos).not.toContain('RETIRO_EN_TIENDA')
    expect(metodos).toContain('ENVIO_NORMAL_GAM')
  })

  it('negocio con retiro habilitado: ofrece envío y también retiro', () => {
    const metodos = opcionesEntregaEncargo(paqueteDelEncargo(PRECIO, CON_RETIRO), true, false).map((o) => o.value)
    expect(metodos).toContain('ENVIO_NORMAL_GAM')
    expect(metodos).toContain('RETIRO_EN_TIENDA')
  })

  it('sin datos del producto (falló la carga): solo envío, nunca un retiro que el negocio quizá no da', () => {
    const metodos = opcionesEntregaEncargo(paqueteDelEncargo(PRECIO, null), true, false).map((o) => o.value)
    expect(metodos).not.toContain('RETIRO_EN_TIENDA')
    expect(metodos.length).toBeGreaterThan(0)
  })

  it('la pantalla del encargo ya no fija RETIRO_EN_TIENDA al pagar', () => {
    const dir = path.dirname(fileURLToPath(import.meta.url))
    const fuente = readFileSync(path.resolve(dir, '../EncargoPublicPage.tsx'), 'utf8')
    expect(fuente).not.toMatch(/metodoEnvio:\s*'RETIRO_EN_TIENDA'/)
    expect(fuente).toContain('payloadCheckoutEncargo(')
  })
})
