import { describe, expect, it } from 'vitest'
import { leerComisionEfectivo, mesActual, rangoDelMes } from './comisionEfectivo'

describe('comisión por efectivo', () => {
  it('arma el rango completo del mes, también en febrero y bisiesto', () => {
    expect(rangoDelMes('2026-12')).toEqual({ desde: '2026-12-01', hasta: '2026-12-31' })
    expect(rangoDelMes('2026-02').hasta).toBe('2026-02-28')
    expect(rangoDelMes('2028-02').hasta).toBe('2028-02-29')
  })

  it('el mes en curso es el de Costa Rica, no el de UTC', () => {
    expect(mesActual(new Date('2027-01-01T03:00:00Z'))).toBe('2026-12')
  })

  it('lee la respuesta con sobre y sin sobre', () => {
    const datos = {
      ventas: 2, base: 21300, comision: 639,
      lineas: [{ empresaId: 7, nombre: 'Bruma', plan: 'PYME', canal: 'RETIRO', ventas: 2, base: 21300, porcentaje: 1.5, comision: 320 }],
    }
    expect(leerComisionEfectivo({ success: true, data: datos })?.lineas[0]).toMatchObject({ empresaId: '7', canal: 'RETIRO', porcentaje: 1.5 })
    expect(leerComisionEfectivo(datos)?.comision).toBe(639)
  })

  it('una respuesta sin líneas es un error, no un mes vacío', () => {
    expect(leerComisionEfectivo(null)).toBeNull()
    expect(leerComisionEfectivo({ data: {} })).toBeNull()
    expect(leerComisionEfectivo({ data: { lineas: [] } })?.lineas).toEqual([])
  })
})
