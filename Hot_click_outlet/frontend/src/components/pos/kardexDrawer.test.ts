import { describe, expect, it } from 'vitest'
import { diferenciaUnidades, nombreTipo } from './kardexMovimientos'

describe('historial de movimientos del producto (kardex)', () => {
  it('nombra los tipos en español legible', () => {
    expect(nombreTipo('VENTA')).toBe('Venta en caja')
    expect(nombreTipo('VENTA_POS')).toBe('Venta en caja')
    expect(nombreTipo('AJUSTE_ENTRADA')).toBe('Ajuste de entrada')
    expect(nombreTipo('LIBERACION_RESERVA')).toBe('Reserva liberada')
  })

  it('un tipo desconocido se muestra como hoy: todos los guiones por espacios', () => {
    expect(nombreTipo('TIPO_RARO_X')).toBe('TIPO RARO X')
    expect(nombreTipo(undefined)).toBe('—')
  })

  it('cuenta la diferencia de unidades con signo', () => {
    expect(diferenciaUnidades(5, 8)).toBe('+3')
    expect(diferenciaUnidades(10, 7)).toBe('-3')
    expect(diferenciaUnidades(4, 4)).toBe('+0')
  })

  it('si falta un número de stock muestra «—» y nunca NaN', () => {
    expect(diferenciaUnidades(undefined, 5)).toBe('—')
    expect(diferenciaUnidades(5, undefined)).toBe('—')
    expect(diferenciaUnidades(NaN, 5)).toBe('—')
    expect(diferenciaUnidades(5, NaN)).toBe('—')
  })
})
