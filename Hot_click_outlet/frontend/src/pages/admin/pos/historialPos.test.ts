import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { posService } from '@/services/posService'
import { listaVentasPos } from '@/pages/admin/sistema-ventas/ventasPedidosHelpers'
import { filtrarPos, kpisPos } from '@/pages/admin/reportes/reportesHelpers'
import { filasHistorialPos } from './historialPos'

/**
 * QA H-23: el «Historial POS» del vendedor salía siempre vacío aunque la venta existía.
 *
 * Forma real de `GET /api/pos/historial`: `PosController` responde `ResponseDTO.success("OK", lista)` y la lista
 * son los mapas que arma `PosVentaService.aFilaHistorial` (id, numeroPedido, fechaPedido ISO, metodoPago,
 * totalPedido, descuentoTotal, usuarioFinal {nombre}|null, items [{producto {nombreProducto}|null, cantidad,
 * subtotalItem}]). El interceptor de `services/api.ts` desenvuelve `data`, así que las pantallas reciben la lista.
 */
const FILA_REAL = {
  id: 38,
  numeroPedido: 'POS-TEST00000001',
  fechaPedido: '2026-12-11T10:15:30.123456',
  metodoPago: 'EFECTIVO',
  totalPedido: 19000,
  descuentoTotal: 0,
  usuarioFinal: { nombre: 'Cliente mostrador' },
  items: [{ producto: { nombreProducto: 'Camiseta de prueba' }, cantidad: 2, subtotalItem: 19000 }],
}

const RESPUESTA_SERVIDOR = { success: true, message: 'OK', data: [FILA_REAL], timestamp: '2026-12-11T10:16:00' }

function servidorResponde(cuerpo: unknown): AxiosAdapter {
  return (config) => Promise.resolve({ status: 200, statusText: 'OK', data: cuerpo, headers: {}, config })
}

afterEach(() => { delete api.defaults.adapter })

describe('Historial POS con la respuesta real del servidor (QA H-23)', () => {
  it('el interceptor entrega la lista de ventas, sin el envoltorio', async () => {
    api.defaults.adapter = servidorResponde(RESPUESTA_SERVIDOR)
    const res = await posService.historial()
    expect(Array.isArray(res)).toBe(true)
    expect(res).toHaveLength(1)
  })

  it('AdminPOSHistorial: muestra la venta que devuelve el servidor', async () => {
    api.defaults.adapter = servidorResponde(RESPUESTA_SERVIDOR)
    const ventas = filasHistorialPos(await posService.historial())
    expect(ventas).toHaveLength(1)
    expect(ventas[0].numeroPedido).toBe('POS-TEST00000001')
    expect(ventas[0].usuarioFinal?.nombre).toBe('Cliente mostrador')
    expect(ventas[0].items?.[0].producto?.nombreProducto).toBe('Camiseta de prueba')
  })

  it('Ventas del sistema (VentasTab): lista la misma venta', async () => {
    api.defaults.adapter = servidorResponde(RESPUESTA_SERVIDOR)
    const ventas = listaVentasPos(await posService.historial())
    expect(ventas.map((v) => v.numeroPedido)).toEqual(['POS-TEST00000001'])
  })

  it('Reportes, pestaña POS: el total y las transacciones cuentan la venta', async () => {
    api.defaults.adapter = servidorResponde(RESPUESTA_SERVIDOR)
    const filas = filasHistorialPos<unknown>(await posService.historial())
    const { posTotal, posTx, posTicket } = kpisPos(filtrarPos(filas, '', ''))
    expect({ posTotal, posTx, posTicket }).toEqual({ posTotal: 19000, posTx: 1, posTicket: 19000 })
  })

  it('un negocio sin ventas POS recibe la lista vacía y no falla', async () => {
    api.defaults.adapter = servidorResponde({ success: true, message: 'OK', data: [], timestamp: 't' })
    expect(filasHistorialPos(await posService.historial())).toEqual([])
  })
})

describe('filasHistorialPos tolera otras formas', () => {
  it('acepta el envoltorio sin desenvolver y descarta lo que no es lista', () => {
    expect(filasHistorialPos(RESPUESTA_SERVIDOR)).toEqual([FILA_REAL])
    expect(filasHistorialPos([FILA_REAL])).toEqual([FILA_REAL])
    expect(filasHistorialPos(null)).toEqual([])
    expect(filasHistorialPos(undefined)).toEqual([])
    expect(filasHistorialPos({ success: false, data: null })).toEqual([])
    expect(filasHistorialPos('nada')).toEqual([])
  })
})
