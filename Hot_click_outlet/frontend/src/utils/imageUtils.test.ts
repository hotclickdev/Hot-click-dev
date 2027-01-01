import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { ANCHOS_PROXY, extractBucketPath, getOptimizedUrl, getResponsiveImage, urlMiniatura, urlMiniaturaBucket } from './imageUtils'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

const OCI = 'https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns-prueba/b/hotclick-media/o'

describe('extractBucketPath', () => {
  it('reconoce la URL pública de OCI Object Storage', () => {
    expect(extractBucketPath(`${OCI}/productos/abc.jpg`)).toBe('productos/abc.jpg')
    expect(extractBucketPath(`${OCI}/Empredimientos/logo.png?v=2`)).toBe('Empredimientos/logo.png')
  })

  it('reconoce S3 y Supabase (legado)', () => {
    expect(extractBucketPath('https://hotclick-media.s3.us-east-2.amazonaws.com/productos/a.webp')).toBe('productos/a.webp')
    expect(extractBucketPath('https://x.supabase.co/storage/v1/object/public/HOT_CLICK/productos/a.jpg')).toBe('HOT_CLICK/productos/a.jpg')
  })

  it('no toma URLs ajenas ni keys hostiles', () => {
    expect(extractBucketPath('https://images.unsplash.com/photo-1')).toBeNull()
    expect(extractBucketPath('https://evil.example/n/x/b/y/o/a.jpg')).toBeNull()
    expect(extractBucketPath(`${OCI}/x/%2e%2e/%2e%2e/a.jpg`)).toBeNull()
    expect(extractBucketPath(`${OCI}/a%20b.jpg`)).toBeNull()
    expect(extractBucketPath('/assets/local.png')).toBeNull()
    expect(extractBucketPath(null)).toBeNull()
  })
})

describe('getOptimizedUrl', () => {
  it('manda las imágenes del bucket OCI al proxy con ancho y calidad', () => {
    const url = getOptimizedUrl(`${OCI}/productos/abc.jpg`, { width: 320, quality: 80 })
    expect(url.startsWith('/api/img?')).toBe(true)
    const q = new URLSearchParams(url.split('?')[1])
    expect(q.get('p')).toBe('productos/abc.jpg')
    expect(q.get('w')).toBe('320')
    expect(q.get('q')).toBe('80')
  })

  it('devuelve la URL original si no es del bucket', () => {
    expect(getOptimizedUrl('https://img.clerk.com/a.png', { width: 80 })).toBe('https://img.clerk.com/a.png')
    expect(getOptimizedUrl('')).toBe('')
  })
})

describe('getResponsiveImage', () => {
  it('arma srcset con descriptores w y src al ancho mayor', () => {
    const r = getResponsiveImage(`${OCI}/productos/abc.jpg`, [320, 160, 160])
    expect(r.srcSet?.split(', ')).toHaveLength(2)
    expect(r.srcSet).toContain('q=80&w=160 160w')
    expect(r.srcSet).toContain('q=80&w=320 320w')
    expect(r.src).toContain('w=320')
  })

  it('sin bucket propio no hay srcset', () => {
    expect(getResponsiveImage('https://images.unsplash.com/x', [160])).toEqual({ src: 'https://images.unsplash.com/x' })
  })

  it('los anchos coinciden con los que redondea el backend', () => {
    expect([...ANCHOS_PROXY]).toEqual([80, 160, 240, 320, 480, 640, 800, 960, 1200])
  })
})

describe('ImagenLiviana', () => {
  it('pinta srcset, sizes y lazy para una foto del bucket', () => {
    const html = renderToStaticMarkup(createElement(ImagenLiviana, { src: `${OCI}/productos/a.jpg`, anchos: [160, 320], sizes: '50vw', alt: '' }))
    expect(html).toContain('srcSet="/api/img?')
    expect(html).toContain('sizes="50vw"')
    expect(html).toContain('loading="lazy"')
    expect(html).not.toContain('oraclecloud')
  })

  it('con una URL ajena pinta la original sin srcset', () => {
    const html = renderToStaticMarkup(createElement(ImagenLiviana, { src: 'https://img.clerk.com/a.png', anchos: [160], sizes: '40px', alt: '' }))
    expect(html).toContain('src="https://img.clerk.com/a.png"')
    expect(html).not.toContain('srcSet')
  })
})

