import { describe, expect, it } from 'vitest'
import type { PedidoMock } from './mock'
import {
  agruparPorDia,
  fechaLargaDia,
  filtrarPorFecha,
  filtroFechaInicial,
  hayFiltroFecha,
  hoyCR,
  horaPedido,
  partesFechaCR,
  rangoDeAtajo,
  rangoDeFiltro,
  resumirPedidos,
  sumarDias,
  tipoDeDia,
  UMBRAL_FILTRO_INICIAL,
} from './pedidosFechas'
import { filtrarPedidos } from './pedidosListaHelpers'

function pedido(id: string, fecha: string, estado: PedidoMock['estado'], total = 1000, extra: Partial<PedidoMock> = {}): PedidoMock {
  return { id, cliente: 'Ana', total, estado, fecha, direccion: '', items: [], ...extra }
}

describe('hoyCR (hora de Costa Rica, UTC-6)', () => {
  it('00:00 CR es 06:00 UTC: ya es el día nuevo', () => {
    expect(hoyCR(new Date('2026-12-26T06:00:00Z'))).toBe('2026-12-26')
  })
  it('23:59:59 CR es 05:59:59 UTC del día siguiente: sigue siendo el día anterior', () => {
    expect(hoyCR(new Date('2026-12-27T05:59:59Z'))).toBe('2026-12-26')
  })
  it('un instante a las 01:00 UTC todavía es el día anterior en Costa Rica', () => {
    expect(hoyCR(new Date('2026-12-26T01:00:00Z'))).toBe('2026-12-25')
  })
  it('cambio de año: 1 de enero 00:30 UTC sigue siendo 31 de diciembre en CR', () => {
    expect(hoyCR(new Date('2027-01-01T00:30:00Z'))).toBe('2026-12-31')
  })
})

describe('rangoDeAtajo', () => {
  const hoy = '2026-12-26'
  it('Hoy y Ayer', () => {
    expect(rangoDeAtajo('hoy', hoy)).toEqual({ desde: hoy, hasta: hoy })
    expect(rangoDeAtajo('ayer', hoy)).toEqual({ desde: '2026-12-25', hasta: '2026-12-25' })
  })
  it('Ayer el 1 de enero cruza el año', () => {
    expect(rangoDeAtajo('ayer', '2027-01-01')).toEqual({ desde: '2026-12-31', hasta: '2026-12-31' })
  })
  it('Últimos 7 días = hoy + 6 anteriores', () => {
    expect(rangoDeAtajo('ultimos7', hoy)).toEqual({ desde: '2026-12-20', hasta: hoy })
    expect(rangoDeAtajo('ultimos7', '2027-01-03')).toEqual({ desde: '2026-12-28', hasta: '2027-01-03' })
  })
  it('Este mes va del día 1 a hoy', () => {
    expect(rangoDeAtajo('mes', hoy)).toEqual({ desde: '2026-12-01', hasta: hoy })
  })
  it('Mes pasado: último día correcto (30, 31, febrero y bisiesto)', () => {
    expect(rangoDeAtajo('mesPasado', hoy)).toEqual({ desde: '2026-11-01', hasta: '2026-11-30' })
    expect(rangoDeAtajo('mesPasado', '2026-03-15')).toEqual({ desde: '2026-02-01', hasta: '2026-02-28' })
    expect(rangoDeAtajo('mesPasado', '2028-03-15')).toEqual({ desde: '2028-02-01', hasta: '2028-02-29' })
    expect(rangoDeAtajo('mesPasado', '2026-08-10')).toEqual({ desde: '2026-07-01', hasta: '2026-07-31' })
  })
  it('Mes pasado en enero cruza al año anterior', () => {
    expect(rangoDeAtajo('mesPasado', '2027-01-10')).toEqual({ desde: '2026-12-01', hasta: '2026-12-31' })
  })
  it('rango personalizado: acomoda extremos al revés y admite un solo extremo', () => {
    expect(rangoDeAtajo('rango', hoy, { desde: '2026-12-10', hasta: '2026-12-01' })).toEqual({ desde: '2026-12-01', hasta: '2026-12-10' })
    expect(rangoDeAtajo('rango', hoy, { desde: '2026-12-10', hasta: null })).toEqual({ desde: '2026-12-10', hasta: null })
    expect(rangoDeAtajo('todos', hoy)).toEqual({ desde: null, hasta: null })
  })
  it('sumarDias cruza meses y años', () => {
    expect(sumarDias('2026-12-31', 1)).toBe('2027-01-01')
    expect(sumarDias('2026-03-01', -1)).toBe('2026-02-28')
  })
})

describe('partesFechaCR', () => {
  it('lee la fecha sin zona como hora de pared de Costa Rica (sin convertir)', () => {
    expect(partesFechaCR('2026-12-26T23:59:59')).toEqual({ dia: '2026-12-26', hora: 23, minuto: 59 })
    expect(partesFechaCR('2026-12-26T00:00:00')).toEqual({ dia: '2026-12-26', hora: 0, minuto: 0 })
  })
  it('con zona UTC la pasa a Costa Rica', () => {
    expect(partesFechaCR('2026-12-26T03:30:00Z')).toEqual({ dia: '2026-12-25', hora: 21, minuto: 30 })
  })
  it('acepta DD/MM/YYYY y rechaza texto inválido', () => {
    expect(partesFechaCR('26/08/2026')).toEqual({ dia: '2026-08-26', hora: null, minuto: null })
    expect(partesFechaCR('')).toBeNull()
    expect(partesFechaCR('ayer')).toBeNull()
  })
})

