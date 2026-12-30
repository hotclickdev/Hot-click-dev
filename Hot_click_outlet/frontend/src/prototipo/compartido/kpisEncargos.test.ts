import { describe, expect, it } from 'vitest'
import type { EncargoKpis } from '@/services/encargoService'
import { conversionCotizacionPago, encargosPorPagar } from './kpisEncargos'

const kpis = (extra: Partial<EncargoKpis> = {}): EncargoKpis => ({
  pendientes: 0, aprobados: 0, pendientePago: 0, pagados: 0, rechazados: 0, vencidos: 0, ticketPromedioCotizado: 0, ...extra,
})

describe('«Por pagar» del tablero de encargos (QA H-69)', () => {
  it('una cotización de ₡15.000 esperando pago (APROBADO) cuenta como por pagar; antes salía 0', () => {
    expect(encargosPorPagar(kpis({ aprobados: 1, ticketPromedioCotizado: 15000 }))).toBe(1)
  })

  it('suma las cotizaciones enviadas (APROBADO) y las que ya iniciaron el pago (PENDIENTE_PAGO)', () => {
    expect(encargosPorPagar(kpis({ aprobados: 2, pendientePago: 3 }))).toBe(5)
  })

  it('no cuenta pendientes de cotizar, pagados, rechazados ni vencidos', () => {
    expect(encargosPorPagar(kpis({ pendientes: 4, pagados: 5, rechazados: 6, vencidos: 7 }))).toBe(0)
  })
})

describe('conversión cotización → pago', () => {
  it('sin cotizaciones no hay porcentaje', () => {
    expect(conversionCotizacionPago(kpis({ pendientes: 3 }))).toBeNull()
    expect(conversionCotizacionPago(undefined)).toBeNull()
  })

  it('pagados sobre cotizados (APROBADO + PENDIENTE_PAGO + PAGADO + VENCIDO), redondeado', () => {
    expect(conversionCotizacionPago(kpis({ aprobados: 1, pendientePago: 1, pagados: 1, vencidos: 0 }))).toBe(33)
    expect(conversionCotizacionPago(kpis({ pagados: 2 }))).toBe(100)
  })
})
