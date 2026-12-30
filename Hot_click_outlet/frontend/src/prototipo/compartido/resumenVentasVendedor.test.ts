import { describe, expect, it } from 'vitest'
import type { Pedido } from '@/types/pedido'
import { aPedidoEmprendedor } from './pedidosVendedorApi'
import {
  dentroDelPeriodoReporte,
  PERIODOS_REPORTE,
  resumirVentas,
} from './resumenVentasVendedor'

/**
 * QA H-43: «Reportes» del vendedor mostraba cifras que no correspondían (sumaba pedidos cancelados y sin pagar,
 * «Vendidos» era la suma del top 5 y los chips Hoy/Semana/Mes/Todo no hacían nada).
 * Los pedidos se arman con el mismo mapeo que usa la pantalla (`aPedidoEmprendedor`, forma de `GET /api/pedidos`).
 */
const AHORA = new Date('2026-12-11T12:00:00')

type Linea = [nombre: string, cantidad: number, precio: number]

function pedido(id: number, estado: string, fecha: string, lineas: Linea[], envio = 0): Pedido {
  const items = lineas.map(([nombreProducto, cantidad, precioUnitario], i) => ({ productoId: 100 + i, nombreProducto, cantidad, precioUnitario }))
  const total = lineas.reduce((s, [, c, p]) => s + c * p, 0) + envio
  return { id, estado, fechaCreacion: fecha, total, items } as unknown as Pedido
}

const resumen = (pedidos: Pedido[], periodo: (typeof PERIODOS_REPORTE)[number] = 'Todo') =>
  resumirVentas(pedidos.map(aPedidoEmprendedor), periodo, AHORA)

describe('Reportes del vendedor: Vendidos, Ventas cobradas y Más vendidos (H-43)', () => {
  const pedidos = [
    pedido(1, 'ENTREGADO', '2026-12-11T09:00:00', [['Camiseta', 2, 5000]]),
    pedido(2, 'ENVIADO', '2026-12-10T09:00:00', [['Camiseta', 1, 5000], ['Gorra', 3, 2000]], 1500),
    pedido(3, 'CANCELADO', '2026-12-09T09:00:00', [['Camiseta', 10, 5000]]),
    pedido(4, 'PENDIENTE_COMPROBANTE', '2026-12-08T09:00:00', [['Bolso', 4, 7000]]),
    pedido(5, 'PENDIENTE', '2026-12-07T09:00:00', [['Bolso', 5, 7000]]),
  ]

  it('«Vendidos» no cuenta pedidos cancelados ni sin pagar', () => {
    const r = resumen(pedidos)
    // Entregado (2) + Enviado (1 + 3) = 6. Con los cancelados y sin pagar eran 6 + 10 + 4 + 5 = 25.
    expect(r.unidadesVendidas).toBe(6)
  })

  it('«Más vendidos» no suma las líneas de pedidos cancelados ni sin pagar', () => {
    const r = resumen(pedidos)
    expect(r.top.map((t) => [t.nombre, t.vendidos, t.total])).toEqual([
      ['Camiseta', 3, 15000],
      ['Gorra', 3, 6000],
    ])
  })

  it('«Ventas cobradas» suma el total de los pedidos que cuentan, no los cancelados ni sin pagar', () => {
    expect(resumen(pedidos).ventasCobradas).toBe(10000 + (5000 + 6000 + 1500))
  })

  it('«Vendidos» es el total de unidades, no la suma de los 5 primeros productos', () => {
    const muchos = pedido(9, 'ENTREGADO', '2026-12-11T10:00:00',
      ['A', 'B', 'C', 'D', 'E', 'F', 'G'].map((n): Linea => [n, 2, 1000]))
    const r = resumen([muchos])
    expect(r.top).toHaveLength(5)
    expect(r.unidadesVendidas).toBe(14)
  })

  it('sin ventas todo queda en cero', () => {
    expect(resumen([pedidos[2], pedidos[3]])).toEqual({ unidadesVendidas: 0, ventasCobradas: 0, top: [] })
    expect(resumen([])).toEqual({ unidadesVendidas: 0, ventasCobradas: 0, top: [] })
  })
})

describe('Reportes del vendedor: los chips Hoy / Semana / Mes / Todo filtran por la fecha del pedido (H-43)', () => {
  const pedidos = [
    pedido(1, 'ENTREGADO', '2026-12-11T08:00:00', [['Hoy', 1, 1000]]),
    pedido(2, 'ENTREGADO', '2026-12-06T08:00:00', [['Semana', 1, 2000]]),
    pedido(3, 'ENTREGADO', '2026-11-20T08:00:00', [['Mes', 1, 4000]]),
    pedido(4, 'ENTREGADO', '2026-06-01T08:00:00', [['Viejo', 1, 8000]]),
  ]

  it.each([
    ['Hoy', 1000, 1],
    ['Semana', 3000, 2],
    ['Mes', 7000, 3],
    ['Todo', 15000, 4],
  ] as const)('%s → ₡%i en %i pedido(s)', (periodo, cobrado, unidades) => {
    const r = resumen(pedidos, periodo)
    expect(r.ventasCobradas).toBe(cobrado)
    expect(r.unidadesVendidas).toBe(unidades)
  })

  it('cambiar de periodo cambia también «Más vendidos»', () => {
    expect(resumen(pedidos, 'Hoy').top.map((t) => t.nombre)).toEqual(['Hoy'])
    expect(resumen(pedidos, 'Todo').top).toHaveLength(4)
  })

  it('un pedido sin fecha válida solo cuenta en «Todo»', () => {
    expect(dentroDelPeriodoReporte('', 'Todo', AHORA)).toBe(true)
    for (const p of ['Hoy', 'Semana', 'Mes'] as const) {
      expect(dentroDelPeriodoReporte('', p, AHORA)).toBe(false)
      expect(dentroDelPeriodoReporte('no es fecha', p, AHORA)).toBe(false)
    }
  })
})
