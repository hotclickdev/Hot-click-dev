import { afterEach, describe, expect, it, vi } from 'vitest'
import { comprimirParaSubir, convieneComprimir, dimensionesDestino, MAX_BYTES_IMAGEN } from './comprimirImagen'
import { MAX_BYTES_FOTO_PRODUCTO } from '@/prototipo/compartido/fotoProductoValidacion'

describe('dimensionesDestino', () => {
  it('achica al lado largo de 2048 manteniendo la proporción', () => {
    expect(dimensionesDestino(4032, 3024)).toEqual({ ancho: 2048, alto: 1536 })
    expect(dimensionesDestino(3000, 6000)).toEqual({ ancho: 1024, alto: 2048 })
  })

  it('nunca agranda', () => {
    expect(dimensionesDestino(800, 600)).toEqual({ ancho: 800, alto: 600 })
  })
})

describe('convieneComprimir', () => {
  it('no toca GIF (animados), SVG ni no-imágenes', () => {
    expect(convieneComprimir({ type: 'image/gif', size: 1 })).toBe(false)
    expect(convieneComprimir({ type: 'image/svg+xml', size: 1 })).toBe(false)
    expect(convieneComprimir({ type: 'application/pdf', size: 1 })).toBe(false)
    expect(convieneComprimir({ type: 'image/jpeg', size: 1 })).toBe(true)
    expect(convieneComprimir({ type: 'image/webp', size: 1 })).toBe(true)
  })
})

describe('comprimirParaSubir', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  function stubNavegador(ancho: number, alto: number, salida: Blob | null) {
    const canvas = { width: 0, height: 0, getContext: () => ({ fillRect: vi.fn(), drawImage: vi.fn(), fillStyle: '', imageSmoothingQuality: '' }), toBlob: (cb: (b: Blob | null) => void) => cb(salida) }
    const bitmap = { width: ancho, height: alto, close: vi.fn() }
    const createImageBitmap = vi.fn(async () => bitmap)
    vi.stubGlobal('createImageBitmap', createImageBitmap)
    vi.stubGlobal('document', { createElement: () => canvas })
    return { canvas, bitmap, createImageBitmap }
  }

  it('sin soporte del navegador devuelve el mismo archivo', async () => {
    const f = new File([new Uint8Array(10)], 'a.jpg', { type: 'image/jpeg' })
    expect(await comprimirParaSubir(f)).toBe(f)
  })

  it('achica una foto grande a JPEG .jpg y respeta la orientación EXIF', async () => {
    const { canvas, bitmap, createImageBitmap } = stubNavegador(4032, 3024, new Blob([new Uint8Array(500)], { type: 'image/jpeg' }))
    const f = new File([new Uint8Array(3_000_000)], 'IMG_1.webp', { type: 'image/webp' })
    const r = await comprimirParaSubir(f)
    expect(createImageBitmap).toHaveBeenCalledWith(f, { imageOrientation: 'from-image' })
    expect(canvas.width).toBe(2048)
    expect(canvas.height).toBe(1536)
    expect(r.name).toBe('IMG_1.jpg')
    expect(r.type).toBe('image/jpeg')
    expect(r.size).toBe(500)
    expect(bitmap.close).toHaveBeenCalled()
  })

  it('un JPEG chico que ya entra no se recomprime', async () => {
    stubNavegador(800, 600, new Blob([new Uint8Array(10)]))
    const f = new File([new Uint8Array(200_000)], 'a.jpg', { type: 'image/jpeg' })
    expect(await comprimirParaSubir(f)).toBe(f)
  })

  it('si el navegador no puede decodificar (HEIC en Chrome), sube el original', async () => {
    vi.stubGlobal('createImageBitmap', vi.fn(async () => { throw new Error('no') }))
    vi.stubGlobal('document', { createElement: vi.fn() })
    const f = new File([new Uint8Array(10)], 'a.heic', { type: 'image/heic' })
    expect(await comprimirParaSubir(f)).toBe(f)
  })
})

describe('tope de tamaño', () => {
  it('el selector del prototipo y el del panel usan el mismo tope del backend (10 MB)', () => {
    expect(MAX_BYTES_IMAGEN).toBe(10 * 1024 * 1024)
    expect(MAX_BYTES_FOTO_PRODUCTO).toBe(MAX_BYTES_IMAGEN)
  })
})
