import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'

vi.mock('./ComprobantePos', () => ({ default: () => null }))

const { default: StepCobro } = await import('./StepCobro')

const salida = renderToStaticMarkup(
  createElement(
    I18nextProvider,
    { i18n: i18n.cloneInstance({ lng: 'es' }) },
    createElement(StepCobro, {
      total: 8500, cartItems: [], descuento: 0, loading: false, onBack: () => {}, onConfirmar: () => {},
    }),
  ),
)

describe('cobro de la caja con lector de pantalla', () => {
  it('dice cuál método de pago está escogido', () => {
    const boton = (texto: string) => [...salida.matchAll(/<button[^>]*>[^<]*/g)].map((m) => m[0]).find((b) => b.endsWith(`>${texto}`))
    expect(boton('Efectivo')).toContain('aria-pressed="true"')
    expect(salida.match(/aria-pressed="false"/g)!.length).toBeGreaterThanOrEqual(2)
  })

  it('el monto recibido tiene nombre', () => {
    expect(salida).toMatch(/<input[^>]*aria-label="[^"]+"/)
  })
})
