import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'
import { ESTADOS_SIN_VENTA } from './estadoPedidoVendedor'

export const PERIODOS_REPORTE = ['Hoy', 'Semana', 'Mes', 'Todo'] as const
export type PeriodoReporte = (typeof PERIODOS_REPORTE)[number]

export type TopVendido = {
  nombre: string
  vendidos: number
  total: number
}

export type ResumenVentas = {
  /** Unidades de todos los productos vendidos en el periodo (no solo las del top). */
  unidadesVendidas: number
  /** Total cobrado de los pedidos que cuentan como venta en el periodo (no es ganancia: no resta costos). */
  ventasCobradas: number
  /** Los 5 productos con más unidades vendidas en el periodo. */
  top: TopVendido[]
}

const MS_POR_DIA = 86_400_000

/**
 * ¿La fecha del pedido cae en el periodo? Misma regla que el resto de pantallas del vendedor:
 * «Hoy» = el mismo día del calendario, «Semana» = últimos 7 días, «Mes» = últimos 30 días, «Todo» = sin filtro.
 * Un pedido sin fecha válida solo cuenta en «Todo».
 */
export function dentroDelPeriodoReporte(fecha: string | null | undefined, periodo: PeriodoReporte, ahora: Date = new Date()): boolean {
  if (periodo === 'Todo') return true
  const f = new Date(fecha ?? '')
  if (Number.isNaN(f.getTime())) return false
  if (periodo === 'Hoy') return f.toDateString() === ahora.toDateString()
  const dias = (ahora.getTime() - f.getTime()) / MS_POR_DIA
  return periodo === 'Semana' ? dias <= 7 : dias <= 30
}

/** Pedidos que cuentan como venta: sin cancelados ni sin pagar (`ESTADOS_SIN_VENTA`) y dentro del periodo. */
export function pedidosQueCuentanComoVenta(
  pedidos: PedidoEmprendedor[],
  periodo: PeriodoReporte = 'Todo',
  ahora: Date = new Date(),
): PedidoEmprendedor[] {
  return pedidos.filter((p) => !ESTADOS_SIN_VENTA.has(p.estado) && dentroDelPeriodoReporte(p.fecha, periodo, ahora))
}

/** Unidades y total por producto, de mayor a menor cantidad. */
export function agruparTop(pedidos: PedidoEmprendedor[], limite = 5): TopVendido[] {
  const mapa = new Map<string, TopVendido>()
  for (const pedido of pedidos) {
    for (const linea of pedido.productos) {
      const actual = mapa.get(linea.nombre) ?? { nombre: linea.nombre, vendidos: 0, total: 0 }
      actual.vendidos += linea.cantidad
      actual.total += linea.precio * linea.cantidad
      mapa.set(linea.nombre, actual)
    }
  }
  return [...mapa.values()].sort((a, b) => b.vendidos - a.vendidos).slice(0, limite)
}

export function resumirVentas(
  pedidos: PedidoEmprendedor[],
  periodo: PeriodoReporte = 'Todo',
  ahora: Date = new Date(),
): ResumenVentas {
  const ventas = pedidosQueCuentanComoVenta(pedidos, periodo, ahora)
  const unidadesVendidas = ventas.reduce((acc, p) => acc + p.productos.reduce((u, l) => u + l.cantidad, 0), 0)
  const ventasCobradas = ventas.reduce((acc, p) => acc + p.total, 0)
  return { unidadesVendidas, ventasCobradas, top: agruparTop(ventas) }
}
