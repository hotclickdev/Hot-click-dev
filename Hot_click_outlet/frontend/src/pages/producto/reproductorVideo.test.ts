import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import type { VideoDetectado } from './productoHelpers'
import { identidadVideo, portadaAMostrar } from './reproductorVideo'

const v = (extra: Partial<VideoDetectado> = {}): VideoDetectado => ({
  type: 'youtube',
  etiqueta: 'YouTube',
  vertical: false,
  url: 'https://www.youtube.com/watch?v=abc12345678',
  miniatura: 'https://i.ytimg.com/vi/abc12345678/hqdefault.jpg',
  embedUrl: 'https://www.youtube-nocookie.com/embed/abc12345678?rel=0&modestbranding=1&autoplay=1',
  ...extra,
})

const PORTADA = 'https://cdn.hotclick/ejemplo/foto.jpg'

describe('identidadVideo: la llave del reproductor al cambiar de historia', () => {
  it('mismo video, aunque cambien etiqueta, título o portada, no cambia', () => {
    expect(identidadVideo(v())).toBe(identidadVideo(v()))
    expect(identidadVideo(v())).toBe(identidadVideo(v({ etiqueta: 'Shorts', vertical: true })))
  })

  it('otro video (otra historia) cambia y la tarjeta vuelve a la portada', () => {
    const otra = v({
      url: 'https://www.youtube.com/watch?v=zzz99999999',
      miniatura: 'https://i.ytimg.com/vi/zzz99999999/hqdefault.jpg',
      embedUrl: 'https://www.youtube-nocookie.com/embed/zzz99999999?rel=0&modestbranding=1&autoplay=1',
    })
    expect(identidadVideo(v())).not.toBe(identidadVideo(otra))
  })

  it('«otra red» sin embed se distingue por la url', () => {
    const a = v({ type: 'otra', etiqueta: 'ejemplo.com', embedUrl: null, miniatura: null, url: 'https://ejemplo.com/video/1' })
    const b = v({ type: 'otra', etiqueta: 'ejemplo.com', embedUrl: null, miniatura: null, url: 'https://ejemplo.com/video/2' })
    expect(identidadVideo(a)).toBe(identidadVideo(a))
    expect(identidadVideo(a)).not.toBe(identidadVideo(b))
  })
})

describe('portadaAMostrar: qué imagen toca', () => {
  it('primero la miniatura de la red', () => {
    expect(portadaAMostrar(v(), PORTADA, 0)).toEqual({ imagen: 'https://i.ytimg.com/vi/abc12345678/hqdefault.jpg', esMiniatura: true })
  })

  it('si la miniatura falla, la foto del producto', () => {
    expect(portadaAMostrar(v(), PORTADA, 1)).toEqual({ imagen: PORTADA, esMiniatura: false })
  })

  it('si ambas fallan, sin imagen: queda el fondo gris con el botón', () => {
    expect(portadaAMostrar(v(), PORTADA, 2).imagen).toBeNull()
    expect(portadaAMostrar(v(), PORTADA, 7).imagen).toBeNull()
  })

  it('sin miniatura (Instagram, TikTok, otra red) va directo a la foto del producto', () => {
    expect(portadaAMostrar(v({ miniatura: null }), PORTADA, 0)).toEqual({ imagen: PORTADA, esMiniatura: false })
    expect(portadaAMostrar(v({ miniatura: null }), PORTADA, 1).imagen).toBeNull()
  })

  it('sin ninguna candidata no hay imagen', () => {
    expect(portadaAMostrar(v({ miniatura: null }), null, 0).imagen).toBeNull()
  })

  it('no reintenta la misma url si la portada es igual a la miniatura', () => {
    expect(portadaAMostrar(v({ miniatura: PORTADA }), PORTADA, 1).imagen).toBeNull()
  })
})

describe('Reproductor: volver a la portada al cambiar de historia (wiring)', () => {
  const aqui = dirname(fileURLToPath(import.meta.url))
  const s = readFileSync(resolve(aqui, 'ProductVideo.tsx'), 'utf8')

  it('la llave del reproductor es la identidad del video (embedUrl + url)', () => {
    expect(s).toContain('<TarjetaReproductor key={identidadVideo(video)}')
  })

  it('el título del reproductor no reinicia el video', () => {
    expect(s).not.toMatch(/key=\{[^}]*titulo/)
  })

  it('el foco pasa al reproductor al tocar play y no se mueve al cambiar de historia', () => {
    expect(s).toMatch(/if \(activo\) contenedorRef\.current\?\.focus\(\)/)
    expect(s).toMatch(/\}, \[activo\]\)/)
  })

  it('portada rota: miniatura → producto → fondo gris, y arranca de nuevo al cambiar de video', () => {
    expect(s).toContain('portadaAMostrar(video, portada, fallos)')
    expect(s).toContain('onError={() => setFallos((f) => f + 1)}')
  })

  it('la portada nueva (mismo video) no queda tapada por fallas previas', () => {
    expect(s).toMatch(/setFallos\(0\)/)
    expect(s).toMatch(/portada !== portadaAnterior/)
  })

  it('«Ver en …» con área táctil de 44 px sin mover la fila', () => {
    expect(s).toMatch(/min-h-\[44px\]/)
    expect(s).toMatch(/-my-\[14px\]/)
  })

  it('contorno de foco del manual en el botón y en los dos enlaces', () => {
    expect(s.match(/FOCO/g)?.length).toBeGreaterThanOrEqual(4)
  })

  it('conserva la insignia, las medidas y los permisos del iframe', () => {
    expect(s).toContain('<InsigniaRed video={video} />')
    expect(s).toContain('aspect-video')
    expect(s).toContain('aspect-[9/16]')
    expect(s).toContain('allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"')
    expect(s).toContain('rel="noopener noreferrer nofollow"')
  })
})
