import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import StepRecibo from './StepRecibo'
import { formatMontoPos, type PosVenta } from './posHelpers'
import { limitarDescuentoPos, razonCobroBloqueado } from './cobroPos'
import { reciboConMontoRecibido, resumenReciboPos, textoWhatsappRecibo } from './reciboPos'

/**
 * QA H-46: el ticket de la venta en caja no cuadraba (sin «Descuento», sin «Recibido» ni «Vuelto»).
 * QA H-47: el descuento podía pasar del subtotal y el botón de confirmar se apagaba sin explicar por qué.
 *
 * Venta con la forma real de `POST /api/pos/venta`: el servidor devuelve el pedido guardado (`PosController`
 * → `ResponseDTO.success("Venta registrada", pedido)`) con `descuentoTotal`, `montoImpuesto`, `totalPedido` e ítems;
 * NO devuelve cuánto entregó el cliente, eso lo anota la caja con `reciboConMontoRecibido`.
 */
const PEDIDO_DEL_SERVIDOR: PosVenta = {
  id: 38,
  numeroPedido: 'POS-TEST00000002',
  fechaPedido: '2026-12-11T11:20:00',
  metodoPago: 'EFECTIVO',
  subtotal: 24500,
  descuentoTotal: 500,
  aplicaImpuesto: false,
  montoImpuesto: 0,
  totalPedido: 24000,
  items: [
    { producto: { nombreProducto: 'Camiseta de prueba' }, cantidad: 1, subtotalItem: 15000 },
    { producto: { nombreProducto: 'Gorra de prueba' }, cantidad: 1, subtotalItem: 9500 },
  ],
} as PosVenta

const VENTA = reciboConMontoRecibido(PEDIDO_DEL_SERVIDOR, { metodoPago: 'EFECTIVO', montoRecibido: 30000 })

const ticket = (venta: PosVenta, lng = 'es') =>
  renderToStaticMarkup(
    createElement(
      I18nextProvider,
      { i18n: i18n.cloneInstance({ lng }) },
      createElement(StepRecibo, { venta, userName: 'Cajera', onNueva: () => {} }),
    ),
  )

describe('Ticket de la venta en caja (H-46)', () => {
  it('el resumen suma: líneas − descuento = total, y el vuelto es recibido − total', () => {
    const r = resumenReciboPos(VENTA)
    const lineas = (VENTA.items ?? []).reduce((s, i) => s + (i.subtotalItem ?? 0), 0)
    expect(lineas - r.descuento + r.iva).toBe(r.total)
    expect(r).toEqual({ descuento: 500, iva: 0, total: 24000, recibido: 30000, vuelto: 6000 })
  })

  it('la pantalla «Venta registrada» muestra Descuento, Total, Recibido y Vuelto', () => {
    const html = ticket(VENTA)
    expect(html).toContain('Venta registrada')
    expect(html).toContain('Descuento')
    expect(html).toContain(`-₡${formatMontoPos(500)}`)
    expect(html).toContain('Recibido')
    expect(html).toContain(`₡${formatMontoPos(30000)}`)
    expect(html).toContain('Vuelto')
    expect(html).toContain(`₡${formatMontoPos(6000)}`)
  })

  it('el ticket imprimible es el mismo bloque #pos-ticket y trae esas líneas', () => {
    const html = ticket(VENTA)
    const desdeTicket = html.slice(html.indexOf('id="pos-ticket"'))
    expect(desdeTicket).toContain('Descuento')
    expect(desdeTicket).toContain('Vuelto')
  })

  it.each([['es', 'Descuento', 'Recibido', 'Vuelto'], ['en', 'Discount', 'Received', 'Change'], ['pt', 'Desconto', 'Recebido', 'Troco']])(
    '%s: el ticket muestra las líneas traducidas',
    (lng, descuento, recibido, vuelto) => {
      const html = ticket(VENTA, lng)
      expect(html).toContain(descuento)
      expect(html).toContain(recibido)
      expect(html).toContain(vuelto)
      expect(html).not.toMatch(/pos\.recibo\./)
    },
  )

  it('el texto de WhatsApp trae Descuento, Total, Recibido y Vuelto en ese orden', () => {
    const texto = textoWhatsappRecibo(VENTA, i18n.getFixedT('es'))
    expect(texto).toContain(`Descuento: -₡${formatMontoPos(500)}`)
    expect(texto).toContain(`*Total: ₡${formatMontoPos(24000)}*`)
    expect(texto).toContain(`Recibido: ₡${formatMontoPos(30000)}`)
    expect(texto).toContain(`Vuelto: ₡${formatMontoPos(6000)}`)
    expect(texto.indexOf('Descuento')).toBeLessThan(texto.indexOf('Total'))
    expect(texto.indexOf('Total')).toBeLessThan(texto.indexOf('Recibido'))
    expect(texto.indexOf('Recibido')).toBeLessThan(texto.indexOf('Vuelto'))
  })

  it('con IVA de factura el ticket también suma: líneas − descuento + IVA = total', () => {
    const conIva: PosVenta = { ...VENTA, aplicaImpuesto: true, montoImpuesto: 3120, totalPedido: 27120, montoRecibido: 30000 }
    const r = resumenReciboPos(conIva)
    expect(24500 - r.descuento + r.iva).toBe(r.total)
    expect(ticket(conIva)).toContain(`+₡${formatMontoPos(3120)}`)
    expect(textoWhatsappRecibo(conIva, i18n.getFixedT('es'))).toContain(`IVA: ₡${formatMontoPos(3120)}`)
  })

  it('venta sin descuento ni efectivo anotado (SINPE o tarjeta por QR): el ticket no inventa líneas', () => {
    const qr: PosVenta = { numeroPedido: 'POS-TEST00000003', metodoPago: 'SINPE', totalPedido: 5000, items: [{ nombre: 'Algo', cantidad: 1, subtotalItem: 5000 }] }
    const r = resumenReciboPos(qr)
    expect(r).toEqual({ descuento: 0, iva: 0, total: 5000, recibido: null, vuelto: 0 })
    const html = ticket(qr)
    expect(html).not.toContain('Descuento')
    expect(html).not.toContain('Recibido')
    expect(html).not.toContain('Vuelto')
    expect(textoWhatsappRecibo(qr, i18n.getFixedT('es'))).not.toMatch(/Descuento|Recibido|Vuelto/)
  })

  it('pago exacto: muestra Recibido y Vuelto en ₡0', () => {
    const exacto = reciboConMontoRecibido(PEDIDO_DEL_SERVIDOR, { metodoPago: 'EFECTIVO', montoRecibido: 24000 })
    expect(resumenReciboPos(exacto)).toMatchObject({ recibido: 24000, vuelto: 0 })
  })
})

