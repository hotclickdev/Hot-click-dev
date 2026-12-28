import { afterEach, describe, expect, it, vi } from 'vitest'

const toast = vi.hoisted(() => vi.fn())

vi.mock('@/components/ui/Toast', () => ({ useToast: () => toast }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (clave: string) => clave }) }))
// La prueba llama al hook fuera de un render: basta con devolver la función tal cual.
vi.mock('react', async (importOriginal) => {
  const real = await importOriginal<typeof import('react')>()
  return { ...real, useCallback: (fn: unknown) => fn }
})

const { compartirProducto } = await import('./compartirProducto')
const { useCompartirTienda } = await import('../tienda/useCompartirTienda')

const ENLACE = 'https://tienda.example/ficha'

/**
 * El menú nativo puede fallar por causas que no son cancelación (p. ej. NotAllowedError);
 * en ese caso se debe copiar el enlace como respaldo. AbortError y InvalidStateError no
 * hacen nada. El error se reconoce por su nombre, sin exigir DOMException.
 */
const fallo = (nombre: string) => {
  const error = new Error(nombre)
  error.name = nombre
  return Promise.reject(error)
}

function montar(opciones: { share?: (data: ShareData) => Promise<void>; escribir?: (texto: string) => Promise<void> }) {
  vi.stubGlobal('window', { location: { href: ENLACE } })
  vi.stubGlobal('navigator', {
    share: opciones.share,
    clipboard: opciones.escribir ? { writeText: opciones.escribir } : undefined,
  })
}

afterEach(() => {
  vi.unstubAllGlobals()
  toast.mockClear()
})

describe('compartirProducto', () => {
  it('con menú que funciona devuelve compartido y no copia', async () => {
    const escribir = vi.fn()
    montar({ share: vi.fn().mockResolvedValue(undefined), escribir })
    await expect(compartirProducto('Ficha')).resolves.toBe('compartido')
    expect(escribir).not.toHaveBeenCalled()
  })

  it('con menú cancelado (AbortError) devuelve cancelado y no copia', async () => {
    const escribir = vi.fn()
    montar({ share: () => fallo('AbortError'), escribir })
    await expect(compartirProducto('Ficha')).resolves.toBe('cancelado')
    expect(escribir).not.toHaveBeenCalled()
  })

  it('con menú ya abierto (InvalidStateError) devuelve error y no copia', async () => {
    const escribir = vi.fn()
    montar({ share: () => fallo('InvalidStateError'), escribir })
    await expect(compartirProducto('Ficha')).resolves.toBe('error')
    expect(escribir).not.toHaveBeenCalled()
  })

  it('si el menú falla (NotAllowedError) copia el enlace y devuelve copiado', async () => {
    const escribir = vi.fn<(texto: string) => Promise<void>>().mockResolvedValue(undefined)
    montar({ share: () => fallo('NotAllowedError'), escribir })
    await expect(compartirProducto('Ficha')).resolves.toBe('copiado')
    expect(escribir).toHaveBeenCalledWith(ENLACE)
  })

  it('si el menú falla y la copia también, devuelve error', async () => {
    montar({ share: () => fallo('NotAllowedError'), escribir: () => Promise.reject(new Error('sin permiso')) })
    await expect(compartirProducto('Ficha')).resolves.toBe('error')
  })

  it('sin menú copia el enlace y devuelve copiado', async () => {
    const escribir = vi.fn<(texto: string) => Promise<void>>().mockResolvedValue(undefined)
    montar({ escribir })
    await expect(compartirProducto('Ficha')).resolves.toBe('copiado')
    expect(escribir).toHaveBeenCalledWith(ENLACE)
  })

  it('sin menú y sin portapapeles devuelve error sin lanzar', async () => {
    montar({})
    await expect(compartirProducto('Ficha')).resolves.toBe('error')
  })

  it('sin menú y con copia que falla devuelve error', async () => {
    montar({ escribir: () => Promise.reject(new Error('sin permiso')) })
    await expect(compartirProducto('Ficha')).resolves.toBe('error')
  })
})

describe('useCompartirTienda', () => {
  it('con menú que funciona no avisa nada', async () => {
    const escribir = vi.fn()
    montar({ share: vi.fn().mockResolvedValue(undefined), escribir })
    await useCompartirTienda('Mi tienda')()
    expect(escribir).not.toHaveBeenCalled()
    expect(toast).not.toHaveBeenCalled()
  })

  it('con menú cancelado (AbortError) no avisa nada', async () => {
    const escribir = vi.fn()
    montar({ share: () => fallo('AbortError'), escribir })
    await useCompartirTienda('Mi tienda')()
    expect(escribir).not.toHaveBeenCalled()
    expect(toast).not.toHaveBeenCalled()
  })

  it('con menú ya abierto (InvalidStateError) no avisa nada', async () => {
    const escribir = vi.fn()
    montar({ share: () => fallo('InvalidStateError'), escribir })
    await useCompartirTienda('Mi tienda')()
    expect(escribir).not.toHaveBeenCalled()
    expect(toast).not.toHaveBeenCalled()
  })

  it('si el menú falla (NotAllowedError) copia el enlace y avisa el éxito', async () => {
    const escribir = vi.fn<(texto: string) => Promise<void>>().mockResolvedValue(undefined)
    montar({ share: () => fallo('NotAllowedError'), escribir })
    await useCompartirTienda('Mi tienda')()
    expect(escribir).toHaveBeenCalledWith(ENLACE)
    expect(toast).toHaveBeenCalledWith({ message: 'tienda.enlaceCopiado', type: 'success' })
  })

  it('si el menú y la copia fallan, avisa el error', async () => {
    montar({ share: () => fallo('NotAllowedError'), escribir: () => Promise.reject(new Error('sin permiso')) })
    await useCompartirTienda('Mi tienda')()
    expect(toast).toHaveBeenCalledWith({ message: 'tienda.enlaceError', type: 'error' })
  })

  it('sin menú copia el enlace y avisa el éxito', async () => {
    const escribir = vi.fn<(texto: string) => Promise<void>>().mockResolvedValue(undefined)
    montar({ escribir })
    await useCompartirTienda('Mi tienda')()
    expect(escribir).toHaveBeenCalledWith(ENLACE)
    expect(toast).toHaveBeenCalledWith({ message: 'tienda.enlaceCopiado', type: 'success' })
  })

  it('sin menú y sin portapapeles avisa el error sin lanzar', async () => {
    montar({})
    await useCompartirTienda('Mi tienda')()
    expect(toast).toHaveBeenCalledWith({ message: 'tienda.enlaceError', type: 'error' })
  })

  it('sin menú y con copia que falla avisa el error', async () => {
    montar({ escribir: () => Promise.reject(new Error('sin permiso')) })
    await useCompartirTienda('Mi tienda')()
    expect(toast).toHaveBeenCalledWith({ message: 'tienda.enlaceError', type: 'error' })
  })
})
