import { describe, expect, it, vi } from 'vitest'
import {
  compartirEnlace, descripcionSeo, guardados, jsonSeguro, medioDeContenido, portadaDeContenido, productoMinimo, seguidas, urlMedioSegura,
} from './contenidoHelpers'

function almacenFalso() {
  const datos = new Map<string, string>()
  return { getItem: (k: string) => datos.get(k) ?? null, setItem: (k: string, v: string) => { datos.set(k, v) } }
}

describe('urlMedioSegura', () => {
  it('acepta https y rutas propias; descarta el resto', () => {
    expect(urlMedioSegura('https://cdn.hotclick.lat/a.mp4')).toBe('https://cdn.hotclick.lat/a.mp4')
    expect(urlMedioSegura('/uploads/a.jpg')).toBe('/uploads/a.jpg')
    expect(urlMedioSegura('javascript:alert(1)')).toBeNull()
    expect(urlMedioSegura('data:text/html,<b>x</b>')).toBeNull()
    expect(urlMedioSegura('http://abierto.test/a.jpg')).toBeNull()
    expect(urlMedioSegura('//otro.test/a.jpg')).toBeNull()
    expect(urlMedioSegura('  ')).toBeNull()
    expect(urlMedioSegura(null)).toBeNull()
  })
})

describe('medio del contenido', () => {
  it('el archivo propio manda sobre el enlace, con su póster', () => {
    expect(medioDeContenido({ videoArchivoUrl: '/v/a.mp4', videoUrl: 'https://youtu.be/abc', posterUrl: '/p.jpg' }))
      .toEqual({ tipo: 'archivo', src: '/v/a.mp4', poster: '/p.jpg' })
  })
  it('el enlace solo sirve si es de YouTube, Instagram o TikTok por https', () => {
    expect(medioDeContenido({ videoArchivoUrl: null, videoUrl: 'https://youtu.be/abc', posterUrl: null })).toEqual({ tipo: 'enlace', url: 'https://youtu.be/abc' })
    expect(medioDeContenido({ videoArchivoUrl: null, videoUrl: 'https://malo.test/x', posterUrl: null })).toEqual({ tipo: 'ninguno' })
    expect(medioDeContenido({ videoArchivoUrl: 'javascript:alert(1)', videoUrl: null, posterUrl: null })).toEqual({ tipo: 'ninguno' })
  })
  it('portada: póster y, si no, la primera imagen', () => {
    expect(portadaDeContenido({ posterUrl: null, imagenes: ['https://x.test/1.jpg'] })).toBe('https://x.test/1.jpg')
    expect(portadaDeContenido({ posterUrl: 'https://x.test/p.jpg', imagenes: ['https://x.test/1.jpg'] })).toBe('https://x.test/p.jpg')
  })
})

describe('guardados y seguidas (localStorage)', () => {
  it('alternan y recuerdan', () => {
    const a = almacenFalso()
    expect(guardados.esta(5, a)).toBe(false)
    expect(guardados.alternar(5, a)).toBe(true)
    expect(guardados.esta(5, a)).toBe(true)
    expect(guardados.alternar(5, a)).toBe(false)
    expect(seguidas.alternar('cafe', a)).toBe(true)
    expect(seguidas.esta('cafe', a)).toBe(true)
  })
  it('un valor dañado en el almacén no rompe', () => {
    const a = { getItem: () => '{no es json', setItem: vi.fn() }
    expect(guardados.ids(a)).toEqual([])
    expect(guardados.alternar(1, a)).toBe(true)
  })
})

describe('compartirEnlace', () => {
  const datos = { titulo: 'T', url: 'https://hotclick.lat/contenido/1' }
  it('usa Web Share si existe', async () => {
    const share = vi.fn().mockResolvedValue(undefined)
    expect(await compartirEnlace(datos, { share, clipboard: undefined } as unknown as Navigator)).toBe('compartido')
    expect(share).toHaveBeenCalledWith({ title: 'T', url: datos.url })
  })
  it('si la persona cierra la hoja, no copia nada', async () => {
    const share = vi.fn().mockRejectedValue(Object.assign(new Error('x'), { name: 'AbortError' }))
    const writeText = vi.fn()
    expect(await compartirEnlace(datos, { share, clipboard: { writeText } } as unknown as Navigator)).toBe('cancelado')
    expect(writeText).not.toHaveBeenCalled()
  })
  it('sin Web Share copia el enlace', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    expect(await compartirEnlace(datos, { clipboard: { writeText } } as unknown as Navigator)).toBe('copiado')
    expect(writeText).toHaveBeenCalledWith(datos.url)
  })
  it('sin nada disponible, error', async () => {
    expect(await compartirEnlace(datos, {} as Navigator)).toBe('error')
  })
})

describe('texto del vendedor', () => {
  it('la descripción SEO queda en una línea y recortada', () => {
    expect(descripcionSeo({ intro: 'a\n\n  b', titulo: 't' })).toBe('a b')
    expect(descripcionSeo({ intro: 'x'.repeat(300), titulo: 't' }).length).toBe(160)
    expect(descripcionSeo({ intro: '', titulo: 'Solo título' })).toBe('Solo título')
  })
  it('el JSON-LD no puede cerrar el script', () => {
    const json = jsonSeguro({ name: '</script><script>alert(1)</script>' })
    expect(json).not.toContain('<')
    expect(JSON.parse(json).name).toBe('</script><script>alert(1)</script>')
  })
  it('producto mínimo para el carrito', () => {
    expect(productoMinimo({ id: 3, nombre: 'N', precio: 100, imagenUrl: null }, 'Tienda', 'tienda')).toMatchObject({ id: 3, precio: 100, empresaSlug: 'tienda' })
  })
})