const UUID = '0a1b2c3d-1111-2222-3333-444455556666'

describe('urlMiniatura', () => {
  it('foto de producto WebP del bucket: devuelve <clave>_t.webp por convención', () => {
    expect(urlMiniatura(`${OCI}/productos/${UUID}.webp`, 480)).toBe(`${OCI}/productos/${UUID}_t.webp`)
    expect(urlMiniaturaBucket(`${OCI}/productos/${UUID}.webp?v=2`)).toBe(`${OCI}/productos/${UUID}_t.webp?v=2`)
  })

  it('fotos antiguas (JPG/PNG), la propia miniatura y otras carpetas no tienen miniatura', () => {
    expect(urlMiniatura(`${OCI}/productos/${UUID}.jpg`)).toBe(`${OCI}/productos/${UUID}.jpg`)
    expect(urlMiniaturaBucket(`${OCI}/productos/${UUID}_t.webp`)).toBeNull()
    expect(urlMiniaturaBucket(`${OCI}/Empredimientos/${UUID}.webp`)).toBeNull()
    expect(urlMiniaturaBucket(`${OCI}/productos/${UUID}.webp/../x.webp`)).toBeNull()
  })

  it('con VITE_FF_MINIATURAS_ANTIGUAS las JPG/PNG de productos usan la miniatura', () => {
    vi.stubEnv('VITE_FF_MINIATURAS_ANTIGUAS', 'true')
    try {
      expect(urlMiniaturaBucket(`${OCI}/productos/${UUID}.jpg?v=2`)).toBe(`${OCI}/productos/${UUID}_t.webp?v=2`)
      expect(urlMiniaturaBucket(`${OCI}/productos/${UUID}.PNG`)).toBe(`${OCI}/productos/${UUID}_t.webp`)
      expect(urlMiniaturaBucket(`${OCI}/Empredimientos/${UUID}.jpg`)).toBeNull()
    } finally {
      vi.unstubAllEnvs()
    }
  })

  it('Unsplash: añade fm=webp, w, q=70, auto=format y fit=crop sin pisar lo que ya trae', () => {
    const u = new URL(urlMiniatura('https://images.unsplash.com/photo-1?ixid=abc', 320))
    expect(u.searchParams.get('ixid')).toBe('abc')
    expect(u.searchParams.get('fm')).toBe('webp')
    expect(u.searchParams.get('w')).toBe('320')
    expect(u.searchParams.get('q')).toBe('70')
    expect(u.searchParams.get('auto')).toBe('format')
    expect(u.searchParams.get('fit')).toBe('crop')
    const con = new URL(urlMiniatura('https://images.unsplash.com/photo-1?w=900&q=90&fm=jpg', 320))
    expect(con.searchParams.get('w')).toBe('900')
    expect(con.searchParams.get('q')).toBe('90')
    expect(con.searchParams.get('fm')).toBe('jpg')
  })

  it('otras URLs, vacías o inválidas: la misma', () => {
    expect(urlMiniatura('https://img.clerk.com/a.png')).toBe('https://img.clerk.com/a.png')
    expect(urlMiniatura('/assets/x.png')).toBe('/assets/x.png')
    expect(urlMiniatura(null)).toBe('')
  })
})

describe('ImagenLiviana con WebP y Unsplash', () => {
  it('foto WebP del bucket: arranca por la miniatura (480w) y suma anchos mayores del proxy', () => {
    const html = renderToStaticMarkup(createElement(ImagenLiviana, { src: `${OCI}/productos/${UUID}.webp`, anchos: [240, 480, 640], sizes: '50vw', alt: '' }))
    expect(html).toContain(`src="${OCI}/productos/${UUID}_t.webp"`)
    expect(html).toContain('_t.webp 480w')
    expect(html).toContain('w=640 640w')
    expect(html).not.toContain('w=240')
  })

  it('Unsplash: srcset directo en WebP', () => {
    const html = renderToStaticMarkup(createElement(ImagenLiviana, { src: 'https://images.unsplash.com/photo-1', anchos: [320, 640], sizes: '50vw', alt: '' }))
    expect(html).toContain('fm=webp')
    expect(html).toContain('w=320')
    expect(html).toContain('640w')
  })
})
