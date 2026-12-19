import { describe, expect, it } from 'vitest'
import {
  FORM_FISCAL_INICIAL,
  bodyInscripcion,
  debeMostrarCertificadoFirma,
  errorRegistroFiscal,
  formDesdeFiscal,
} from './registroFiscalNegocioHelpers'

const completo = {
  ...FORM_FISCAL_INICIAL,
  puedeFacturar: true,
  cedula: '1-2345-6789'.replace(/\D/g, ''),
  nombre: 'Negocio de prueba',
  actividad: 'Venta de artículos',
  correo: 'facturas@ejemplo.com',
  acepta: true,
}

describe('registro fiscal del negocio', () => {
  it('sin la casilla no exige nada (se declara NO_INSCRITO)', () => {
    expect(errorRegistroFiscal(FORM_FISCAL_INICIAL)).toBeNull()
  })
  it('acepta un formulario completo y arma el cuerpo de «Ya me inscribí»', () => {
    expect(errorRegistroFiscal(completo)).toBeNull()
    expect(bodyInscripcion(completo)).toEqual({
      situacion: 'INSCRITO',
      cedula: '123456789',
      nombre: 'Negocio de prueba',
      actividad: 'Venta de artículos',
      correo: 'facturas@ejemplo.com',
      aceptaDeclaracion: true,
    })
  })
  it('exige que el tipo de cédula coincida con el número', () => {
    expect(errorRegistroFiscal({ ...completo, tipoCedula: 'JURIDICA' })).toContain('jurídica')
    expect(errorRegistroFiscal({ ...completo, tipoCedula: 'JURIDICA', cedula: '3101123456' })).toBeNull()
    expect(errorRegistroFiscal({ ...completo, cedula: '3101123456' })).toContain('física')
  })
  it('exige nombre, actividad, correo y declaración', () => {
    expect(errorRegistroFiscal({ ...completo, nombre: '' })).toContain('razón social')
    expect(errorRegistroFiscal({ ...completo, actividad: '' })).toContain('actividad')
    expect(errorRegistroFiscal({ ...completo, correo: 'x' })).toContain('correo')
    expect(errorRegistroFiscal({ ...completo, acepta: false })).toContain('declaración')
  })
  it('precarga desde GET /empresa/fiscal sin sobre o con sobre', () => {
    const r = formDesdeFiscal({ data: { situacionFiscal: 'REGIMEN_SIMPLIFICADO', cedulaFiscal: '3101123456', nombreFiscal: 'X S.A.' } })
    expect(r.situacion).toBe('REGIMEN_SIMPLIFICADO')
    expect(r.form.puedeFacturar).toBe(true)
    expect(r.form.tipoCedula).toBe('JURIDICA')
    expect(r.form.acepta).toBe(false)
    expect(formDesdeFiscal({}).situacion).toBeNull()
  })
})

describe('debeMostrarCertificadoFirma', () => {
  it('muestra a quien factura con régimen tradicional (inscrito)', () => {
    expect(debeMostrarCertificadoFirma({ puedeFacturar: true, regimen: 'INSCRITO' })).toBe(true)
  })
  it('oculta en Régimen Simplificado', () => {
    expect(debeMostrarCertificadoFirma({ puedeFacturar: true, regimen: 'REGIMEN_SIMPLIFICADO' })).toBe(false)
  })
  it('oculta si no puede facturar', () => {
    expect(debeMostrarCertificadoFirma({ puedeFacturar: false, regimen: 'INSCRITO' })).toBe(false)
  })
  it('sin régimen definido no oculta', () => {
    expect(debeMostrarCertificadoFirma({ puedeFacturar: true })).toBe(true)
    expect(debeMostrarCertificadoFirma({ puedeFacturar: true, regimen: null })).toBe(true)
  })
})
