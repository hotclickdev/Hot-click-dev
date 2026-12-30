import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'
import { createElement, Fragment, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'

/**
 * La hoja de la factura en celular (TicketDrawer, <768 px) se usa con teclado y lector de pantalla:
 * abre como diálogo con el foco atrapado dentro, cierra con Escape y el campo de descuento
 * se anuncia con su nombre visible.
 */
vi.mock('@/components/pos/POSProductSearch', () => ({ default: () => null }))
vi.mock('./ClienteSelector', () => ({ default: () => null }))

const { default: StepVenta, TicketDrawer, TotalesTicket } = await import('./StepVenta')

const ITEM = { id: 1, nombre: 'Camisa', imagen: null, precio: 10000, stockActual: 5, cantidad: 1 }
const nada = () => {}
const propsHoja = {
  cartItems: [ITEM], numItems: 1, descuento: 0, subtotal: 10000, total: 10000,
  onAdd: nada, onSetCantidad: nada, onRemove: nada, onSetDescuento: nada, onNueva: nada,
  onCobrar: nada, onQrCliente: nada, loadingQr: false, cliente: null, onSetCliente: nada,
}

const html = (el: ReactElement) =>
  renderToStaticMarkup(createElement(I18nextProvider, { i18n: i18n.cloneInstance({ lng: 'es' }) }, el))

const hoja = () => html(createElement(TicketDrawer, { ...propsHoja, onClose: nada }))
const panel = () => html(createElement(StepVenta, { ...propsHoja, onCobrar: nada }))

describe('la hoja de la factura es un diálogo con foco', () => {
  it('abre con role dialog, aria-modal y su nombre accesible', () => {
    const salida = hoja()
    expect(salida).toContain('role="dialog"')
    expect(salida).toContain('aria-modal="true"')
    expect(salida).toContain('aria-label="Factura"')
  })

  it('los botones «Cerrar» y «Limpiar» de la hoja miden al menos 44 px de alto', () => {
    const salida = hoja()
    const botones = [...salida.matchAll(/<button[^>]*>.*?<\/button>/gs)].map((m) => m[0])
    expect(botones.find((b) => b.includes('>Cerrar<'))).toMatch(/class="[^"]*min-h-11/)
    expect(botones.find((b) => b.includes('Limpiar factura'))).toMatch(/class="[^"]*min-h-11/)
  })
})

describe('el descuento se anuncia con su nombre', () => {
  it('el campo se une al texto visible con aria-labelledby', () => {
    const salida = panel()
    const campo = salida.match(/<input[^>]*aria-labelledby="([^"]*)"[^>]*>/)
    expect(campo).toBeTruthy()
    const id = campo?.[1] ?? ''
    expect(salida).toMatch(new RegExp(`<span id="${id}"[^>]*>Descuento ₡</span>`))
  })

  it('cada bloque de totales usa su propio id (el bloque puede aparecer más de una vez)', () => {
    const salida = html(
      createElement(Fragment, null,
        createElement(TotalesTicket, propsHoja),
        createElement(TotalesTicket, propsHoja),
      ),
    )
    const ids = [...salida.matchAll(/<input[^>]*aria-labelledby="([^"]*)"/g)].map((m) => m[1])
    expect(ids.length).toBe(2)
    expect(new Set(ids).size).toBe(2)
  })
})

describe('cableado del trampa de foco y de Escape', () => {
  const fuente = readFileSync(new URL('./StepVenta.tsx', import.meta.url), 'utf8')
  const gancho = readFileSync(new URL('../../../hooks/useFocusTrap.ts', import.meta.url), 'utf8')

  it('el panel de la hoja usa useFocusTrap, que devuelve el foco al cerrar', () => {
    expect(fuente).toContain('useFocusTrap(panelRef, true)')
    expect(fuente).toContain('ref={panelRef}')
    expect(gancho).toContain('previoActivo?.isConnected')
  })

  it('Escape llama a onClose y la escucha se retira al desmontar', () => {
    expect(fuente).toContain("e.key === 'Escape'")
    const puestas = fuente.match(/document\.addEventListener\('keydown', onKey\)/g) ?? []
    const retiradas = fuente.match(/document\.removeEventListener\('keydown', onKey\)/g) ?? []
    expect(retiradas.length).toBeGreaterThanOrEqual(puestas.length)
  })

  it('el campo de descuento conserva aria-describedby del aviso', () => {
    expect(fuente).toContain("aria-describedby={descuentoExcedido ? 'pos-descuento-aviso' : undefined}")
    expect(fuente).toContain('aria-labelledby={idDescuento}')
  })
})
