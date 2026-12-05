import { describe, expect, it } from 'vitest'
import { esTurnoRequeridoPos, turnoDeRespuesta } from './posHelpers'

describe('POS: turno real vs sobre de la API', () => {
  it('un sobre con data null NO es un turno (antes mostraba "Turno activo" sin turno)', () => {
    expect(turnoDeRespuesta({ success: true, message: 'Sin turno activo', data: null })).toBeNull()
  })

  it('un sobre con turno devuelve el turno', () => {
    expect(turnoDeRespuesta({ success: true, data: { id: 7, montoInicial: 5000 } })).toEqual({ id: 7, montoInicial: 5000 })
  })

  it('acepta un turno ya desenvuelto y rechaza basura', () => {
    expect(turnoDeRespuesta({ id: 3 })).toEqual({ id: 3 })
    expect(turnoDeRespuesta(null)).toBeNull()
    expect(turnoDeRespuesta(undefined)).toBeNull()
    expect(turnoDeRespuesta('x')).toBeNull()
    expect(turnoDeRespuesta({ success: true, data: {} })).toBeNull()
  })

  it('reconoce el código estable del backend y el mensaje histórico de "sin turno"', () => {
    const conCodigo = { response: { status: 400, data: { success: false, message: 'x', data: { codigo: 'POS_TURNO_REQUERIDO' } } } }
    const soloMensaje = { response: { status: 400, data: { message: 'Abrí caja antes de vender: no tenés un turno abierto.' } } }
    const otro = { response: { status: 400, data: { message: 'Stock insuficiente' } } }
    expect(esTurnoRequeridoPos(conCodigo)).toBe(true)
    expect(esTurnoRequeridoPos(soloMensaje)).toBe(true)
    expect(esTurnoRequeridoPos(otro)).toBe(false)
    expect(esTurnoRequeridoPos(null)).toBe(false)
  })
})
