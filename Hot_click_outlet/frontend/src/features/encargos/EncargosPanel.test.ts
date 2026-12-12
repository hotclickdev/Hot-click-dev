import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import type { EncargoKpis } from '@/services/encargoService'
import EncargosPanel from './EncargosPanel'

// El panel avisa con toasts; aquí solo se mira el tablero, así que no hace falta el proveedor.
vi.mock('@/components/ui/Toast', () => ({ useToast: () => vi.fn() }))

const KPIS_BASE: EncargoKpis = {
  pendientes: 0,
  aprobados: 0,
  pendientePago: 0,
  porPagar: 0,
  pagados: 0,
  rechazados: 0,
  vencidos: 0,
  ticketPromedioCotizado: 0,
}

/** Dibuja el tablero con los KPIs ya en la caché de react-query (el servidor no corre consultas). */
function tablero(kpis: EncargoKpis): string {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  cliente.setQueryData(['encargos', 'kpis'], kpis)
  cliente.setQueryData(['encargos', 'PENDIENTE'], [])
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente }, createElement(EncargosPanel, { mostrarKpis: true })),
  )
}

/** Valor que muestra la tarjeta con esa etiqueta. */
function valorDeTarjeta(html: string, etiqueta: string): string | null {
  const m = new RegExp(`<p[^>]*>${etiqueta}</p><p[^>]*>([^<]*)</p>`).exec(html)
  return m ? m[1] : null
}

describe('EncargosPanel — tarjeta «Por pagar» (QA H-69)', () => {
  it('una cotización enviada sin pagar (APROBADO) aparece en «Por pagar», no en 0', () => {
    // Lo que responde el servidor con una sola cotización de ₡15.000 esperando el pago del cliente.
    const html = tablero({ ...KPIS_BASE, aprobados: 1, porPagar: 1, ticketPromedioCotizado: 15000 })

    expect(valorDeTarjeta(html, 'Por pagar')).toBe('1')
  })

  it('suma la cotización enviada y el pago iniciado', () => {
    const html = tablero({ ...KPIS_BASE, aprobados: 2, pendientePago: 3, porPagar: 5 })

    expect(valorDeTarjeta(html, 'Por pagar')).toBe('5')
  })

  it('las demás tarjetas siguen leyendo su propio campo', () => {
    const html = tablero({ ...KPIS_BASE, pendientes: 4, pagados: 6, aprobados: 1, porPagar: 1 })

    expect(valorDeTarjeta(html, 'Pendientes')).toBe('4')
    expect(valorDeTarjeta(html, 'Pagados')).toBe('6')
  })
})
