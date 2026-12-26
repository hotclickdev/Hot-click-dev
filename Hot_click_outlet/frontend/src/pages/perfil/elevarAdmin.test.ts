import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { vi } from 'vitest'
import {
  cierreBloqueado, claveAgrupada, codigoCompleto, destinoTrasElevar, leerActivacion, leerSecretoTotp, leerSesionAdmin,
  pasoTrasIniciar, pideCodigoCorreo, pideVolverAlCodigoCorreo, soloCodigo,
} from './elevarAdmin'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
import AdministrarCuentaCard from './AdministrarCuentaCard'

/** Valores ficticios armados en el test (no son credenciales). */
const TOKEN_FICTICIO = ['token', 'admin', 'ficticio'].join('-')

describe('Entrar como administrador desde comprador (helpers)', () => {
  it('soloCodigo deja solo dígitos y a lo sumo 6', () => {
    expect(soloCodigo('12a3-45 6789')).toBe('123456')
    expect(soloCodigo('')).toBe('')
  })

  it('codigoCompleto exige exactamente 6 dígitos', () => {
    expect(codigoCompleto('123456')).toBe(true)
    expect(codigoCompleto('12345')).toBe(false)
    expect(codigoCompleto('12345a')).toBe(false)
  })

  it('pasoTrasIniciar: código de la app si ya hay TOTP, configurar si no, null si la respuesta es rara', () => {
    expect(pasoTrasIniciar({ requires2fa: true, method: 'TOTP' })).toBe('codigo')
    expect(pasoTrasIniciar({ requiereConfigurar: true })).toBe('correo')
    expect(pasoTrasIniciar({})).toBeNull()
    expect(pasoTrasIniciar(null)).toBeNull()
    expect(pasoTrasIniciar('x')).toBeNull()
  })

  it('leerSecretoTotp acepta solo una URI otpauth:// con clave', () => {
    expect(leerSecretoTotp({ secret: 'ABCD', qrUri: 'otpauth://totp/HotClick:a@b.test?secret=ABCD' }))
      .toEqual({ secret: 'ABCD', qrUri: 'otpauth://totp/HotClick:a@b.test?secret=ABCD' })
    expect(leerSecretoTotp({ secret: 'ABCD', qrUri: 'https://malo.test/qr' })).toBeNull()
    expect(leerSecretoTotp({ secret: 'ABCD' })).toBeNull()
    expect(leerSecretoTotp(undefined)).toBeNull()
  })

  it('leerActivacion extrae la sesión y los códigos de recuperación', () => {
    const r = leerActivacion({ auth: { accessToken: TOKEN_FICTICIO, rol: 'ADMIN' }, recoveryCodes: ['A-1', 'B-2', 7] })
    expect(r?.auth.accessToken).toBe(TOKEN_FICTICIO)
    expect(r?.recoveryCodes).toEqual(['A-1', 'B-2'])
    expect(leerActivacion({ recoveryCodes: ['A-1'] })).toBeNull()
    expect(leerActivacion({ auth: {} })).toBeNull()
  })

  it('pideCodigoCorreo solo con la marca explícita del servidor (apagado no la manda)', () => {
    expect(pideCodigoCorreo({ secret: 'ABCD', qrUri: 'otpauth://x', requiereCodigoCorreo: true })).toBe(true)
    expect(pideCodigoCorreo({ secret: 'ABCD', qrUri: 'otpauth://x' })).toBe(false)
    expect(pideCodigoCorreo(null)).toBe(false)
  })

  it('pideVolverAlCodigoCorreo solo con la marca explícita del servidor en el error', () => {
    // Forma real del servidor: ResponseDTO.error(mensaje, { requiereCodigoCorreo: true }).
    expect(pideVolverAlCodigoCorreo({ response: { data: { success: false, message: 'x', data: { requiereCodigoCorreo: true } } } })).toBe(true)
    expect(pideVolverAlCodigoCorreo({ response: { data: { requiereCodigoCorreo: true } } })).toBe(false)
    expect(pideVolverAlCodigoCorreo({ response: { data: { success: false, message: 'x', data: null } } })).toBe(false)
    expect(pideVolverAlCodigoCorreo({ response: { data: {} } })).toBe(false)
    expect(pideVolverAlCodigoCorreo(null)).toBe(false)
  })

  it('cierreBloqueado: solo con los códigos de recuperación en pantalla', () => {
    expect(cierreBloqueado('codigos')).toBe(true)
    expect(cierreBloqueado('codigosRecuperacion')).toBe(true)
    for (const paso of ['info', 'qr', 'disable', 'codigo', 'correo', 'recuperacion']) expect(cierreBloqueado(paso)).toBe(false)
  })

  it('leerSesionAdmin exige accessToken', () => {
    expect(leerSesionAdmin({ accessToken: TOKEN_FICTICIO, rol: 'ADMIN' })?.rol).toBe('ADMIN')
    expect(leerSesionAdmin({ rol: 'ADMIN' })).toBeNull()
    expect(leerSesionAdmin(null)).toBeNull()
  })

  it('destinoTrasElevar: un ADMIN va a un modo o al selector, nunca a una ruta inventada', () => {
    const destino = destinoTrasElevar({ accessToken: TOKEN_FICTICIO, rol: 'ADMIN', permisos: [] })
    expect(destino.startsWith('/')).toBe(true)
  })

  it('claveAgrupada separa en bloques de 4', () => {
    expect(claveAgrupada('ABCDEFGHIJ')).toBe('ABCD EFGH IJ')
    expect(claveAgrupada('ABCD EFGH')).toBe('ABCD EFGH')
  })
})

describe('AdministrarCuentaCard con onElevar', () => {
  it('cuenta ADMIN con onElevar muestra el texto y el botón de «Entrar como administrador»', () => {
    const html = renderToStaticMarkup(createElement(AdministrarCuentaCard, { cuenta: 'ADMIN', onAdministrar: () => {}, onElevar: () => {} }))
    expect(html).toContain('cuentaElevadaGoogle.elevarBoton')
    expect(html).toContain('cuentaElevadaGoogle.elevarTexto')
    expect(html).not.toContain('cuentaElevadaGoogle.boton')
  })

  it('cuenta NEGOCIO sigue pidiendo contraseña aunque llegue onElevar', () => {
    const html = renderToStaticMarkup(createElement(AdministrarCuentaCard, { cuenta: 'NEGOCIO', onAdministrar: () => {}, onElevar: () => {} }))
    expect(html).toContain('cuentaElevadaGoogle.boton')
    expect(html).not.toContain('elevarBoton')
  })
})
