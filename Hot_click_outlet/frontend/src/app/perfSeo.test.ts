import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { createElement, type ComponentType } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import OptimizedImage from '@/components/ui/OptimizedImage'
import { contenidoPublicoService } from '@/services/contenidoPublicoService'
import { useContenidoLista } from '@/pages/home/navegacionV2/useContenidoLista'
import { claveTituloRuta } from '@/app/tituloRuta'
import { listaPrecarga } from '../../precargaRutas'

const leer = (ruta: string) => readFileSync(new URL(`../../${ruta}`, import.meta.url), 'utf8')
const OCI = 'https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns-prueba/b/hotclick-media/o'
const UUID = '0a1b2c3d-1111-2222-3333-444455556666'

describe('N-015: cuadros chicos', () => {
  const pintar = (props: Record<string, unknown>) => renderToStaticMarkup(createElement(ImagenLiviana as ComponentType<Record<string, unknown>>, { alt: '', ...props }))

  it('una foto WebP en un cuadro de 44 px pide el ancho chico, no la miniatura de 480', () => {
    const html = pintar({ src: `${OCI}/productos/${UUID}.webp`, anchos: [80, 160], sizes: '44px' })
    expect(html).toContain('w=80 80w')
    expect(html).not.toContain('_t.webp')
  })

  it('un logo PNG no pasa por el proxy (JPEG): perdería la transparencia', () => {
    const png = `${OCI}/Empredimientos/logo.png`
    const html = pintar({ src: png, anchos: [80, 160], sizes: '40px', conTransparencia: true })
    expect(html).toContain(`src="${png}"`)
    expect(html).not.toContain('/api/img')
  })

  it('un logo JPG sí pasa por el proxy, y uno WebP con miniatura usa la miniatura', () => {
    expect(pintar({ src: `${OCI}/Empredimientos/logo.jpg`, anchos: [80], sizes: '40px', conTransparencia: true })).toContain('/api/img')
    expect(pintar({ src: `${OCI}/productos/${UUID}.webp`, anchos: [80], sizes: '40px', conTransparencia: true })).toContain(`src="${OCI}/productos/${UUID}_t.webp"`)
  })
})

