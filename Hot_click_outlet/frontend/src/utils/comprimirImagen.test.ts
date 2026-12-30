import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  comprimirConMiniatura,
  comprimirParaSubir,
  convieneComprimir,
  dimensionesDestino,
  MAX_BYTES_IMAGEN,
  MAX_LADO_MINIATURA,
  reiniciarDeteccionWebp,
  soportaWebp,
} from './comprimirImagen'
import { MAX_BYTES_FOTO_PRODUCTO } from '@/prototipo/compartido/fotoProductoValidacion'

describe('dimensionesDestino', () => {
  it('achica al lado largo de 1600 manteniendo la proporción', () => {
    expect(dimensionesDestino(4032, 3024)).toEqual({ ancho: 1600, alto: 1200 })
    expect(dimensionesDestino(3000, 6000)).toEqual({ ancho: 800, alto: 1600 })
  })

  it('la miniatura sale a 480 px de lado largo', () => {
    expect(dimensionesDestino(1600, 1200, MAX_LADO_MINIATURA)).toEqual({ ancho: 480, alto: 360 })
  })

  it('nunca agranda', () => {
    expect(dimensionesDestino(800, 600)).toEqual({ ancho: 800, alto: 600 })
  })
})

describe('convieneComprimir', () => {
  it('no toca SVG ni no-imágenes; JPG, PNG, WebP y GIF sí (el backend ya deja un solo cuadro del GIF)', () => {
    expect(convieneComprimir({ type: 'image/svg+xml', size: 1 })).toBe(false)
    expect(convieneComprimir({ type: 'application/pdf', size: 1 })).toBe(false)
    expect(convieneComprimir({ type: 'image/gif', size: 1 })).toBe(true)
    expect(convieneComprimir({ type: 'image/jpeg', size: 1 })).toBe(true)
    expect(convieneComprimir({ type: 'image/png', size: 1 })).toBe(true)
    expect(convieneComprimir({ type: 'image/webp', size: 1 })).toBe(true)
  })
})

