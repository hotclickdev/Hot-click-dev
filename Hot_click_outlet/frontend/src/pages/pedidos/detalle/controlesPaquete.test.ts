import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import type { CompraCliente } from '../comprasCliente'
import type { PedidoCliente } from '../pedidoHelpers'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'es' } }) }))
vi.mock('@/components/comprador/IconoFigma', () => ({ default: () => null }))

const tel = vi.hoisted(() => ({ conWhatsApp: true }))
vi.mock('@/pages/contacto/contactoHelpers', () => ({ WHATSAPP: '50688887777' }))
vi.mock('@/config/soporteTelefono', () => ({
  urlWa: (digitos: string, mensaje?: string) =>
    tel.conWhatsApp && digitos ? `https://wa.me/${digitos}?text=${encodeURIComponent(mensaje ?? '')}` : null,
}))

const { default: AccionesPaquete } = await import('./AccionesPaquete')
const { default: GuiaPaquete } = await import('./GuiaPaquete')

const MIN_H = 'min-h-11'
const SEGUIR = 'misPedidos.paquete.seguir'

const paquete = (extra: Partial<PedidoCliente>): PedidoCliente => ({
  id: 7,
  estadoPedido: 'ENTREGADO',
  numeroPedido: 'PQ-1',
  numeroCompra: 'PQ-1',
  numeroPaquete: 1,
  nombreNegocio: 'Taller Ceiba',
  ...extra,
})

const compra = (paquete_: PedidoCliente): CompraCliente => ({
  clave: 'compra-7',
  numero: 'PQ-1',
  fecha: '2026-12-10T10:00:00',
  paquetes: [paquete_],
})

const acciones = (p: PedidoCliente): string =>
  renderToStaticMarkup(createElement(MemoryRouter, null, createElement(AccionesPaquete, { compra: compra(p), paquete: p })))

const guia = (p: PedidoCliente): string => renderToStaticMarkup(createElement(GuiaPaquete, { paquete: p }))

describe('Guía del paquete: número completo y «Seguir» tocable', () => {
  it('con guía y enlace: el «Seguir» mide 44 px y anuncia el número al lector de pantalla', () => {
    const h = guia({ numeroGuia: 'CR 123456', urlTracking: 'https://rastreo.example/CR%20123456' })
    expect(h).toContain(SEGUIR)
    expect(h).toContain(`aria-label="${SEGUIR} CR 123456"`)
    expect(h).toContain(MIN_H)
    expect(h).toContain('select-all break-all')
    expect(h).not.toContain('truncate')
  })

  it('sin guía muestra el texto pendiente y ningún «Seguir»', () => {
    const h = guia({ estadoPedido: 'PAGADO', numeroGuia: undefined })
    expect(h).not.toContain(SEGUIR)
    expect(h).toContain('misPedidos.paquete.guiaPendiente')
  })

  it('una guía larga se puede seleccionar y no se recorta', () => {
    const h = guia({ numeroGuia: 'CR-LARGA-99887766554433221100' })
    expect(h).toContain('CR-LARGA-99887766554433221100')
    expect(h).toContain('select-all')
  })

  it('pedido entregado muestra la línea «Entregado el…»', () => {
    const p = paquete({ numeroGuia: 'CR 1', fechaEntregaReal: '2026-12-26T10:00:00' })
    expect(guia(p)).toContain('misPedidos.paquete.entregadoEl')
  })
})

describe('Acciones del paquete: botones de 44 px y deshabilitados reales', () => {
  it('entregado: tres acciones habilitadas, el WhatsApp lleva el enlace y todas miden 44 px', () => {
    const h = acciones(paquete({}))
    expect(h).toContain('https://wa.me/50688887777')
    expect(h.match(new RegExp(MIN_H, 'g'))?.length).toBe(3)
    expect(h).toContain('misPedidos.paquete.garantia')
    expect(h).toContain('misPedidos.paquete.opinar')
    expect(h).not.toContain('<button')
  })

  it('sin entregar: Garantía y Opinar son botones disabled, y sin entregar no cambia el WhatsApp', () => {
    const h = acciones(paquete({ estadoPedido: 'EN_PREPARACION' }))
    expect(h).toContain('<button type="button" disabled')
    expect(h.match(/<button type="button" disabled/g)?.length).toBe(2)
    expect(h).toContain('https://wa.me/50688887777')
  })

  it('sin teléfono de WhatsApp el enlace desaparece y quedan las dos acciones', () => {
    tel.conWhatsApp = false
    const h = acciones(paquete({}))
    expect(h).not.toContain('wa.me')
    expect(h.match(new RegExp(MIN_H, 'g'))?.length).toBe(2)
    tel.conWhatsApp = true
  })

  it('la fila envuelve y cada botón guarda un ancho mínimo sin cortar palabras', () => {
    const h = acciones(paquete({}))
    expect(h).toContain('flex-wrap')
    expect(h).toContain('min-w-24')
    expect(h).not.toContain('whitespace-nowrap')
  })
})
