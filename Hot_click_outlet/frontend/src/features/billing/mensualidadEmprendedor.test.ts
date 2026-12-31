import { describe, expect, it } from 'vitest'
import { vistaMensualidad } from './mensualidadEmprendedor'

describe('vistaMensualidad', () => {
  it('sin bloque (interruptor apagado) no muestra nada', () => {
    expect(vistaMensualidad({ estado: 'SIN_SUSCRIPCION', planNombre: 'EMPRENDEDOR' })).toBeNull()
    expect(vistaMensualidad(null)).toBeNull()
    expect(vistaMensualidad('x')).toBeNull()
  })

  it('bloque mal formado o monto no positivo no muestra nada', () => {
    expect(vistaMensualidad({ emprendedorMensual: { montoCrc: 0, moneda: 'CRC' } })).toBeNull()
    expect(vistaMensualidad({ emprendedorMensual: { montoCrc: 5000 } })).toBeNull()
  })

  it('con cobro iniciado y sin días gratis muestra solo el monto', () => {
    const v = vistaMensualidad({ emprendedorMensual: { montoCrc: 5000, moneda: 'CRC', cobroDesde: '2026-03-01' } })
    expect(v).toEqual({
      clave: 'mensualidadEmprendedor.sinGratis', cobroDesde: '2026-03-01', monto: 5000, moneda: 'CRC', dias: 0,
    })
  })

  it('con días gratis restantes muestra el texto de gratis', () => {
    const v = vistaMensualidad({
      emprendedorMensual: { montoCrc: 5000, moneda: 'CRC', cobroDesde: '2026-03-01', diasGratisRestantes: 9 },
    })
    expect(v?.clave).toBe('mensualidadEmprendedor.conGratis')
    expect(v?.dias).toBe(9)
  })

  it('aviso previo (aún no cobra) muestra la fecha de cobro, con o sin días gratis', () => {
    const base = { montoCrc: 5000, moneda: 'CRC', cobroDesde: '2026-07-01', yaCobra: false }
    expect(vistaMensualidad({ emprendedorMensual: base })?.clave).toBe('mensualidadEmprendedor.programado')
    const v = vistaMensualidad({ emprendedorMensual: { ...base, diasGratisRestantes: 10 } })
    expect(v?.clave).toBe('mensualidadEmprendedor.programadoGratis')
    expect(v?.cobroDesde).toBe('2026-07-01')
  })
})