const RECIBO_SRC = readFileSync(new URL('./StepRecibo.tsx', import.meta.url), 'utf8')
const TOKENS = readFileSync(new URL('../../../styles/hotclick-tokens.css', import.meta.url), 'utf8')

function token(nombre: string, ocurrencia: 'primera' | 'ultima'): string {
  const todas = [...TOKENS.matchAll(new RegExp(`--${nombre}:\\s*(#[0-9A-Fa-f]{6})`, 'g'))]
  const m = ocurrencia === 'primera' ? todas[0] : todas[todas.length - 1]
  if (!m) throw new Error(`Falta el token --${nombre}`)
  return m[1]
}

function luminancia(hex: string): number {
  const canal = (i: number) => {
    const c = Number.parseInt(hex.slice(i, i + 2), 16) / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  }
  return 0.2126 * canal(1) + 0.7152 * canal(3) + 0.0722 * canal(5)
}

function contraste(a: string, b: string): number {
  const [claro, oscuro] = [luminancia(a), luminancia(b)].sort((x, y) => y - x)
  return (claro + 0.05) / (oscuro + 0.05)
}

/** Mezcla un color fijo con opacidad sobre el fondo (los tintes rgba de la tarjeta y del botón). */
function tinte(hex: string, fondo: string, alfa: number): string {
  const c = (h: string, i: number) => Number.parseInt(h.slice(1 + i * 2, 3 + i * 2), 16)
  const mezcla = [0, 1, 2].map(i => Math.round(c(hex, i) * alfa + c(fondo, i) * (1 - alfa)))
  return `#${mezcla.map(v => v.toString(16).padStart(2, '0')).join('')}`
}

const BLANCO = '#FFFFFF'
const SUPERFICIE_OSCURA = '#0C0E12'
const TARJETA_OSCURA = '#14171C'

