import { describe, expect, it } from 'vitest'
import { esDuenoNegocio } from './rolEquipo'

describe('esDuenoNegocio (H-77: solo el dueño pide plan-pendiente)', () => {
  it('PROPIETARIO y dueños viejos sin rolEquipo son dueños', () => {
    expect(esDuenoNegocio('PROPIETARIO')).toBe(true)
    expect(esDuenoNegocio(null)).toBe(true)
    expect(esDuenoNegocio(undefined)).toBe(true)
  })

  it('los miembros del equipo no son dueños', () => {
    for (const rol of ['EDITOR', 'ADMIN', 'LECTOR', 'CAJERO']) {
      expect(esDuenoNegocio(rol)).toBe(false)
    }
  })
})
