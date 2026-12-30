import { describe, expect, it } from 'vitest'
import { esLimitePlanPos, rutaTuPlanPos } from './posHelpers'

const errorHttp = (status: number, data: unknown) => ({ response: { status, data } })

describe('H-36: tope de cajas del plan en el POS', () => {
  it('reconoce el 403 LIMIT_REACHED del servidor', () => {
    expect(esLimitePlanPos(errorHttp(403, { error: 'LIMIT_REACHED', message: 'Tu plan permite 1 caja abierta' }))).toBe(true)
  })

  it('no confunde otros errores con el tope', () => {
    expect(esLimitePlanPos(errorHttp(403, { message: 'Solo el propietario' }))).toBe(false)
    expect(esLimitePlanPos(errorHttp(400, { error: 'LIMIT_REACHED' }))).toBe(false)
    expect(esLimitePlanPos(new Error('red'))).toBe(false)
    expect(esLimitePlanPos(null)).toBe(false)
  })

  it('«Tu plan» apunta al panel del plan del negocio', () => {
    expect(rutaTuPlanPos('/pyme')).toBe('/pyme/plan')
    expect(rutaTuPlanPos('/negocio-plus')).toBe('/negocio-plus/plan')
    expect(rutaTuPlanPos('/emprendedor')).toBe('/emprendedor/plan')
  })

  it('sin enlace para quien no administra el plan', () => {
    expect(rutaTuPlanPos('/caja')).toBeNull()
    expect(rutaTuPlanPos('/admin')).toBeNull()
    expect(rutaTuPlanPos('/')).toBeNull()
  })
})
