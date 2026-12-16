import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'es' } }),
}))
vi.mock('@/services/api', () => ({ default: { get: vi.fn(), post: vi.fn() } }))

import CobroQrParada from './CobroQrParada'
import { esUrlPago, estadoCobroQr, type Parada } from './rutasReparto'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

function parada(cambios: Partial<Parada> = {}): Parada {
  return {
    pedidoId: 40,
    numeroPedido: 'ORD-QR-1',
    orden: 1,
    resultado: 'PENDIENTE',
    comprador: { nombre: 'Comprador', telefono: '' },
    direccion: { texto: 'Dirección' },
    negocio: { nombre: 'Negocio', telefono: '', direccionRecogida: '' },
    cobrarEfectivo: 15000,
    cobroQr: null,
    ...cambios,
  }
}

function html(p: Parada): string {
  return renderToStaticMarkup(createElement(CobroQrParada, { token: 't', parada: p, alCambiar: () => {} }))
}

describe('M-QR estadoCobroQr', () => {
  it('parada pendiente con efectivo y sin QR: disponible', () => {
    expect(estadoCobroQr(parada())).toBe('disponible')
  })
  it('sin efectivo por cobrar o parada cerrada: nada', () => {
    expect(estadoCobroQr(parada({ cobrarEfectivo: 0 }))).toBeNull()
    expect(estadoCobroQr(parada({ resultado: 'NO_ENTREGADO' }))).toBeNull()
  })
  it('QR abierto con url https: abierto; con url rara no se muestra', () => {
    expect(estadoCobroQr(parada({ cobroQr: { estado: 'ABIERTO', url: 'https://checkout.onvo.example/x', monto: 15000 } }))).toBe('abierto')
    expect(estadoCobroQr(parada({ cobroQr: { estado: 'ABIERTO', url: 'javascript:alert(1)', monto: 15000 } }))).toBe('disponible')
  })
  it('pagado por QR gana aunque la parada ya esté entregada', () => {
    expect(estadoCobroQr(parada({ cobrarEfectivo: 0, cobroQr: { estado: 'PAGADO' } }))).toBe('pagado')
    expect(estadoCobroQr(parada({ resultado: 'ENTREGADO', cobrarEfectivo: 0, cobroQr: { estado: 'PAGADO' } }))).toBe('pagado')
  })
  it('esUrlPago solo acepta https (o http local)', () => {
    expect(esUrlPago('https://a.example/x')).toBe(true)
    expect(esUrlPago('http://localhost:9099/x')).toBe(true)
    expect(esUrlPago('http://a.example/x')).toBe(false)
    expect(esUrlPago(null)).toBe(false)
  })
})

describe('M-QR CobroQrParada', () => {
  it('con efectivo pendiente muestra el botón Cobrar por QR', () => {
    const h = html(parada())
    expect(h).toContain('repartidorCobroQr.boton')
    expect(h).not.toContain('repartidorCobroQr.pagado')
  })

  it('con el QR abierto muestra el enlace, el monto y Cancelar QR (no el botón de crear)', () => {
    const h = html(parada({ cobroQr: { estado: 'ABIERTO', url: 'https://checkout.onvo.example/x', monto: 15000, expiraEn: '2026-12-15T10:15:00' } }))
    expect(h).toContain('href="https://checkout.onvo.example/x"')
    expect(h).toContain('repartidorCobroQr.cancelar')
    expect(h).toContain('repartidorCobroQr.vence')
    expect(h).not.toContain('repartidorCobroQr.boton<')
  })

  it('pagado por QR: dice Pagado, solo entregar, sin botón de cobro', () => {
    const h = html(parada({ cobrarEfectivo: 0, cobroQr: { estado: 'PAGADO' } }))
    expect(h).toContain('repartidorCobroQr.pagado')
    expect(h).not.toContain('repartidorCobroQr.boton')
    expect(h).not.toContain('repartidorCobroQr.cancelar')
  })
})

describe('M-QR textos en es/en/pt', () => {
  it('las mismas claves en los tres idiomas', () => {
    const claves = (o: Record<string, string>) => Object.keys(o).sort()
    expect(claves(en.repartidorCobroQr)).toEqual(claves(es.repartidorCobroQr))
    expect(claves(pt.repartidorCobroQr)).toEqual(claves(es.repartidorCobroQr))
    expect(es.repartidorCobroQr.pagado).toMatch(/Pagado/)
  })
})
