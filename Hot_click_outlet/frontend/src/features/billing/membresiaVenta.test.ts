import { describe, expect, it } from 'vitest'
import { membresiaSinPagar, rutaTuPlan } from './membresiaVenta'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

describe('H-37: aprobado sin pagar la membresía no vende', () => {
  it('solo REQUIERE_MEMBRESIA bloquea la venta; un negocio pagado sigue vendiendo', () => {
    expect(membresiaSinPagar('REQUIERE_MEMBRESIA')).toBe(true)
    for (const estado of ['ACTIVO', 'TRIAL', 'PAST_DUE', 'VENCIDO', '', null, undefined]) {
      expect(membresiaSinPagar(estado)).toBe(false)
    }
  })

  it('el botón lleva a «Tu plan» del panel del negocio', () => {
    expect(rutaTuPlan('/pyme')).toBe('/pyme/plan')
    expect(rutaTuPlan('/negocio-plus')).toBe('/negocio-plus/plan')
    expect(rutaTuPlan('/emprendedor')).toBe('/emprendedor/plan')
  })

  it('sin botón para quien no administra el plan', () => {
    expect(rutaTuPlan('/caja')).toBeNull()
    expect(rutaTuPlan('/admin')).toBeNull()
  })

  it('el aviso existe en es, en y pt', () => {
    for (const loc of [es, en, pt]) {
      expect(loc.membresiaVenta.titulo).toBeTruthy()
      expect(loc.membresiaVenta.detalle).toBeTruthy()
      expect(loc.membresiaVenta.verPlan).toBeTruthy()
    }
    expect(es.membresiaVenta.titulo).toBe('Activa tu membresía para vender')
  })
})
