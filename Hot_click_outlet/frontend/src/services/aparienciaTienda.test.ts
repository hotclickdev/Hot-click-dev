import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import api from './api'
import {
  APARIENCIA_VACIA, MAX_BYTES_FONDO, aparienciaPublica, aparienciaTiendaService, errorArchivoFondo, normalizarApariencia, srcFondo, fondoEnRevision,
} from './aparienciaTienda'

vi.mock('./api', () => ({ default: { get: vi.fn(), put: vi.fn(), post: vi.fn() } }))

const PROPIA = 'https://hotclick-media.s3.us-east-2.amazonaws.com/tiendas/fondo.webp'

beforeEach(() => vi.stubEnv('VITE_APARIENCIA_SIMULADA', ''))
afterEach(() => {
  vi.unstubAllEnvs()
  vi.clearAllMocks()
})

describe('normalizarApariencia', () => {
  it('acepta lo válido, con o sin ResponseDTO', () => {
    const ok = { fondoUrl: PROPIA, fondoModo: 'mosaico' }
    expect(normalizarApariencia(ok)).toEqual(ok)
    expect(normalizarApariencia({ success: true, data: ok })).toEqual(ok)
    // Un tema viejo guardado por el backend ya no se usa.
    expect(normalizarApariencia({ temaId: 'taller', ...ok })).toEqual(ok)
  })

  it('todo lo raro queda como «sin fondo»', () => {
    for (const v of [null, undefined, '', 'x', 7, [], { success: true, data: null }]) expect(normalizarApariencia(v)).toEqual(APARIENCIA_VACIA)
    expect(normalizarApariencia({ fondoUrl: 5, fondoModo: 'otro' })).toEqual(APARIENCIA_VACIA)
  })
})

