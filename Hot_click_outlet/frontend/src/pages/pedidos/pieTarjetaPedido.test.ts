import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { pieTarjetaPedido } from './pieTarjetaPedido'
import { pedidosDelComprador, type PedidoComprador } from './pedidoVistaHelpers'
import type { PedidoCliente } from './pedidoHelpers'

/**
 * QA H-61: cada pedido entregado mostraba literalmente «Entregado el {{dia}} de {{mes}}» porque la tarjeta
 * pasaba `{ fecha }` a un texto que pide `{{dia}}` y `{{mes}}`.
 */
const un = (estadoPedido: string, extra: Partial<PedidoCliente> = {}): PedidoComprador =>
  pedidosDelComprador([{ id: 1, numeroPedido: 'ORD-1', fechaPedido: '2026-12-01T10:00:00', estadoPedido, ...extra }])[0]

const ESTADOS = ['PENDIENTE', 'PAGADO', 'EN_PREPARACION', 'LISTO_RETIRO', 'ENVIADO', 'ENTREGADO', 'CANCELADO']

describe('pie de la tarjeta de «Mis pedidos» (H-61)', () => {
  it.each(['es', 'en', 'pt'])('%s: ninguna salida deja llaves {{ }} sin reemplazar', (lng) => {
    const t = i18n.getFixedT(lng)
    for (const estado of ESTADOS) {
      for (const extra of [{}, { fechaEntregaReal: '2026-12-08T15:26:30.645894', fechaEntregaEstimada: '2026-12-10' }]) {
        const texto = pieTarjetaPedido(t, un(estado, extra), lng)
        expect(texto, `${lng} ${estado}`).not.toMatch(/\{\{|\}\}/)
        expect(texto.length, `${lng} ${estado}`).toBeGreaterThan(3)
      }
    }
  })

  it('entregado: «Entregado el 8 de dic.» con la fecha real de entrega', () => {
    const t = i18n.getFixedT('es')
    expect(pieTarjetaPedido(t, un('ENTREGADO', { fechaEntregaReal: '2026-12-08T15:26:30.645894' }), 'es')).toBe('Entregado el 8 de dic.')
  })

  it('entregado sin fecha de entrega usa la fecha del pedido; sin ninguna dice solo «Entregado»', () => {
    const t = i18n.getFixedT('es')
    expect(pieTarjetaPedido(t, un('ENTREGADO'), 'es')).toBe('Entregado el 1 de dic.')
    expect(pieTarjetaPedido(t, un('ENTREGADO', { fechaPedido: undefined }), 'es')).toBe('Entregado')
  })

  it('en inglés y portugués la fecha sale en su formato', () => {
    const extra = { fechaEntregaReal: '2026-12-08' }
    expect(pieTarjetaPedido(i18n.getFixedT('en'), un('ENTREGADO', extra), 'en')).toMatch(/^Delivered on Dec 8$/)
    expect(pieTarjetaPedido(i18n.getFixedT('pt'), un('ENTREGADO', extra), 'pt')).toMatch(/^Entregue em 8 de dez/)
  })

  it('varios paquetes: resumen sin llaves', () => {
    const pedido = pedidosDelComprador([
      { id: 1, grupoPago: 'G', estadoPedido: 'ENTREGADO' },
      { id: 2, grupoPago: 'G', estadoPedido: 'ENVIADO' },
    ])[0]
    const texto = pieTarjetaPedido(i18n.getFixedT('es'), pedido, 'es')
    expect(texto).not.toMatch(/\{\{/)
    expect(texto).toMatch(/2 paquetes/)
  })
})
