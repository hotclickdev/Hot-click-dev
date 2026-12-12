import { useMemo } from 'react'
import { useCatalogoVendedor } from './useCatalogoVendedor'
import { usePedidosEmprendedor } from '@/prototipo/emprendedor/hooks/usePedidosEmprendedor'
import { resumirVentas, type PeriodoReporte, type TopVendido } from './resumenVentasVendedor'

export type { TopVendido }

export type ResumenReportes = {
  publicados: number
  unidadesVendidas: number
  /** Total cobrado de las ventas del periodo. No es ganancia: los pedidos no traen el costo de cada línea. */
  ventasCobradas: number
  gananciaPotencial: number
  top: TopVendido[]
  cargando: boolean
  error: string | null
}

/**
 * KPIs de reportes a partir del catálogo y pedidos reales. Sin SKUs demo.
 * «Vendidos», «Ventas cobradas» y «Más vendidos» excluyen cancelados y sin pagar y respetan el periodo elegido.
 */
export function useReportesVendedor(periodo: PeriodoReporte = 'Todo'): ResumenReportes {
  const { productos, cargando: cargandoCat, error: errorCat } = useCatalogoVendedor()
  const { pedidos, cargando: cargandoPed, error: errorPed } = usePedidosEmprendedor()

  return useMemo(() => {
    const publicados = productos.filter((p) => p.estado === 'Publicado').length
    const potencial = productos.reduce((acc, p) => acc + Math.max(0, p.precio - p.precioCompra) * p.stock, 0)
    const { unidadesVendidas, ventasCobradas, top } = resumirVentas(pedidos, periodo)
    return {
      publicados,
      unidadesVendidas,
      ventasCobradas,
      gananciaPotencial: potencial,
      top,
      cargando: cargandoCat || cargandoPed,
      error: errorCat ?? errorPed,
    }
  }, [productos, pedidos, periodo, cargandoCat, cargandoPed, errorCat, errorPed])
}
