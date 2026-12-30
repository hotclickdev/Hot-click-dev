import { describe, expect, it } from 'vitest'
import { enlaceOnvoSeguro, vistaRegistroOnvo } from './registroOnvo'

describe('vistaRegistroOnvo', () => {
  it('sin cuenta o pendiente: pide completar el registro con botón', () => {
    for (const e of ['SIN_CUENTA', 'PENDIENTE_ONVO', 'PENDIENTE_ONBOARDING', undefined]) {
      const v = vistaRegistroOnvo(e)
      expect(v.accion).toBe(true)
      expect(v.titulo).toMatch(/Completá tu registro/)
    }
  })
  it('en revisión: sin botón, no hay nada que hacer', () => {
    const v = vistaRegistroOnvo('EN_APROBACION')
    expect(v.accion).toBe(false)
    expect(v.detalle).toMatch(/No tenés que hacer nada/)
  })
  it('activa: completo y sin botón', () => {
    const v = vistaRegistroOnvo('ACTIVA')
    expect(v.accion).toBe(false)
    expect(v.tono).toBe('exito')
  })
  it('suspendida o inactiva: aviso sin botón', () => {
    expect(vistaRegistroOnvo('SUSPENDIDA')).toMatchObject({ accion: false, tono: 'aviso' })
    expect(vistaRegistroOnvo('INACTIVA')).toMatchObject({ accion: false, tono: 'aviso' })
  })
})

describe('enlaceOnvoSeguro', () => {
  it('acepta https de ONVO y sus subdominios', () => {
    expect(enlaceOnvoSeguro('https://onvopay.com/setup/x')).toBe('https://onvopay.com/setup/x')
    expect(enlaceOnvoSeguro('https://app.onvopay.com/setup/x')).toBe('https://app.onvopay.com/setup/x')
  })
  it('rechaza otros dominios, http y basura', () => {
    expect(enlaceOnvoSeguro('https://onvopay.com.malo.com/x')).toBeNull()
    expect(enlaceOnvoSeguro('http://onvopay.com/x')).toBeNull()
    expect(enlaceOnvoSeguro('javascript:alert(1)')).toBeNull()
    expect(enlaceOnvoSeguro('')).toBeNull()
    expect(enlaceOnvoSeguro(null)).toBeNull()
  })
})
