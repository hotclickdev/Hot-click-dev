import { beforeEach, describe, expect, it, vi } from 'vitest'
import { instalarStorageEnMemoria } from '@/test-utils/storageEnMemoria'

async function cargar() {
  const { local, sesion } = instalarStorageEnMemoria()
  vi.resetModules()
  const storage = await import('./aiChatStorage')
  return { ...storage, local, sesion }
}

const mensajes = [{ rol: 'user', texto: 'hola' }]

describe('aiChatStorage', () => {
  beforeEach(() => { vi.unstubAllGlobals() })

  it('guarda los chats de tienda en sessionStorage', async () => {
    const { persistMensajes, loadMensajes, local, sesion } = await cargar()
    for (const key of ['hc-chat-msgs-hotclick', 'hc-chat-msgs-tienda-home', 'hc-chat-msgs-tienda-catalogo']) {
      persistMensajes(key, mensajes)
      expect(sesion.getItem(key)).not.toBeNull()
      expect(local.getItem(key)).toBeNull()
      expect(loadMensajes(key)).toHaveLength(1)
    }
  })

  it('guarda los chats de ficha y carrito en localStorage', async () => {
    const { persistMensajes, loadMensajes, local, sesion } = await cargar()
    for (const key of ['hc-chat-msgs-producto-7', 'hc-chat-msgs-hotclick-cart']) {
      persistMensajes(key, mensajes)
      expect(local.getItem(key)).not.toBeNull()
      expect(sesion.getItem(key)).toBeNull()
      expect(loadMensajes(key)).toHaveLength(1)
    }
  })
})