describe('filtrado por fecha combinado con estado', () => {
  const pedidos = [
    pedido('1', '2026-12-26T00:00:00', 'Pendiente'),
    pedido('2', '2026-12-26T23:59:59', 'Entregado'),
    pedido('3', '2026-12-25T23:59:59', 'Pendiente'),
    pedido('4', '2026-12-27T00:00:00', 'Pendiente'),
    pedido('5', '', 'Pendiente'),
  ]
  it('incluye 00:00 y 23:59 del mismo día y excluye los vecinos', () => {
    const r = filtrarPorFecha(pedidos, { desde: '2026-12-26', hasta: '2026-12-26' })
    expect(r.map((p) => p.id)).toEqual(['1', '2'])
  })
  it('sin rango devuelve todo, con rango excluye los sin fecha legible', () => {
    expect(filtrarPorFecha(pedidos, { desde: null, hasta: null })).toHaveLength(5)
    expect(filtrarPorFecha(pedidos, { desde: '2026-01-01', hasta: null }).map((p) => p.id)).not.toContain('5')
  })
  it('fecha + estado (Y)', () => {
    const porEstado = filtrarPedidos(pedidos, 'Pendientes')
    const r = filtrarPorFecha(porEstado, { desde: '2026-12-26', hasta: '2026-12-26' })
    expect(r.map((p) => p.id)).toEqual(['1'])
  })
  it('rangoDeFiltro usa el hoy de Costa Rica', () => {
    const r = rangoDeFiltro({ atajo: 'hoy', desde: '', hasta: '' }, '2026-12-26')
    expect(filtrarPorFecha(pedidos, r).map((p) => p.id)).toEqual(['1', '2'])
  })
})

describe('resumen y total', () => {
  it('no suma cancelados ni los que esperan pago; los separa como por cobrar', () => {
    const r = resumirPedidos([
      pedido('1', '2026-12-26T10:00:00', 'Pendiente', 1000),
      pedido('2', '2026-12-26T10:00:00', 'Entregado', 2000),
      pedido('3', '2026-12-26T10:00:00', 'Enviado', 500),
      pedido('4', '2026-12-26T10:00:00', 'Cancelado', 9000),
      pedido('5', '2026-12-26T10:00:00', 'Esperando pago', 700),
      pedido('6', '2026-12-26T10:00:00', 'Pendiente', 300, { pagaAlRetirar: true }),
    ])
    expect(r.cantidad).toBe(6)
    expect(r.vendido).toBe(3500)
    expect(r.porCobrarCantidad).toBe(2)
    expect(r.porCobrar).toBe(1000)
  })
})

describe('agrupación por día', () => {
  it('agrupa, ordena por reciente y calcula subtotal por día', () => {
    const grupos = agruparPorDia([
      pedido('a', '2026-12-25T09:00:00', 'Entregado', 100),
      pedido('b', '2026-12-26T08:00:00', 'Pendiente', 200),
      pedido('c', '2026-12-26T15:26:00', 'Cancelado', 999),
      pedido('d', '2026-12-26T11:02:00', 'Esperando pago', 50),
      pedido('e', 'sin fecha', 'Entregado', 10),
    ])
    expect(grupos.map((g) => g.dia)).toEqual(['2026-12-26', '2026-12-25', null])
    expect(grupos[0].pedidos.map((p) => p.id)).toEqual(['c', 'd', 'b'])
    expect(grupos[0].resumen).toMatchObject({ cantidad: 3, vendido: 200, porCobrar: 50 })
    expect(grupos[1].resumen.vendido).toBe(100)
  })
})

describe('valor inicial', () => {
  it('Últimos 7 días solo si hay más de 50 pedidos; si no, Todos', () => {
    expect(filtroFechaInicial(UMBRAL_FILTRO_INICIAL).atajo).toBe('todos')
    expect(filtroFechaInicial(UMBRAL_FILTRO_INICIAL + 1).atajo).toBe('ultimos7')
    expect(hayFiltroFecha(filtroFechaInicial(0))).toBe(false)
    expect(hayFiltroFecha(filtroFechaInicial(80))).toBe(true)
    expect(hayFiltroFecha({ atajo: 'rango', desde: '', hasta: '' })).toBe(false)
  })
})

describe('texto de fechas', () => {
  it('tipoDeDia, fecha larga y hora en español', () => {
    expect(tipoDeDia('2026-12-26', '2026-12-26')).toBe('hoy')
    expect(tipoDeDia('2026-12-25', '2026-12-26')).toBe('ayer')
    expect(tipoDeDia('2026-12-20', '2026-12-26')).toBe('otro')
    expect(fechaLargaDia('2026-12-26', 'es-CR').toLowerCase()).toContain('26')
    expect(fechaLargaDia('2026-12-26', 'es-CR').toLowerCase()).toContain('sábado')
    expect(horaPedido('2026-12-26T15:26:00', 'es-CR')).toMatch(/3:26/)
    expect(horaPedido('26/08/2026', 'es-CR')).toBeNull()
  })
})
