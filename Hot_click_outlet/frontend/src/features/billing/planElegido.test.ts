import { describe, expect, it } from 'vitest'
import { nombrePlanPagoElegido, textoPlanElegido } from './planElegido'

describe('plan elegido al registrarse', () => {
  it('nombra solo los planes de pago', () => {
    expect(nombrePlanPagoElegido('PYME')).toBe('PyME')
    expect(nombrePlanPagoElegido('NEGOCIO_PLUS')).toBe('Negocio Plus')
    expect(nombrePlanPagoElegido('EMPRENDEDOR')).toBeNull()
    expect(nombrePlanPagoElegido(null)).toBeNull()
  })

  it('negocio pendiente de aprobación: el plan se activa al aprobar y pagar', () => {
    expect(textoPlanElegido('PYME', 'PENDIENTE_APROBACION'))
      .toBe('Plan elegido: PyME — se activa cuando aprobemos tu negocio y completes el pago.')
  })

  it('negocio ya aprobado: el plan se activa al pagar', () => {
    expect(textoPlanElegido('NEGOCIO_PLUS', 'ACTIVO'))
      .toBe('Plan elegido: Negocio Plus — se activa cuando completes el pago.')
  })

  it('sin plan de pago elegido no hay aviso', () => {
    expect(textoPlanElegido('EMPRENDEDOR', 'PENDIENTE_APROBACION')).toBeNull()
    expect(textoPlanElegido(undefined, 'ACTIVO')).toBeNull()
  })
})

describe('registro de empresa envía el plan elegido', () => {
  it('el POST de registro-empresa incluye plan con el nombre del backend', async () => {
    const { readFileSync } = await import('node:fs')
    const { resolve } = await import('node:path')
    const fuente = readFileSync(resolve(__dirname, '../../pages/RegistroEmpresaPage.tsx'), 'utf8')
    expect(fuente).toContain('plan: planIdToNombreBackend(planQuery)')
  })
})