describe('N-014: foto principal de la ficha', () => {
  it('con priority se ve apenas llega (sin fundido), con prioridad alta y srcset', () => {
    const html = renderToStaticMarkup(createElement(OptimizedImage, { src: `${OCI}/productos/a.jpg`, anchos: [480, 800], sizes: '100vw', alt: 'x', priority: true }))
    expect(html).not.toContain('opacity-0')
    expect(html).toContain('fetchPriority="high"')
    expect(html).toContain('loading="eager"')
    expect(html).toContain('w=800 800w')
  })

  it('las fuentes no frenan el primer pintado', () => {
    const html = leer('index.html').replace(/<noscript>[\s\S]*?<\/noscript>/g, '')
    expect(html).not.toMatch(/rel="stylesheet" href="https:\/\/fonts/)
    expect(html).toMatch(/rel="preload" as="style" data-hc-fuentes/)
    expect(html).toContain('<script async src="/js/fuentes.js">')
  })
})

describe('N-014: precarga por ruta', () => {
  const chunk = (fileName: string, pagina: string | null, imports: string[] = []) => ({ fileName, facadeModuleId: pagina && `C:\\x\\src\\pages\\${pagina}`, imports })
  const chunks = [
    chunk('assets/home.js', 'HomePage.tsx', ['assets/base.js', 'assets/card.js']),
    chunk('assets/marcas.js', 'home\\marcasV2\\VistaMarcas.tsx', ['assets/card.js']),
    chunk('assets/ficha.js', 'ProductDetailPage.tsx', ['assets/card.js']),
    chunk('assets/tienda.js', 'tienda\\TiendaLayout.tsx'),
    chunk('assets/tiendaHome.js', 'tienda\\TiendaHomePage.tsx'),
    chunk('assets/tiendaFicha.js', 'tienda\\TiendaProductoPage.tsx'),
    chunk('assets/card.js', null, ['assets/base.js']),
    chunk('assets/base.js', null),
  ]

  it('sigue los imports en cadena, sin repetir ni pedir lo que el HTML ya trae', () => {
    const { a, r } = listaPrecarga(chunks, '<link rel="modulepreload" href="/assets/base.js">')
    expect(r.inicio.map((i) => a[i]).sort()).toEqual(['/assets/card.js', '/assets/home.js', '/assets/marcas.js'])
    expect(r.producto.map((i) => a[i]).sort()).toEqual(['/assets/card.js', '/assets/ficha.js'])
    expect(new Set(a).size).toBe(a.length)
  })

  it('si una página se mueve, el build falla en vez de perder la precarga', () => {
    expect(() => listaPrecarga(chunks.slice(1), '')).toThrow(/HomePage/)
  })
})

describe('N-048: con el contenido apagado no se pide nada', () => {
  beforeEach(() => { vi.spyOn(contenidoPublicoService, 'listar').mockResolvedValue(null) })
  afterEach(() => { vi.unstubAllEnvs(); vi.restoreAllMocks() })

  function estado(pedir?: boolean) {
    const cliente = new QueryClient()
    let r: ReturnType<typeof useContenidoLista> | null = null
    function Sonda() { r = useContenidoLista({ size: 6 }, pedir); return null }
    renderToStaticMarkup(createElement(QueryClientProvider, { client: cliente }, createElement(Sonda)))
    return r as unknown as ReturnType<typeof useContenidoLista>
  }

  it('apagado: la fila se oculta y no queda cargando', () => {
    vi.stubEnv('VITE_FF_CONTENIDO', '')
    expect(estado()).toMatchObject({ items: [], cargando: false, apagado: true })
  })

  it('encendido: queda cargando hasta que responda', () => {
    vi.stubEnv('VITE_FF_CONTENIDO', 'true')
    expect(estado()).toMatchObject({ cargando: true, apagado: false })
    expect(estado(false)).toMatchObject({ cargando: false, apagado: false })
  })

  it('tienda y ficha miran el mismo interruptor antes de pedir', () => {
    expect(leer('src/pages/tienda/contenidoTienda.ts')).toMatch(/if \(!slug \|\| !contenidoActivo\(\)\) return/)
  })
})

describe('N-052: robots y títulos', () => {
  it('robots.txt no anuncia rutas que dan 404 o están vacías', () => {
    const robots = leer('public/robots.txt')
    for (const ruta of ['/blog', '/comprar', '/tiendas']) expect(robots).not.toMatch(new RegExp(`^Allow: ${ruta}\\s*$`, 'm'))
    expect(robots).toMatch(/^Allow: \/\s*$/m)
    expect(robots).toContain('Sitemap: https://hotclick.lat/sitemap.xml')
  })

  it('cada ruta sin título propio tiene uno, distinto y traducido', () => {
    const rutas = ['/login', '/registro', '/carrito', '/checkout', '/wishlist', '/perfil', '/mis-pedidos']
    const claves = rutas.map((r) => claveTituloRuta(r))
    expect(claves).not.toContain(null)
    const valor = (t: object, clave: string | null) => (clave ?? '').split('.').reduce<unknown>((o, k) => (o as Record<string, unknown> | undefined)?.[k], t)
    for (const idioma of [es, en, pt]) {
      const textos = claves.map((c) => valor(idioma, c))
      expect(textos.every((x) => typeof x === 'string' && x.length > 0)).toBe(true)
      expect(new Set(textos).size).toBe(rutas.length)
    }
    expect(claveTituloRuta('/mis-pedidos/12')).toBe('misPedidos.titulo')
    expect(claveTituloRuta('/login/')).toBe('login.bienvenidaTitulo')
    // Estas pintan el suyo: dos <title> a la vez dejarían el equivocado.
    for (const r of ['/', '/productos/1', '/categorias', '/tienda/x/carrito']) expect(claveTituloRuta(r)).toBeNull()
  })

  it('la marca se escribe igual en los metadatos', () => {
    const html = leer('index.html')
    expect(html.slice(html.indexOf('HC_SEO_BLOCK_START'), html.indexOf('HC_SEO_BLOCK_END'))).not.toContain('HOTCLICK')
    for (const idioma of [es, en, pt]) {
      expect(JSON.stringify(idioma).match(/"(?:seoTit|metaTit)\w*":"[^"]*HOTCLICK/g)).toBeNull()
    }
  })
})
