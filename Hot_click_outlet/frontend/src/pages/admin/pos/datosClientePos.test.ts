import { describe, expect, it } from 'vitest'
import {
  COMPROBANTE_POS_VACIO,
  clienteNuevoDesdeDatos,
  comprobanteListoPos,
  consultableEnHacienda,
  formatearIdentificacionPos,
  identificacionValidaPos,
  normalizarIdentificacionPos,
  receptorFacturaPos,
  validarComprobantePos,
  type DatosComprobantePos,
} from './datosClientePos'
import es from '@/i18n/locales/es.json'

// Todos los números son ficticios (no son personas ni empresas reales).
const factura = (p: Partial<DatosComprobantePos> = {}): DatosComprobantePos => ({
  ...COMPROBANTE_POS_VACIO,
  modo: 'factura',
  tipoId: 'fisica',
  numeroId: '111111111',
  razonSocial: 'Cliente de Prueba',
  correoFactura: 'prueba@example.com',
  confirmado: true,
  ...p,
})

describe('identificación por tipo', () => {
  it('cédula física: 9 dígitos y no empieza en 0', () => {
    expect(identificacionValidaPos('fisica', '111111111')).toBe(true)
    expect(identificacionValidaPos('fisica', '1-1111-1111')).toBe(true)
    expect(identificacionValidaPos('fisica', '1-1111-11111')).toBe(false) // 10 dígitos
    expect(identificacionValidaPos('fisica', '011111111')).toBe(false)
    expect(identificacionValidaPos('fisica', '12345')).toBe(false)
  })
  it('cédula jurídica y NITE: 10 dígitos', () => {
    expect(identificacionValidaPos('juridica', '3-101-111111')).toBe(true)
    expect(identificacionValidaPos('nite', '1111111111')).toBe(true)
    expect(identificacionValidaPos('juridica', '311111111')).toBe(false)
  })
  it('DIMEX: 11 o 12 dígitos', () => {
    expect(identificacionValidaPos('dimex', '11111111111')).toBe(true)
    expect(identificacionValidaPos('dimex', '111111111111')).toBe(true)
    expect(identificacionValidaPos('dimex', '1111111111')).toBe(false)
  })
  it('extranjero: alfanumérico de 4 a 20; se pasa a mayúsculas', () => {
    expect(normalizarIdentificacionPos('extranjero', 'ab-123 456')).toBe('AB123456')
    expect(identificacionValidaPos('extranjero', 'ab-123 456')).toBe(true)
    expect(identificacionValidaPos('extranjero', 'a1')).toBe(false)
  })
  it('solo los números se consultan en Hacienda', () => {
    expect(consultableEnHacienda('fisica', '111111111')).toBe(true)
    expect(consultableEnHacienda('fisica', '1111')).toBe(false)
    expect(consultableEnHacienda('extranjero', 'AB123456')).toBe(false)
  })
  it('formatea con guiones solo para mostrar', () => {
    expect(formatearIdentificacionPos('fisica', '111111111')).toBe('1-1111-1111')
    expect(formatearIdentificacionPos('juridica', '3101111111')).toBe('3-101-111111')
  })
})

describe('modo sin datos y con datos', () => {
  it('consumidor final: nunca hay errores y se puede cobrar', () => {
    expect(validarComprobantePos(COMPROBANTE_POS_VACIO)).toEqual({})
    expect(comprobanteListoPos(COMPROBANTE_POS_VACIO)).toBe(true)
    expect(clienteNuevoDesdeDatos(COMPROBANTE_POS_VACIO)).toBeNull()
  })
  it('con datos: todo es opcional, pero teléfono o correo piden nombre y deben ser válidos', () => {
    const base = { ...COMPROBANTE_POS_VACIO, modo: 'datos' as const }
    expect(comprobanteListoPos(base)).toBe(true)
    expect(validarComprobantePos({ ...base, telefono: '88888888' }).nombre).toBe('nombreConContacto')
    expect(validarComprobantePos({ ...base, nombre: 'Ana', correo: 'ana@' }).correo).toBe('correoFormato')
    expect(validarComprobantePos({ ...base, nombre: 'Ana', telefono: '12' }).telefono).toBe('telefonoFormato')
    expect(clienteNuevoDesdeDatos({ ...base, nombre: ' Ana ', telefono: '8888 8888' })).toEqual({ nombre: 'Ana', telefono: '8888 8888' })
  })
})

describe('factura electrónica: solo lo obligatorio', () => {
  it('con todo correcto y confirmado queda lista y arma el receptor sin datos de más', () => {
    const d = factura({ numeroId: '1-1111-1111', correoFactura: ' prueba@example.com ' })
    expect(comprobanteListoPos(d)).toBe(true)
    expect(receptorFacturaPos(d)).toEqual({
      tipoIdentificacion: 'fisica', identificacion: '111111111', nombre: 'Cliente de Prueba', correo: 'prueba@example.com',
    })
  })
  it('faltan obligatorios: uno por uno', () => {
    expect(validarComprobantePos(factura({ numeroId: '' })).numeroId).toBe('idRequerido')
    expect(validarComprobantePos(factura({ numeroId: '123' })).numeroId).toBe('idFormato')
    expect(validarComprobantePos(factura({ razonSocial: '  ' })).razonSocial).toBe('nombreRequerido')
    expect(validarComprobantePos(factura({ correoFactura: '' })).correoFactura).toBe('correoRequerido')
    expect(validarComprobantePos(factura({ correoFactura: 'sin-arroba' })).correoFactura).toBe('correoFormato')
  })
  it('sin confirmar el resumen no se puede cobrar ni se arma el receptor', () => {
    const d = factura({ confirmado: false })
    expect(validarComprobantePos(d)).toEqual({ confirmado: 'confirmarResumen' })
    expect(comprobanteListoPos(d)).toBe(false)
    expect(receptorFacturaPos(d)).toBeNull()
  })
  it('el tipo cambia el formato exigido', () => {
    expect(validarComprobantePos(factura({ tipoId: 'juridica' })).numeroId).toBe('idFormato')
    expect(comprobanteListoPos(factura({ tipoId: 'juridica', numeroId: '3101111111' }))).toBe(true)
  })
})

describe('textos de la caja en los tres idiomas', () => {
  it('cada error de validación tiene texto en español', () => {
    const claves = ['idRequerido', 'idFormato', 'nombreRequerido', 'correoRequerido', 'correoFormato', 'telefonoFormato', 'nombreConContacto', 'confirmarResumen']
    for (const c of claves) expect(es.pos.comprobante.errores).toHaveProperty(c)
  })
})
