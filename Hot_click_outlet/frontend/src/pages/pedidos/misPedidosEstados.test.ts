import { afterEach, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { AxiosError, type AxiosAdapter } from 'axios'
import api from '@/services/api'
import i18n from '@/i18n'
import { cargarHistorialComprador } from './historialComprador'
import DetallePedidoComprador from './DetallePedidoComprador'
import { filtrarPedidos, mostrarPieAcciones, nombreTienda, pedidoPorNumero, pedidosDelComprador } from './pedidoVistaHelpers'
import { vistaMisPedidos } from './vistaMisPedidos'
import type { PedidoCliente } from './pedidoHelpers'

/**
 * QA C-08, C-09, C-11 y C-26 («Mis pedidos» del comprador). Los pedidos pasan por el interceptor real de
 * `services/api.ts`: el servidor responde `GET /api/pedidos/usuario/{id}` con `ResponseDTO.success(…, Page)` y cada
 * fila trae el negocio en `nombreNegocio` (no en `nombreEmpresa`; el `empresaNombre` del producto llega `null`).
 */
const fila = (numero: string, estadoPedido: string, id: number): PedidoCliente => ({
  id,
  numeroPedido: numero,
  fechaPedido: '2026-12-10T10:00:00',
  estadoPedido,
  totalPedido: 8200,
  costoEnvio: 4000,
  nombreNegocio: 'PRUEBA QA PyME',
  items: [{ cantidad: 1, nombreProducto: 'Galletas caseras', subtotalItem: 4200, producto: {} }],
})

const FILAS = [
  fila('PQAC-01', 'PENDIENTE', 101),
  fila('PQAC-02', 'PAGADO', 102),
  fila('PQAC-05', 'ENTREGADO', 105),
  fila('PQAC-06', 'CANCELADO', 106),
]

const servidor = (content: PedidoCliente[]): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: 'Pedidos obtenidos', data: { content, totalPages: 1, totalElements: content.length, number: 0, size: 50 } },
  headers: {},
  config,
})

const sinRed: AxiosAdapter = (config) => Promise.reject(new AxiosError('Network Error', AxiosError.ERR_NETWORK, config))

afterEach(() => { delete api.defaults.adapter })

async function pedidosReales() {
  api.defaults.adapter = servidor(FILAS)
  return pedidosDelComprador(await cargarHistorialComprador(7))
}

async function detalleHtml(numero: string) {
  const pedido = pedidoPorNumero(await pedidosReales(), numero)
  if (!pedido) throw new Error(`sin pedido ${numero}`)
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(DetallePedidoComprador, { pedido })))
}

const preparando = () => i18n.t('pedidoDetalle.guiaPendiente', { tienda: 'PRUEBA QA PyME' })

describe('C-08: el detalle no dice «preparando» si el paquete está cancelado o sin pago', () => {
  it('cancelado → «Este paquete se canceló»', async () => {
    const html = await detalleHtml('PQAC-06')
    expect(html).toContain(i18n.t('misPedidos.paquete.cancelado'))
    expect(html).not.toContain(preparando())
  })

  it('pago pendiente → «estamos confirmando tu pago»', async () => {
    const html = await detalleHtml('PQAC-01')
    expect(html).toContain(i18n.t('misPedidos.paquete.pagoPendiente'))
    expect(html).not.toContain(preparando())
  })

  it('pagado y sin guía sigue diciendo que la tienda lo prepara', async () => {
    expect(await detalleHtml('PQAC-02')).toContain(preparando())
  })
})

describe('C-09: nombre del negocio desde `nombreNegocio`', () => {
  it('el paquete muestra el negocio, no «Tienda»', async () => {
    const html = await detalleHtml('PQAC-02')
    expect(html).toContain('PRUEBA QA PyME')
    expect(html).not.toContain(`>${i18n.t('pedidoDetalle.tiendaSinNombre')}<`)
  })

  it('nombreTienda lee nombreNegocio y deja los demás campos de respaldo', () => {
    expect(nombreTienda(FILAS[0])).toBe('PRUEBA QA PyME')
    expect(nombreTienda({ nombreNegocio: '  ', nombreEmpresa: 'Otra' })).toBe('Otra')
    expect(nombreTienda({})).toBeNull()
  })
})

describe('C-11: pie de garantía y filtros', () => {
  it('el pie solo sale si queda un paquete por entregar', async () => {
    const pie = i18n.t('pedidoDetalle.pie')
    expect(await detalleHtml('PQAC-05')).not.toContain(pie)
    expect(await detalleHtml('PQAC-06')).not.toContain(pie)
    expect(await detalleHtml('PQAC-02')).toContain(pie)
    expect(mostrarPieAcciones([FILAS[2], FILAS[1]])).toBe(true)
  })

  it('un pedido con pago pendiente aparece en «En preparación», no solo en «Todos»', async () => {
    const numeros = filtrarPedidos(await pedidosReales(), 'enPreparacion').map((p) => p.numero)
    expect(numeros).toContain('PQAC-01')
  })
})

describe('C-26: sin red, «Mis pedidos» no dice que no hay pedidos', () => {
  it('la carga real rechaza con un error de red y la vista es «sin conexión»', async () => {
    api.defaults.adapter = sinRed
    const error = await cargarHistorialComprador(7).then(() => null, (e: unknown) => e)
    expect(error).not.toBeNull()
    const enLinea = { onLine: true }
    expect(vistaMisPedidos({ cargando: false, error, cantidad: 0, numeroDetalle: null, hayDetalle: false }, enLinea)).toBe('sinConexion')
    expect(vistaMisPedidos({ cargando: false, error, cantidad: 0, numeroDetalle: 'PQAC-01', hayDetalle: false }, enLinea)).toBe('sinConexion')
  })

  it('un error del servidor muestra error con Reintentar, nunca la lista vacía ni «no encontramos»', () => {
    const error = new AxiosError('fallo', AxiosError.ERR_BAD_RESPONSE, undefined, undefined, { status: 500 } as never)
    const enLinea = { onLine: true }
    expect(vistaMisPedidos({ cargando: false, error, cantidad: 0, numeroDetalle: null, hayDetalle: false }, enLinea)).toBe('error')
    expect(vistaMisPedidos({ cargando: false, error, cantidad: 0, numeroDetalle: 'X', hayDetalle: false }, enLinea)).toBe('error')
  })

  it('sin error sigue igual: vacío, lista, detalle o no encontrado', () => {
    const base = { cargando: false, error: null, numeroDetalle: null, hayDetalle: false }
    expect(vistaMisPedidos({ ...base, cantidad: 0 })).toBe('vacio')
    expect(vistaMisPedidos({ ...base, cantidad: 3 })).toBe('lista')
    expect(vistaMisPedidos({ ...base, cantidad: 3, numeroDetalle: 'A', hayDetalle: true })).toBe('detalle')
    expect(vistaMisPedidos({ ...base, cantidad: 3, numeroDetalle: 'A' })).toBe('noEncontrado')
  })
})
