import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'

vi.mock('@/services/api', () => ({ default: { post: vi.fn(() => Promise.resolve({ data: {} })) } }))

import api from '@/services/api'
import es from '@/i18n/locales/es.json'
import CancelarDevolver from '@/pages/pedidos/CancelarDevolver'
import type { PedidoCliente } from '@/pages/pedidos/pedidoHelpers'
import { reembolsoOnvoService } from '@/pages/plataforma/reembolsoOnvo'
import { cuerpoProductoVendedor, type DatosProductoVendedor } from '@/prototipo/compartido/catalogoVendedorApi'
import { puedeIniciarPreparacion } from '@/prototipo/compartido/estadoPedidoVendedor'
import { denormalizeProduct } from '@/services/productService'
import { bloqueadoPorPolitica, claveMotivo, reglaDelProducto } from './politicaDevolucion'

const textos = es.politicaDevolucion

function pintar(paquete: PedidoCliente): string {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(CancelarDevolver, { paquete, numero: 'HC-1' })))
}

describe('política de devoluciones', () => {
  it('regla de la ficha: el personalizado manda y sin dato no se permite', () => {
    expect(reglaDelProducto({ esPersonalizado: true, devolucionEnPreparacion: true })).toBe('personalizado')
    expect(reglaDelProducto({ esPersonalizado: false, devolucionEnPreparacion: true })).toBe('permitida')
    expect(reglaDelProducto({ esPersonalizado: false })).toBe('noPermitida')
  })

  it('cada motivo del servidor tiene texto; uno desconocido usa el general', () => {
    expect(claveMotivo('EN_ENTREGA')).toBe('politicaDevolucion.motivo.entrega')
    expect(claveMotivo('NEGOCIO_NO_PERMITE')).toBe('politicaDevolucion.motivo.negocio')
    expect(claveMotivo('PERSONALIZADO_EN_ELABORACION')).toBe('politicaDevolucion.motivo.personalizado')
    expect(claveMotivo('OTRO')).toBe('politicaDevolucion.motivo.estado')
    expect(claveMotivo(null)).toBe('politicaDevolucion.motivo.estado')
  })

  it('bloqueado: botón deshabilitado con el motivo a la vista', () => {
    const html = pintar({ id: 1, estadoPedido: 'ENVIADO', devolucion: { permitida: false, motivo: 'EN_ENTREGA' } })
    expect(html).toContain('disabled=""')
    expect(html).toContain(textos.motivo.entrega)
  })

  it('permitido: se puede pedir', () => {
    const html = pintar({ id: 1, estadoPedido: 'PAGADO', devolucion: { permitida: true, motivo: null } })
    expect(html).not.toContain('disabled=""')
    expect(html).toContain(textos.pedido.ayuda)
  })

  it('cancelado, en reembolso o sin dato del servidor: no se muestra', () => {
    expect(pintar({ id: 1, estadoPedido: 'CANCELADO', devolucion: { permitida: false, motivo: 'ESTADO_NO_ADMITE' } })).toBe('')
    expect(pintar({ id: 1, estadoPedido: 'REEMBOLSO_PENDIENTE', devolucion: { permitida: false } })).toBe('')
    expect(pintar({ id: 1, estadoPedido: 'PAGADO' })).toBe('')
  })

  it('el formulario del negocio manda la opción; un personalizado nunca la permite', () => {
    const datos: DatosProductoVendedor = {
      nombre: 'Taza', precioCompra: '1000', precioVenta: '2000', descripcion: '', stock: '1', categoria: 'Hogar', devolucionEnPreparacion: true,
    }
    expect(cuerpoProductoVendedor(datos)).toMatchObject({ devolucionEnPreparacion: true })
    expect(cuerpoProductoVendedor({ ...datos, esPersonalizado: true })).toMatchObject({ devolucionEnPreparacion: false })
  })

  it('un formulario que no conoce el campo no lo manda (el servidor conserva el actual)', () => {
    expect(denormalizeProduct({ nombre: 'Taza' })).not.toHaveProperty('devolucionEnPreparacion')
  })

  it('«Empezar a preparar» solo con el pedido pagado y sin preparar', () => {
    expect(['PAGADO', 'confirmado'].every(puedeIniciarPreparacion)).toBe(true)
    expect(['PENDIENTE', 'EN_PREPARACION', 'LISTO_RETIRO', 'ENVIADO', 'CANCELADO', ''].some(puedeIniciarPreparacion)).toBe(false)
    expect(puedeIniciarPreparacion(undefined)).toBe(false)
  })

  it('el admin fuerza con motivo, solo ante un rechazo de esta política', async () => {
    expect(bloqueadoPorPolitica({ response: { data: { data: { codigo: 'DEVOLUCION_EN_ENTREGA' } } } })).toBe(true)
    expect(bloqueadoPorPolitica({ response: { data: { data: { codigo: 'REEMBOLSO_SINPE_MANUAL' } } } })).toBe(false)
    expect(bloqueadoPorPolitica(new Error('red'))).toBe(false)
    await reembolsoOnvoService.forzar('7', '  producto dañado ')
    expect(api.post).toHaveBeenCalledWith('/admin/pedidos/7/reembolso-onvo/forzado', { motivo: 'producto dañado' })
  })
})