describe('imagen de fondo: solo del almacenamiento propio', () => {
  it.each([
    'https://malo.example/foto.jpg',
    'http://hotclick-media.s3.us-east-2.amazonaws.com/a.webp',
    'javascript:alert(1)',
    'data:image/svg+xml,<svg onload=alert(1)>',
    'data:image/png;base64,AAAA',
    'blob:http://127.0.0.1/abc',
    '//malo.example/a.png',
    'https://malo.example/?x=https://hotclick-media.s3.us-east-2.amazonaws.com/a.webp',
    'https://hotclick-media.s3.us-east-2.amazonaws.com/../../etc',
  ])('rechaza %s', (url) => {
    expect(normalizarApariencia({ fondoUrl: url }).fondoUrl).toBeNull()
    expect(srcFondo(url, 1200)).toBeNull()
  })

  it('siempre se pide a /api/img, que solo lee el bucket propio, con la clave codificada', () => {
    expect(srcFondo(PROPIA, 1200)).toBe('/api/img?p=tiendas%2Ffondo.webp&q=75&w=1200')
    const conComillas = srcFondo('https://otro.s3.us-east-2.amazonaws.com/a")url(x).png', 1200)
    expect(conComillas).toMatch(/^\/api\/img\?[^"'()\s]+$/)
  })
})

describe('imagen en revisión', () => {
  const PENDIENTE = '/api/public/imagenes/0f8fad5b-d9cb-469f-a165-70867728950e'

  it('se conserva al guardar, pero no se pinta', async () => {
    expect(fondoEnRevision(PENDIENTE)).toBe(true)
    expect(normalizarApariencia({ fondoUrl: PENDIENTE }).fondoUrl).toBe(PENDIENTE)
    expect(srcFondo(PENDIENTE, 1200)).toBeNull()
    vi.mocked(api.post).mockResolvedValueOnce({ data: { fondoUrl: PENDIENTE, fondoEnRevision: true } })
    expect(await aparienciaTiendaService.subirFondo(new File(['x'], 'f.png', { type: 'image/png' }))).toBe(PENDIENTE)
  })

  it.each(['/api/public/imagenes/../../admin', '/api/public/imagenes/', 'https://malo.example' + PENDIENTE, PENDIENTE + '?x=1'])('no acepta %s', (url) => {
    expect(normalizarApariencia({ fondoUrl: url }).fondoUrl).toBeNull()
  })
})

describe('imagen rechazada', () => {
  const PROPIA_R = 'https://hotclick-media.s3.us-east-2.amazonaws.com/tiendas/fondo.webp'

  it('se lee fondoRechazado solo si es true y hay imagen válida', () => {
    expect(normalizarApariencia({ fondoUrl: PROPIA_R, fondoRechazado: true }).fondoRechazado).toBe(true)
    expect(normalizarApariencia({ fondoUrl: PROPIA_R, fondoRechazado: false })).not.toHaveProperty('fondoRechazado')
    expect(normalizarApariencia({ fondoUrl: PROPIA_R, fondoRechazado: 'true' })).not.toHaveProperty('fondoRechazado')
    expect(normalizarApariencia({ fondoUrl: null, fondoRechazado: true })).not.toHaveProperty('fondoRechazado')
  })

  it('no se envía al guardar', async () => {
    vi.mocked(api.put).mockResolvedValueOnce({ data: {} })
    await aparienciaTiendaService.guardar({ fondoUrl: PROPIA_R, fondoModo: 'cubrir', fondoRechazado: true })
    expect(vi.mocked(api.put).mock.calls.at(-1)?.[1]).toEqual({ temaId: null, fondoUrl: PROPIA_R, fondoModo: 'cubrir' })
  })
})

describe('servicio', () => {
  it('usa las rutas del contrato', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: { temaId: 'cava', fondoUrl: null, fondoModo: 'cubrir' } })
    expect(await aparienciaTiendaService.obtener()).toEqual(APARIENCIA_VACIA)
    expect(api.get).toHaveBeenCalledWith('/empresa/apariencia')

    const nueva = { fondoUrl: PROPIA, fondoModo: 'cubrir' as const }
    vi.mocked(api.put).mockResolvedValue({ data: { temaId: null, ...nueva } })
    expect(await aparienciaTiendaService.guardar(nueva)).toEqual(nueva)
    // Siempre se envía temaId null: ya no hay temas y uno viejo se borra.
    expect(api.put).toHaveBeenCalledWith('/empresa/apariencia', { temaId: null, ...nueva })
  })

  it('si el backend falla, falla: no hay guardado simulado', async () => {
    vi.mocked(api.put).mockRejectedValue(new Error('404'))
    await expect(aparienciaTiendaService.guardar(APARIENCIA_VACIA)).rejects.toThrow('404')
  })

  it('subir acepta la URL suelta o { fondoUrl } y rechaza una ajena', async () => {
    const file = new File(['x'], 'f.png', { type: 'image/png' })
    vi.mocked(api.post).mockResolvedValueOnce({ data: PROPIA })
    expect(await aparienciaTiendaService.subirFondo(file)).toBe(PROPIA)
    vi.mocked(api.post).mockResolvedValueOnce({ data: { fondoUrl: PROPIA } })
    expect(await aparienciaTiendaService.subirFondo(file)).toBe(PROPIA)
    vi.mocked(api.post).mockResolvedValueOnce({ data: 'https://malo.example/a.png' })
    await expect(aparienciaTiendaService.subirFondo(file)).rejects.toThrow()
  })

  it('valida tipo y peso antes de subir', () => {
    expect(errorArchivoFondo({ type: 'image/webp', size: 10 })).toBeNull()
    expect(errorArchivoFondo({ type: 'image/svg+xml', size: 10 })).toBe('tipo')
    expect(errorArchivoFondo({ type: 'image/png', size: MAX_BYTES_FONDO + 1 })).toBe('peso')
  })

  it('tienda sin apariencia → sin fondo', () => {
    expect(aparienciaPublica(null)).toEqual(APARIENCIA_VACIA)
    expect(aparienciaPublica({})).toEqual(APARIENCIA_VACIA)
  })
})
