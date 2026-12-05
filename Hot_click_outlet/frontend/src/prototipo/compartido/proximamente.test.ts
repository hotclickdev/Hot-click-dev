import { describe, expect, it } from 'vitest'
import { funcionesProximamente } from './proximamente'

describe('funcionesProximamente', () => {
  it('Emprendedor no muestra ninguna', () => {
    expect(funcionesProximamente('emprendedor')).toEqual([])
  })
  it('PyME: órdenes de compra e IA, sin CRM', () => {
    expect(funcionesProximamente('pyme')).toEqual(['ordenesCompra', 'ia'])
  })
  it('Negocio Plus: las tres', () => {
    expect(funcionesProximamente('negocioPlus')).toEqual(['ordenesCompra', 'ia', 'crm'])
  })
})
