import { describe, expect, it } from 'vitest'
import { diferenciaUnidades, nombreTipo } from './kardexMovimientos'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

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

  it.each([
    ['es', es.pos.kardex, { cargando: 'Cargando…', errorCargar: 'No se pudo cargar el historial', reintentar: 'Reintentar', verMas: 'Ver más' }],
    ['en', en.pos.kardex, { cargando: 'Loading…', errorCargar: 'Could not load the history', reintentar: 'Try again', verMas: 'Load more' }],
    ['pt', pt.pos.kardex, { cargando: 'Carregando…', errorCargar: 'Não foi possível carregar o histórico', reintentar: 'Tentar de novo', verMas: 'Ver mais' }],
  ] as const)('%s: estados de carga y error traducidos, sin texto duro', (_lng, kardex, esperado) => {
    expect(kardex).toEqual(esperado)
  })
})
