import { vi } from 'vitest'

/** Storage en memoria para pruebas en entorno node: los stores persist leen localStorage al crearse. */
export const storageEnMemoria = (): Storage => {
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

/** Instala localStorage, sessionStorage y window en memoria; devuelve los dos storages. */
export function instalarStorageEnMemoria() {
  const local = storageEnMemoria()
  const sesion = storageEnMemoria()
  vi.stubGlobal('localStorage', local)
  vi.stubGlobal('sessionStorage', sesion)
  vi.stubGlobal('window', { localStorage: local, sessionStorage: sesion })
  return { local, sesion }
}
