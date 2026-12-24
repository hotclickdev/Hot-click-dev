import { describe, it, expect, beforeEach, vi } from 'vitest'
import type { Producto } from '@/types/producto'

// Los stores persist leen localStorage al crearse: stub primero y módulos nuevos en cada prueba.
const instalarStorage = () => {
  const memStorage = (): Storage => {
    const m = new Map<string, string>()
    return {
      get length() { return m.size },
      clear: () => m.clear(),
      getItem: (k) => m.get(k) ?? null,
      key: (i) => [...m.keys()][i] ?? null,
      removeItem: (k) => { m.delete(k) },
      setItem: (k, v) => { m.set(k, String(v)) },
    }
  }
  const local = memStorage()
  const sesion = memStorage()
  vi.stubGlobal('localStorage', local)
  vi.stubGlobal('sessionStorage', sesion)
  // zustand persist resuelve `window.localStorage`
  vi.stubGlobal('window', { localStorage: local, sessionStorage: sesion })
}

type Mod = { auth: typeof import('./authStore').default; cart: typeof import('./cartStore').default; tienda: typeof import('./tiendaStore').default }
async function cargar(): Promise<Mod> {
  instalarStorage()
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
