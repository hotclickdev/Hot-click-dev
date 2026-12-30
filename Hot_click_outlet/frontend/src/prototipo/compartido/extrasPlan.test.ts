import { describe, expect, it } from 'vitest'
import { PLAN_EMPRENDEDOR, PLAN_NEGOCIO_PLUS, PLAN_PYME, extrasPlan } from './plan'

describe('extrasPlan (H-76: Negocio Plus con Equipo y Sucursales)', () => {
  it('Negocio Plus muestra Equipo y Sucursales', () => {
    expect(extrasPlan(PLAN_NEGOCIO_PLUS).map((e) => e.to)).toEqual(['equipo', 'sucursales'])
  })

  it('PyME solo Equipo; Emprendedor nada', () => {
    expect(extrasPlan(PLAN_PYME).map((e) => e.to)).toEqual(['equipo'])
    expect(extrasPlan(PLAN_EMPRENDEDOR)).toEqual([])
  })
})
