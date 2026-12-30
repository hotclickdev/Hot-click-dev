import type { EncargoKpis } from '@/services/encargoService'

type ConteoPorPagar = Pick<EncargoKpis, 'aprobados' | 'pendientePago'>

/**
 * «Por pagar» del tablero de encargos: dinero que falta cobrar. Cuenta las cotizaciones enviadas que el cliente aún
 * no paga (APROBADO) y las que ya iniciaron el pago (PENDIENTE_PAGO). Antes solo contaba PENDIENTE_PAGO y una
 * cotización de ₡15.000 esperando pago dejaba el tablero en «Por pagar 0» (QA H-69).
 */
export function encargosPorPagar(kpis: ConteoPorPagar): number {
  return kpis.aprobados + kpis.pendientePago
}

/** Porcentaje de cotizaciones emitidas que terminaron pagadas; `null` si aún no hay cotizaciones. */
export function conversionCotizacionPago(kpis: EncargoKpis | null | undefined): number | null {
  if (!kpis) return null
  const cotizados = kpis.aprobados + kpis.pendientePago + kpis.pagados + kpis.vencidos
  if (cotizados === 0) return null
  return Math.round((kpis.pagados / cotizados) * 100)
}