describe('Contraste del recibo en ambos temas', () => {
  it('no usa verde ni rojo fijos de texto: todo va por var(--hc-success-text) / var(--hc-primary-text)', () => {
    expect(RECIBO_SRC).not.toMatch(/'#34d399'|'#f87171'|'#25d366'/i)
    const html = ticket(VENTA)
    expect(html).not.toContain('#34d399')
    expect(html).not.toContain('#f87171')
    expect(html).not.toContain('#25d366')
    expect(html).toContain('color:var(--hc-success-text)')
    expect(html).toContain('color:var(--hc-primary-text)')
  })

  it('el verde y el rojo del token pasan AA (4,5:1) sobre los fondos reales del recibo, en claro y en oscuro', () => {
    const verdeClaro = token('hc-success-text', 'primera') // #107142
    const rojoClaro = token('hc-red-600', 'primera') // #D02A23
    const blanco = BLANCO
    expect(contraste(verdeClaro, blanco)).toBeGreaterThanOrEqual(4.5)
    expect(contraste(verdeClaro, tinte('#34D399', blanco, 0.15))).toBeGreaterThanOrEqual(4.5)
    expect(contraste(verdeClaro, tinte('#25D366', blanco, 0.12))).toBeGreaterThanOrEqual(4.5)
    expect(contraste(rojoClaro, blanco)).toBeGreaterThanOrEqual(4.5)
    const verdeOscuro = token('hc-success-text', 'ultima') // #3DCB82
    const rojoOscuro = token('hc-primary-text', 'ultima') // #F0524A
    for (const fondo of [SUPERFICIE_OSCURA, TARJETA_OSCURA]) {
      expect(contraste(verdeOscuro, fondo)).toBeGreaterThanOrEqual(4.5)
      expect(contraste(verdeOscuro, tinte('#34D399', fondo, 0.15))).toBeGreaterThanOrEqual(4.5)
      expect(contraste(verdeOscuro, tinte('#25D366', fondo, 0.12))).toBeGreaterThanOrEqual(4.5)
      expect(contraste(rojoOscuro, fondo)).toBeGreaterThanOrEqual(4.5)
    }
  })
})

describe('Descuento de la caja (H-47)', () => {
  it('no pasa del subtotal: ₡30.000 sobre ₡24.500 queda en ₡24.500', () => {
    expect(limitarDescuentoPos(30000, 24500)).toBe(24500)
  })

  it('valores normales, negativos y raros', () => {
    expect(limitarDescuentoPos(500, 24500)).toBe(500)
    expect(limitarDescuentoPos(24500, 24500)).toBe(24500)
    expect(limitarDescuentoPos(-5, 24500)).toBe(0)
    expect(limitarDescuentoPos(Number.NaN, 24500)).toBe(0)
    expect(limitarDescuentoPos(100, 0)).toBe(0)
    expect(limitarDescuentoPos(12.9, 24500)).toBe(12)
  })
})

describe('Botón «Confirmar cobro» apagado: dice por qué (H-47)', () => {
  it('efectivo sin monto recibido pide anotarlo', () => {
    expect(razonCobroBloqueado({ metodo: 'EFECTIVO', total: 24000, recibidoNum: 0 })).toBe('ingresaRecibido')
  })

  it('efectivo con monto que no alcanza lo dice', () => {
    expect(razonCobroBloqueado({ metodo: 'EFECTIVO', total: 24000, recibidoNum: 20000 })).toBe('recibidoInsuficiente')
  })

  it('total ₡0 (el descuento cubre todo) explica que no hay nada que cobrar', () => {
    expect(razonCobroBloqueado({ metodo: 'EFECTIVO', total: 0, recibidoNum: 0 })).toBe('totalCero')
  })

  it('si se puede cobrar, o el aviso es de otro tipo, no hay razón', () => {
    expect(razonCobroBloqueado({ metodo: 'EFECTIVO', total: 24000, recibidoNum: 24000 })).toBeNull()
    expect(razonCobroBloqueado({ metodo: 'EFECTIVO', total: 24000, recibidoNum: 0, cotizacionPendiente: true })).toBeNull()
    expect(razonCobroBloqueado({ metodo: 'SINPE', total: 24000, recibidoNum: 0 })).toBeNull()
  })

  it.each(['es', 'en', 'pt'])('%s: las tres razones y el aviso del tope tienen texto', (lng) => {
    for (const clave of ['pos.cobro.razon.totalCero', 'pos.cobro.razon.ingresaRecibido', 'pos.cobro.razon.recibidoInsuficiente']) {
      const texto = i18n.t(clave, { lng })
      expect(texto, `${lng} ${clave}`).not.toBe(clave)
      expect(texto.length).toBeGreaterThan(15)
    }
    expect(i18n.t('pos.venta.descuentoTope', { lng, max: '24.500' })).toContain('24.500')
  })
})
