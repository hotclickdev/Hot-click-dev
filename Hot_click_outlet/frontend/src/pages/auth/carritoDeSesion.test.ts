import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { AxiosAdapter } from 'axios'
import { abandonedCartService } from '@/services/abandonedCartService'
import api from '@/services/api'
import { carritoDeSesion } from './carritoDeSesion'

/**
 * QA C-12: `GET /cart/abandoned/session/{id}` responde 200 con `data: null` cuando no hay carrito (antes 404).
 * La respuesta pasa por el interceptor real de `services/api.ts`, con el cuerpo tal como lo arma
 * `CarritoAbandonadoController.porSession` (`ResponseDTO.success(mensaje, datos)`).
 */
const servidor = (mensaje: string, datos: unknown): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: mensaje, data: datos, timestamp: '2026-12-12T10:58:00' },
  headers: {},
  config,
})

/** El entorno de pruebas es Node: `getOrCreateSessionId` necesita un `localStorage` en memoria. */
beforeEach(() => {
  const guardado = new Map<string, string>()
  vi.stubGlobal('localStorage', {
    getItem: (k: string) => guardado.get(k) ?? null,
    setItem: (k: string, v: string) => { guardado.set(k, v) },
    removeItem: (k: string) => { guardado.delete(k) },
  })
})

afterEach(() => {
  delete api.defaults.adapter
  vi.unstubAllGlobals()
})

describe('C-12: carrito guardado de la sesión tras login o registro', () => {
  it('sin carrito (200, data null) no ofrece recuperar nada', async () => {
    api.defaults.adapter = servidor('sin carrito', null)
    const { data } = await abandonedCartService.getAbandonedCartBySession()
    expect(carritoDeSesion(data)).toBeNull()
  })

  it('con carrito devuelve id e items (antes el registro lo perdía al leer data.items)', async () => {
    api.defaults.adapter = servidor('ok', { id: 7, items: [{ productoId: 84, cantidad: 2, nombre: 'Taza', precio: 5100 }] })
    const { data } = await abandonedCartService.getAbandonedCartBySession()
    expect(carritoDeSesion(data)).toEqual({ id: 7, items: [{ productoId: 84, cantidad: 2, nombre: 'Taza', precio: 5100 }] })
  })

  it('un carrito sin productos no se ofrece', async () => {
    api.defaults.adapter = servidor('ok', { id: 7, items: [] })
    const { data } = await abandonedCartService.getAbandonedCartBySession()
    expect(carritoDeSesion(data)).toBeNull()
  })
})
