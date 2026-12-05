import { describe, expect, it } from 'vitest'
import { digitosTelefonoCR, formatTelefonoCR, insertarEnTelefonoCR } from './telefono'

describe('formatTelefonoCR (R2: 0000-0002)', () => {
  it('formatea con y sin prefijo del país', () => {
    expect(formatTelefonoCR('00000002')).toBe('0000-0002')
    expect(formatTelefonoCR('+50600000002')).toBe('0000-0002')
    expect(formatTelefonoCR('+506 0000-0000')).toBe('0000-0000')
    expect(formatTelefonoCR('0000 0002')).toBe('0000-0002')
  })

  it('mientras se escribe pone el guion después del cuarto dígito', () => {
    expect(formatTelefonoCR('8888')).toBe('8888')
    expect(formatTelefonoCR('00000')).toBe('0000-0')
    expect(formatTelefonoCR('')).toBe('')
    expect(formatTelefonoCR(null)).toBe('')
  })

  it('un número extranjero se deja como vino', () => {
    expect(formatTelefonoCR('+1 305 555 0100')).toBe('+1 305 555 0100')
  })

  it('digitosTelefonoCR quita prefijo y separadores', () => {
    expect(digitosTelefonoCR('+506 0000-0002 extra99')).toBe('00000002')
    expect(digitosTelefonoCR('0000-0002')).toBe('00000002')
  })
})

describe('pegadoTelefonoCR (Pyme +506)', () => {
  it('normaliza el pegado con o sin prefijo', async () => {
    const { pegadoTelefonoCR } = await import('./telefono')
    expect(pegadoTelefonoCR('+506 0000-0002')).toBe('+50600000002')
    expect(pegadoTelefonoCR('0000 0002')).toBe('+50600000002')
    expect(pegadoTelefonoCR('+1 305 555 1234')).toBeNull()
  })
})

describe('insertarEnTelefonoCR (QA P2-14: no perder el primer dígito con +506 fijo)', () => {
  it('seleccionar todo y escribir un dígito conserva el dígito', () => {
    expect(insertarEnTelefonoCR('+506 2222-2222', 0, 14, '3')).toBe('+5063')
  })

  it('llenar de golpe con 8 dígitos da +506 y los 8 dígitos', () => {
    expect(insertarEnTelefonoCR('+506 ', 5, 5, '22221111')).toBe('+50622221111')
    expect(insertarEnTelefonoCR('+506 ', 0, 5, '22222222')).toBe('+50622222222')
  })

  it('un número con +506 y separadores reemplaza lo que había', () => {
    expect(insertarEnTelefonoCR('+506 ', 5, 5, '+506 2221-1111')).toBe('+50622211111')
    expect(insertarEnTelefonoCR('+506 2221-1111', 0, 14, '506 2221 1111')).toBe('+50622211111')
  })

  it('no pasa de 8 dígitos locales', () => {
    expect(insertarEnTelefonoCR('+506 2222-2222', 14, 14, '9')).toBe('+50622222222')
  })

  it('conserva lo que queda fuera de la selección', () => {
    expect(insertarEnTelefonoCR('+506 2222-2222', 5, 7, '99')).toBe('+50699222222')
  })

  it('no aplica si no es Costa Rica o no trae dígitos', () => {
    expect(insertarEnTelefonoCR('+1 305', 0, 6, '5')).toBeNull()
    expect(insertarEnTelefonoCR('+506 ', 5, 5, 'abc')).toBeNull()
    expect(insertarEnTelefonoCR('+506 ', 5, 5, null)).toBeNull()
  })
})
