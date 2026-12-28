import { afterEach, describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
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

const HISTORIAL_SRC = readFileSync(new URL('./AdminPOSHistorial.tsx', import.meta.url), 'utf8')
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

describe('Contraste del historial de caja en ambos temas', () => {
  it('no usa verde ni rojo fijos de texto y los filtros declaran aria-pressed', () => {
    expect(HISTORIAL_SRC).not.toMatch(/'#34d399'|'#f87171'/i)
    expect(HISTORIAL_SRC).toContain("'var(--hc-success-text)'")
    expect(HISTORIAL_SRC).toContain("'var(--hc-primary-text)'")
    expect(HISTORIAL_SRC).toContain('aria-pressed={filtro === f.key}')
  })

  it('el verde y el rojo del token pasan AA (4,5:1) sobre las superficies del panel, en claro y en oscuro', () => {
    for (const fondoClaro of ['#FFFFFF', '#F8F9FB']) {
      expect(contraste(token('hc-success-text', 'primera'), fondoClaro)).toBeGreaterThanOrEqual(4.5)
      expect(contraste(token('hc-red-600', 'primera'), fondoClaro)).toBeGreaterThanOrEqual(4.5)
    }
    for (const fondoOscuro of ['#0C0E12', '#14171C']) {
      expect(contraste(token('hc-success-text', 'ultima'), fondoOscuro)).toBeGreaterThanOrEqual(4.5)
      expect(contraste(token('hc-primary-text', 'ultima'), fondoOscuro)).toBeGreaterThanOrEqual(4.5)
    }
  })
})
