import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'

/**
 * US-01: el precio que escribía el cajero no era el que se registraba (el servidor usa el de catálogo).
 * US-02: el descuento no llegaba al cobro por QR y al cliente se le cobraba completo.
 */
const crearQrSesion = vi.fn<(dto: unknown) => Promise<object>>(async () => ({ token: 't', total: 9000, metodoPago: 'SINPE' }))
const showToast = vi.fn()

vi.mock('@/services/posService', () => ({ posService: { crearQrSesion: (dto: unknown) => crearQrSesion(dto) } }))
vi.mock('@/services/crmService', () => ({ crmService: {} }))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => Object.assign(vi.fn(), { showToast }) }))
vi.mock('react-router-dom', () => ({ useNavigate: () => vi.fn() }))
vi.mock('@/app/useRutaPanel', () => ({ default: () => '/pyme' }))
vi.mock('@/store/authStore', () => ({ default: (sel: (s: object) => unknown) => sel({ userName: 'Caja', userRole: 'EMPRENDEDOR' }) }))
vi.mock('@/store/posStore', () => ({ default: () => ({ bodegaId: 1 }) }))
vi.mock('@/components/pos/POSProductSearch', () => ({ default: () => null }))
vi.mock('./ClienteSelector', () => ({ default: () => null }))

const { default: CartItem } = await import('./CartItem')
const { default: StepVenta } = await import('./StepVenta')
const { default: StepCobro } = await import('./StepCobro')
const { useAdminPOS } = await import('./useAdminPOS')

const AVISO = 'Con descuento, cobrá en efectivo o datáfono.'
const ITEM = { id: 1, nombre: 'Camisa', imagen: null, precio: 10000, stockActual: 5, cantidad: 1 }
const nada = () => {}

const html = (el: ReactElement, lng = 'es') =>
  renderToStaticMarkup(createElement(I18nextProvider, { i18n: i18n.cloneInstance({ lng }) }, el))

const botones = (salida: string) => [...salida.matchAll(/<button[^>]*>.*?<\/button>/gs)].map((m) => m[0])
const boton = (salida: string, texto: string) => botones(salida).find((b) => b.includes(texto)) ?? ''
const apagado = (b: string) => /<button[^>]*\sdisabled=""/.test(b)

describe('US-01: el cajero no edita el precio', () => {
  it('el precio del catálogo se muestra como texto: el único campo de la línea es la cantidad', () => {
    const salida = html(createElement(CartItem, { item: ITEM, onSetCantidad: nada, onRemove: nada }))
    const campos = salida.match(/<input[^>]*>/g) ?? []
    expect(campos).toHaveLength(1)
    expect(campos[0]).toContain('data-pos-qty')
    expect(salida).toContain('₡10')
  })
})

const venta = (descuento: number) =>
  createElement(StepVenta, {
    cartItems: [ITEM], descuento, subtotal: 10000, total: 10000 - descuento,
    onAdd: nada, onSetCantidad: nada, onRemove: nada, onSetDescuento: nada, onNueva: nada,
    onCobrar: nada, onQrCliente: nada, loadingQr: false, cliente: null, onSetCliente: nada,
  })

const cobro = (descuento: number) =>
  createElement(StepCobro, {
    total: 10000 - descuento, cartItems: [ITEM], descuento, onBack: nada, onConfirmar: nada, loading: false,
  })

describe('US-02: con descuento no se cobra por QR', () => {
  it('venta: el botón de QR se apaga y dice qué hacer', () => {
    const salida = html(venta(1000))
    expect(apagado(boton(salida, 'QR pago con tarjeta'))).toBe(true)
    expect(salida).toContain(AVISO)
  })

  it('venta: sin descuento el QR sigue igual', () => {
    const salida = html(venta(0))
    expect(apagado(boton(salida, 'QR pago con tarjeta'))).toBe(false)
    expect(salida).not.toContain(AVISO)
  })

  it('cobro: SINPE y Tarjeta apagados, efectivo disponible y el aviso visible', () => {
    const salida = html(cobro(1000))
    expect(apagado(boton(salida, '>SINPE<'))).toBe(true)
    expect(apagado(boton(salida, '>Tarjeta<'))).toBe(true)
    expect(apagado(boton(salida, '>Efectivo<'))).toBe(false)
    expect(salida).toContain(AVISO)
  })

  it('cobro: sin descuento los tres métodos quedan disponibles', () => {
    const salida = html(cobro(0))
    for (const m of ['>Efectivo<', '>SINPE<', '>Tarjeta<']) expect(apagado(boton(salida, m))).toBe(false)
    expect(salida).not.toContain(AVISO)
  })

  it('el aviso existe en inglés y portugués', () => {
    expect(html(cobro(1000), 'en')).toContain('With a discount, charge in cash or on your card terminal.')
    expect(html(cobro(1000), 'pt')).toContain('Com desconto, cobre em dinheiro ou na maquininha.')
  })
})

/** Corre el hook en un render de servidor: React repite el render con el estado nuevo hasta que queda listo. */
function cajaConCarrito(descuento: number) {
  let pos!: ReturnType<typeof useAdminPOS>
  function Sonda() {
    pos = useAdminPOS()
    if (pos.cartItems.length === 0) {
      pos.agregarProducto({ id: 1, nombre: 'Camisa', precioVenta: 10000, stockActual: 5 })
      pos.setDescuento(descuento)
    }
    return null
  }
  html(createElement(Sonda))
  return pos
}

describe('US-02: la caja no pide el QR si hay descuento', () => {
  beforeEach(() => {
    crearQrSesion.mockClear()
    showToast.mockClear()
  })

  it.each(['SINPE', 'TARJETA'])('cobro %s con descuento: no llama al servidor y avisa', async (metodoPago) => {
    const pos = cajaConCarrito(1000)
    expect(pos.descuento).toBe(1000)
    await pos.handleConfirmarPago({ metodoPago, montoRecibido: null })
    await pos.handleQrCliente()
    expect(crearQrSesion).not.toHaveBeenCalled()
    expect(showToast).toHaveBeenCalledWith(expect.any(String), 'warning')
  })

  it('sin descuento pide el QR y le declara al servidor descuentoGlobal 0', async () => {
    const pos = cajaConCarrito(0)
    await pos.handleConfirmarPago({ metodoPago: 'SINPE', montoRecibido: null })
    expect(crearQrSesion).toHaveBeenCalledWith(expect.objectContaining({ descuentoGlobal: 0 }))
  })
})
