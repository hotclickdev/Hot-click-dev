import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios'
import api from '@/services/api'
import { garantiaService } from '@/services/garantiaService'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import {
  CLASE_CHIP_GARANTIA, ESTADOS_GARANTIA, estadoGarantia, etiquetaPedidoGarantia, garantiasAbiertas, listaGarantias,
  type SolicitudGarantiaItem,
} from './garantiasHelpers'

const llamadas: InternalAxiosRequestConfig[] = []
function responder(cuerpo: unknown): AxiosAdapter {
  return (config) => {
    llamadas.push(config)
    return Promise.resolve({ status: 200, statusText: '', data: cuerpo, headers: {}, config })
  }
}
afterEach(() => { delete api.defaults.adapter; llamadas.length = 0 })

const g = (estado: string, extra: Partial<SolicitudGarantiaItem> = {}): SolicitudGarantiaItem => ({ id: estado, estado, ...extra })

describe('S-025 garantías: helpers', () => {
  it('estado desconocido o vacío cae en PENDIENTE', () => {
    expect(estadoGarantia(undefined)).toBe('PENDIENTE')
    expect(estadoGarantia('LO_QUE_SEA')).toBe('PENDIENTE')
    expect(estadoGarantia('RESUELTA')).toBe('RESUELTA')
  })

  it('cada estado tiene chip con tokens de marca hc-', () => {
    for (const e of ESTADOS_GARANTIA) expect(CLASE_CHIP_GARANTIA[e]).toMatch(/^bg-hc-\S+ text-hc-\S+$/)
  })

  it('abiertas excluye rechazadas y resueltas', () => {
    expect(garantiasAbiertas([g('PENDIENTE'), g('EN_REVISION'), g('APROBADA'), g('RECHAZADA'), g('RESUELTA')])).toBe(3)
  })

  it('lista acepta el arreglo directo o el sobre { data }', () => {
    expect(listaGarantias([g('PENDIENTE')])).toHaveLength(1)
    expect(listaGarantias({ success: true, data: [g('PENDIENTE'), g('APROBADA')] })).toHaveLength(2)
    expect(listaGarantias(null)).toEqual([])
    expect(listaGarantias({ data: 'x' })).toEqual([])
  })

  it('etiqueta del pedido: número legible, si no el id, y vacío sin pedido', () => {
    expect(etiquetaPedidoGarantia(g('PENDIENTE', { numeroPedido: 'HC-77', pedidoId: 77 }))).toBe('HC-77')
    expect(etiquetaPedidoGarantia(g('PENDIENTE', { pedidoId: 77 }))).toBe('#77')
    expect(etiquetaPedidoGarantia(g('PENDIENTE'))).toBe('')
  })

  it('los textos de cada estado existen en es, en y pt', () => {
    for (const locale of [es, en, pt]) {
      const bloque = (locale as { garantiaSolicitudes: { estado: Record<string, string> } }).garantiaSolicitudes
      for (const e of ESTADOS_GARANTIA) expect(bloque.estado[e]).toBeTruthy()
    }
  })
})

describe('S-025 garantías: servicio', () => {
  it('el comprador lee sus garantías del endpoint propio, no del de búsquedas', async () => {
    api.defaults.adapter = responder({ success: true, data: [g('PENDIENTE')] })
    const r = await garantiaService.misSolicitudes()
    expect(llamadas[0].url).toBe('/garantias/solicitudes/mis-solicitudes')
    expect(listaGarantias(r.data)).toHaveLength(1)
  })

  it('el negocio lista y cambia el estado con nota', async () => {
    api.defaults.adapter = responder({ success: true, data: null })
    await garantiaService.listarTodas()
    await garantiaService.cambiarEstado(9, 'EN_REVISION', 'Lo revisamos')
    expect(llamadas[0].url).toBe('/garantias/solicitudes')
    expect(llamadas[1].method).toBe('put')
    expect(llamadas[1].url).toBe('/garantias/solicitudes/9/estado')
    expect(JSON.parse(String(llamadas[1].data))).toEqual({ estado: 'EN_REVISION', notasAdmin: 'Lo revisamos' })
  })
})
