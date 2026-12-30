import { describe, expect, it } from 'vitest'
import { ENVIO } from './paquetesCompra'
import {
  erroresDatos,
  erroresDireccion,
  numeroCompraVisible,
  textoDireccion,
  validarNombreCompleto,
} from './validacionCompra'

const t = (clave: string) => clave
const direccionVacia = { provincia: '', canton: '', senas: '' }

describe('erroresDatos', () => {
  it('marca los tres campos vacíos', () => {
    expect(erroresDatos({ correo: '', telefono: '', nombre: ' ' }, t)).toEqual({
      correo: 'checkout.guestEmailRequired',
      telefono: 'checkout.phoneRequired',
      nombre: 'compra.datos.nombreRequerido',
    })
  })

  it('no devuelve errores con datos válidos', () => {
    expect(erroresDatos({ correo: 'ana@correo.cr', telefono: '0000 0004', nombre: 'Ana Mora' }, t)).toEqual({})
  })
})

describe('validarNombreCompleto (QA F1-007)', () => {
  it('rechaza una sola letra o signos sueltos con el aviso de nombre completo', () => {
    expect(validarNombreCompleto('A', t, 'req')).toBe('checkout.f.nombreCorto')
    expect(validarNombreCompleto(' J. ', t, 'req')).toBe('checkout.f.nombreCorto')
    expect(validarNombreCompleto('   ', t, 'req')).toBe('req')
  })

  it('acepta nombres cortos reales, con tildes', () => {
    expect(validarNombreCompleto('Ana', t, 'req')).toBe('')
    expect(validarNombreCompleto('Íñigo Ruiz', t, 'req')).toBe('')
  })
})

describe('erroresDireccion', () => {
  it('no pide dirección si todos los paquetes se retiran en tienda', () => {
    const envios = { a: ENVIO.RETIRO, b: ENVIO.RETIRO }
    expect(erroresDireccion(direccionVacia, envios, t)).toEqual({})
  })

  it('pide provincia, cantón y señas si algún paquete va a domicilio', () => {
    const envios = { a: ENVIO.RETIRO, b: ENVIO.NORMAL_GAM }
    expect(erroresDireccion(direccionVacia, envios, t)).toEqual({
      provincia: 'compra.entrega.provinciaRequerida',
      canton: 'compra.entrega.cantonRequerido',
      senas: 'checkout.addressRequired',
    })
  })
})

describe('textoDireccion', () => {
  it('une señas, cantón y provincia sin huecos', () => {
    expect(textoDireccion({ provincia: 'Heredia', canton: '', senas: ' Casa verde ' })).toBe('Casa verde, Heredia')
  })
})

describe('numeroCompraVisible', () => {
  it('quita el sufijo del paquete solo cuando hay varios', () => {
    expect(numeroCompraVisible('HC-1234-1', 3)).toBe('HC-1234')
    expect(numeroCompraVisible('HC-1234-1', 1)).toBe('HC-1234-1')
    expect(numeroCompraVisible(undefined, 2)).toBe('')
  })
})
