import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'

vi.mock('@/services/api', () => ({ default: { get: () => Promise.resolve({ data: {} }) } }))

import ComprasLista from './ComprasLista'
import type { Compra, LineaCompra } from './crmDatos'
import { etiquetaEstado, tonoEstado } from './crmDatos'

const linea = (sobre: Partial<LineaCompra> = {}): LineaCompra => ({
  productoId: 1,
  nombre: 'Molinillo',
  descripcion: null,
  imagenUrl: null,
  cantidad: 1,
  precioUnitario: 5000,
  subtotal: 5000,
  ...sobre,
})

const compra = (sobre: Partial<Compra> = {}): Compra => ({
  id: 1,
  numeroPedido: 'HC-2026-0001',
  fecha: '2026-12-01',
  estado: 'PAGADO',
  origen: null,
  metodoPago: null,
  total: 5000,
  comprador: { id: 2, nombre: 'Ana' },
  negocio: { id: 3, nombre: 'Café Sur', logoUrl: null },
  lineas: [linea()],
  ...sobre,
})

const html = (c: Compra) => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ComprasLista, { compras: [c] })))

describe('ComprasLista', () => {
  it('cada estado conocido se lee bien escrito', () => {
    expect(etiquetaEstado('PAGADO')).toBe('Pagado')
    expect(etiquetaEstado('EN_PREPARACION')).toBe('En preparación')
    expect(etiquetaEstado('LISTO_RETIRO')).toBe('Listo para retirar')
    expect(etiquetaEstado('ENVIADO')).toBe('Enviado')
    expect(etiquetaEstado('ENTREGADO')).toBe('Entregado')
    expect(etiquetaEstado('CANCELADO')).toBe('Cancelado')
    expect(etiquetaEstado('PENDIENTE')).toBe('Pago pendiente')
    expect(html(compra({ estado: 'EN_PREPARACION' }))).toContain('En preparación')
  })

  it('estado desconocido no rompe y minúsculas o espacios comparan igual', () => {
    expect(etiquetaEstado('ESTADO_RARO')).toBe('Estado raro')
    expect(tonoEstado('ESTADO_RARO')).toBe('neutro')
    expect(etiquetaEstado('en_preparacion')).toBe('En preparación')
    expect(tonoEstado('pagado')).toBe('ok')
    expect(tonoEstado(' pagado ')).toBe('ok')
    expect(tonoEstado('cancelado')).toBe('alerta')
  })

  it('sin dato muestra «—»', () => {
    expect(etiquetaEstado(null)).toBe('—')
    expect(etiquetaEstado(undefined)).toBe('—')
    expect(etiquetaEstado('')).toBe('—')
    expect(tonoEstado(null)).toBe('neutro')
    expect(html(compra({ estado: null }))).toContain('—')
  })

  it('una compra sin líneas no cae y muestra «—»', () => {
    expect(html(compra({ lineas: [] }))).toContain('—')
    const sinCampo = { ...compra(), lineas: undefined } as unknown as Compra
    expect(html(sinCampo)).toContain('—')
  })

  it('el mismo producto dos veces pinta las dos líneas', () => {
    const repetida = compra({ lineas: [linea({ productoId: 9 }), linea({ productoId: 9, imagenUrl: 'https://cdn.hotclick.cr/foto.jpg' })] })
    const salida = html(repetida)
    expect(salida.split('Molinillo').length - 1).toBe(4)
  })

  it('la foto lleva alt vacío y rota se ve el cuadro de «—»', () => {
    const salida = html(compra({ lineas: [linea({ imagenUrl: 'https://cdn.hotclick.cr/foto.jpg' })] }))
    expect(salida).toContain('alt=""')
    expect(salida).toContain('src="https://cdn.hotclick.cr/foto.jpg"')
    expect(html(compra({ lineas: [linea({ imagenUrl: null })] }))).toContain('bg-hc-n-100')
  })

  it('los enlaces de negocio y comprador tienen área amplia en las tarjetas', () => {
    const salida = html(compra())
    expect(salida.split('-my-3').length - 1).toBe(2)
  })
})
