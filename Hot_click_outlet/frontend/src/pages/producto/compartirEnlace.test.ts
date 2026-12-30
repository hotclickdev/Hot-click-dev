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
const COPIADO = { message: 'tienda.enlaceCopiado', type: 'success' }
const ERROR = { message: 'tienda.enlaceError', type: 'error' }

type Compartir = (data: ShareData) => Promise<void>
type Escribir = (texto: string) => Promise<void>

/**
 * El menú nativo puede fallar por causas que no son cancelación (p. ej. NotAllowedError);
 * en ese caso se debe copiar el enlace como respaldo. AbortError y InvalidStateError no
 * hacen nada. El error se reconoce por su nombre, sin exigir DOMException.
 */
const fallo = (nombre: string): Compartir => () => {
  const error = new Error(nombre)
  error.name = nombre
  return Promise.reject(error)
}
const exito = (): Compartir => vi.fn().mockResolvedValue(undefined)
const copiaOk = (): Escribir => vi.fn().mockResolvedValue(undefined)
const copiaFalla = (): Escribir => () => Promise.reject(new Error('sin permiso'))

function montar(share: Compartir | undefined, escribir?: Escribir) {
  vi.stubGlobal('window', { location: { href: ENLACE } })
  vi.stubGlobal('navigator', {
    share,
    clipboard: escribir ? { writeText: escribir } : undefined,
  })
}

afterEach(() => {
  vi.unstubAllGlobals()
  toast.mockClear()
})

describe('compartirProducto', () => {
  it.each([
    ['con menú que funciona', exito(), 'compartido'],
    ['con menú cancelado (AbortError)', fallo('AbortError'), 'cancelado'],
    ['con menú ya abierto (InvalidStateError)', fallo('InvalidStateError'), 'error'],
  ] as const)('%s devuelve %s y no copia', async (_caso, share, esperado) => {
    const escribir = copiaOk()
    montar(share, escribir)
    await expect(compartirProducto('Ficha')).resolves.toBe(esperado)
    expect(escribir).not.toHaveBeenCalled()
  })

  it.each([
    ['si el menú falla (NotAllowedError)', fallo('NotAllowedError')],
    ['sin menú', undefined],
  ] as const)('%s copia el enlace y devuelve copiado', async (_caso, share) => {
    const escribir = copiaOk()
    montar(share, escribir)
    await expect(compartirProducto('Ficha')).resolves.toBe('copiado')
    expect(escribir).toHaveBeenCalledWith(ENLACE)
  })

  it.each([
    ['si el menú falla y la copia también', fallo('NotAllowedError'), copiaFalla()],
    ['sin menú y sin portapapeles', undefined, undefined],
    ['sin menú y con copia que falla', undefined, copiaFalla()],
  ] as const)('%s devuelve error', async (_caso, share, escribir) => {
    montar(share, escribir)
    await expect(compartirProducto('Ficha')).resolves.toBe('error')
  })
})

describe('useCompartirTienda', () => {
  it.each([
    ['con menú que funciona', exito()],
    ['con menú cancelado (AbortError)', fallo('AbortError')],
    ['con menú ya abierto (InvalidStateError)', fallo('InvalidStateError')],
  ] as const)('%s no copia ni avisa', async (_caso, share) => {
    const escribir = copiaOk()
    montar(share, escribir)
    await useCompartirTienda('Mi tienda')()
    expect(escribir).not.toHaveBeenCalled()
    expect(toast).not.toHaveBeenCalled()
  })

  it.each([
    ['si el menú falla (NotAllowedError)', fallo('NotAllowedError')],
    ['sin menú', undefined],
  ] as const)('%s copia el enlace y avisa el éxito', async (_caso, share) => {
    const escribir = copiaOk()
    montar(share, escribir)
    await useCompartirTienda('Mi tienda')()
    expect(escribir).toHaveBeenCalledWith(ENLACE)
    expect(toast).toHaveBeenCalledWith(COPIADO)
  })

  it.each([
    ['si el menú y la copia fallan', fallo('NotAllowedError'), copiaFalla()],
    ['sin menú y sin portapapeles', undefined, undefined],
    ['sin menú y con copia que falla', undefined, copiaFalla()],
  ] as const)('%s avisa el error', async (_caso, share, escribir) => {
    montar(share, escribir)
    await useCompartirTienda('Mi tienda')()
    expect(toast).toHaveBeenCalledWith(ERROR)
  })
})
