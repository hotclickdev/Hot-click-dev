import { describe, it, expect, beforeEach, vi } from 'vitest'
import type { Producto } from '@/types/producto'
import { instalarStorageEnMemoria } from '@/test-utils/storageEnMemoria'

type Mod = { auth: typeof import('./authStore').default; cart: typeof import('./cartStore').default; tienda: typeof import('./tiendaStore').default }
async function cargar(): Promise<Mod> {
  instalarStorageEnMemoria()
  vi.resetModules()
  return {
    auth: (await import('./authStore')).default,
    cart: (await import('./cartStore')).default,
    tienda: (await import('./tiendaStore')).default,
  }
}

const prod = { id: 1, nombre: 'Taza', precio: 1000 } as unknown as Producto

describe('carrito y sesión (RB-1)', () => {
  let m: Mod
  beforeEach(async () => { m = await cargar() })

  it('logout vacía carrito, tienda aislada y restos de checkout', () => {
    m.cart.getState().addItem(prod, 2)
    m.tienda.getState().agregarAlCarrito(prod, 1)
    localStorage.setItem('hc-cart-email', 'a@b.cr')
    sessionStorage.setItem('hc-ultimo-pedido', '{}')
    sessionStorage.setItem('hc-cancel-token:123', 'x')
    expect(m.cart.getState().items.length).toBe(1)
    m.auth.getState().logout()
    expect(m.cart.getState().items).toEqual([])
    expect(m.tienda.getState().carrito).toEqual([])
    expect(localStorage.getItem('hc-cart-email')).toBeNull()
    expect(sessionStorage.getItem('hc-ultimo-pedido')).toBeNull()
    expect(sessionStorage.getItem('hc-cancel-token:123')).toBeNull()
  })

  it('el invitado que solo recarga conserva el carrito (rehidratación)', async () => {
    m.cart.getState().addItem(prod, 1)
    await m.cart.persist.rehydrate()
    expect(m.cart.getState().items.length).toBe(1)
  })

  it('iniciar sesión conserva el carrito de invitado', () => {
    m.cart.getState().addItem(prod, 1)
    m.auth.getState().login({
      accessToken: 'a.b.c', id: 5, correo: 'x@y.cr', nombre: 'X', rol: 'CLIENTE', permisos: [],
    } as never)
    expect(m.cart.getState().items.length).toBe(1)
  })
})
