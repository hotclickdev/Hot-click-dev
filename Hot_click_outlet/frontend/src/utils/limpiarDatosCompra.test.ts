import { beforeEach, describe, expect, it, vi } from 'vitest'
import { instalarStorageEnMemoria } from '@/test-utils/storageEnMemoria'

async function cargar() {
  const { local, sesion } = instalarStorageEnMemoria()
  vi.resetModules()
  const { limpiarDatosCompra } = await import('./limpiarDatosCompra')
  const tienda = (await import('@/store/tiendaStore')).default
  return { limpiarDatosCompra, tienda, local, sesion }
}

describe('limpiarDatosCompra', () => {
  beforeEach(() => { vi.unstubAllGlobals() })

  it('borra sesion de carrito abandonado, carritos y historiales del asesor', async () => {
    const { limpiarDatosCompra, local, sesion } = await cargar()
    ;['hc-session-id', 'hc-abandoned-sent-ts', 'hotclick-cart', 'tienda-carrito', 'hc-cart-email',
      'hc-chat-msgs-ficha-1', 'hotclick_chat_mitienda', 'otra-clave'].forEach((k) => local.setItem(k, 'x'))
    ;['hc-chat-msgs-hotclick', 'hc-ultimo-pedido', 'hc-cancel-token:9'].forEach((k) => sesion.setItem(k, 'x'))
    limpiarDatosCompra()
    expect(local.length).toBe(1)
    expect(local.getItem('otra-clave')).toBe('x')
    expect(sesion.length).toBe(0)
  })

  it('conserva la tienda aislada (slug) y solo vacia su carrito', async () => {
    const { limpiarDatosCompra, tienda } = await cargar()
    tienda.setState({ slug: 'mitienda', carrito: [{ id: 1 } as never] })
    limpiarDatosCompra()
    expect(tienda.getState().slug).toBe('mitienda')
    expect(tienda.getState().carrito).toEqual([])
  })

  it('un invitado que recarga conserva su sessionId (no se llama la limpieza)', async () => {
    const { local } = await cargar()
    const { getOrCreateSessionId } = await import('@/services/abandonedCartService')
    const a = getOrCreateSessionId()
    expect(getOrCreateSessionId()).toBe(a)
    expect(local.getItem('hc-session-id')).toBe(a)
  })
})