describe('comprimirParaSubir', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    reiniciarDeteccionWebp()
  })

  /**
   * Navegador simulado. `soportaWebp: false` imita a los que ignoran el tipo pedido y devuelven PNG.
   * `bytes` es el peso que devuelve cada tipo (webp, jpeg, png).
   */
  function stubNavegador(ancho: number, alto: number, { soportaWebp = true, bytes = { webp: 300, jpeg: 500, png: 900 } } = {}) {
    const llamadas: Array<{ tipo: string; calidad: number; w: number; h: number }> = []
    const fillRect = vi.fn()
    const fillStyleAsignado: string[] = []
    const crearCanvas = () => {
      const canvas = {
        width: 0,
        height: 0,
        getContext: () => ({
          fillRect,
          drawImage: vi.fn(),
          set fillStyle(v: string) { fillStyleAsignado.push(v) },
          imageSmoothingQuality: '',
        }),
        toBlob: (cb: (b: Blob | null) => void, tipo: string, calidad: number) => {
          llamadas.push({ tipo, calidad, w: canvas.width, h: canvas.height })
          const real = tipo === 'image/webp' && !soportaWebp ? 'image/png' : tipo
          const peso = real === 'image/webp' ? bytes.webp : real === 'image/jpeg' ? bytes.jpeg : bytes.png
          cb(new Blob([new Uint8Array(peso)], { type: real }))
        },
      }
      return canvas
    }
    const bitmap = { width: ancho, height: alto, close: vi.fn() }
    const createImageBitmap = vi.fn(async () => bitmap)
    vi.stubGlobal('createImageBitmap', createImageBitmap)
    vi.stubGlobal('document', { createElement: crearCanvas })
    return { llamadas, bitmap, createImageBitmap, fillRect, fillStyleAsignado }
  }

  it('sin soporte del navegador devuelve el mismo archivo', async () => {
    const f = new File([new Uint8Array(10)], 'a.jpg', { type: 'image/jpeg' })
    expect(await comprimirParaSubir(f)).toBe(f)
  })

  it('detecta soporte real de WebP: un navegador que devuelve PNG no lo tiene', async () => {
    stubNavegador(10, 10, { soportaWebp: false })
    expect(await soportaWebp()).toBe(false)
    reiniciarDeteccionWebp()
    stubNavegador(10, 10, { soportaWebp: true })
    expect(await soportaWebp()).toBe(true)
  })

  it('convierte una foto grande a WebP .webp a 1600 px (calidad 0,8) y respeta la orientación EXIF', async () => {
    const { llamadas, bitmap, createImageBitmap } = stubNavegador(4032, 3024)
    const f = new File([new Uint8Array(3_000_000)], 'IMG_1.jpg', { type: 'image/jpeg' })
    const r = await comprimirParaSubir(f)
    expect(createImageBitmap).toHaveBeenCalledWith(f, { imageOrientation: 'from-image' })
    const principal = llamadas.find((l) => l.w === 1600)
    expect(principal).toMatchObject({ tipo: 'image/webp', calidad: 0.8, w: 1600, h: 1200 })
    expect(r.name).toBe('IMG_1.webp')
    expect(r.type).toBe('image/webp')
    expect(r.size).toBe(300)
    expect(bitmap.close).toHaveBeenCalled()
  })

  it('un PNG con transparencia pasa a WebP (conserva alfa): sin fondo blanco', async () => {
    const { fillRect } = stubNavegador(1000, 1000)
    const f = new File([new Uint8Array(900_000)], 'logo.png', { type: 'image/png' })
    const r = await comprimirParaSubir(f)
    expect(r.type).toBe('image/webp')
    expect(r.name).toBe('logo.webp')
    expect(fillRect).not.toHaveBeenCalled()
  })

  it('navegador sin WebP: cae a JPEG con fondo blanco (o PNG si era PNG)', async () => {
    const { fillStyleAsignado } = stubNavegador(4032, 3024, { soportaWebp: false })
    const jpg = await comprimirParaSubir(new File([new Uint8Array(3_000_000)], 'IMG_1.heic.webp', { type: 'image/webp' }))
    expect(jpg.type).toBe('image/jpeg')
    expect(jpg.name).toBe('IMG_1.heic.jpg')
    expect(jpg.size).toBe(500)
    expect(fillStyleAsignado).toContain('#ffffff')

    reiniciarDeteccionWebp()
    stubNavegador(1000, 1000, { soportaWebp: false })
    const png = await comprimirParaSubir(new File([new Uint8Array(2_000_000)], 'logo.png', { type: 'image/png' }))
    expect(png.type).toBe('image/png')
    expect(png.name).toBe('logo.png')
  })

  it('una foto que ya entra y no se achica con el resultado más pesado se queda como estaba', async () => {
    stubNavegador(800, 600, { bytes: { webp: 5000, jpeg: 5000, png: 5000 } })
    const f = new File([new Uint8Array(2000)], 'a.jpg', { type: 'image/jpeg' })
    expect((await comprimirParaSubir(f))).toBe(f)
  })

  it('con miniatura: WebP de 480 px calidad 0,75 junto a la grande', async () => {
    const { llamadas } = stubNavegador(4032, 3024)
    const f = new File([new Uint8Array(3_000_000)], 'IMG_1.jpg', { type: 'image/jpeg' })
    const r = await comprimirConMiniatura(f)
    expect(r.archivo.type).toBe('image/webp')
    expect(r.miniatura?.type).toBe('image/webp')
    expect(llamadas.find((l) => l.w === 480)).toMatchObject({ tipo: 'image/webp', calidad: 0.75, w: 480, h: 360 })
  })

  it('sin WebP no hay miniatura (la convención de nombre exige la grande en .webp)', async () => {
    stubNavegador(4032, 3024, { soportaWebp: false })
    const r = await comprimirConMiniatura(new File([new Uint8Array(3_000_000)], 'IMG_1.jpg', { type: 'image/jpeg' }))
    expect(r.archivo.type).toBe('image/jpeg')
    expect(r.miniatura).toBeNull()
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
