import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import '@/test/i18nTodosLosIdiomas'
import { ToastProvider } from '@/components/ui/Toast'
import api from '@/services/api'
import type { NegocioPublico } from '@/services/negocioService'
import { leerOcasiones, ocasionesService } from '@/services/ocasionesService'
import { parsePrecioFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import type { Producto } from '@/types/producto'
import VistaMarcas from '../marcasV2/VistaMarcas'
import HeroCorto from './HeroCorto'
import SeccionOcasiones, { ListaOcasiones } from './SeccionOcasiones'
import { rutaCategoriaInicio, rutaOcasion } from './destinosInicio'
import { OCASIONES, ocasionesVisibles } from './ocasionesInicio'
import { entradasPresupuesto } from './presupuestoInicio'
import { diaCostaRica, elegirNegociosInicio, fotosPorNegocio } from './seleccionNegocios'

const prod = (id: number, extra: Partial<Producto> = {}) => ({
  id, nombre: `Producto ${id}`, precio: 1000 * id, precioOferta: null, stock: 5, imagenUrl: `https://cdn.example/${id}.jpg`,
  empresaNombre: `Tienda ${id % 3}`, empresaSlug: `tienda-${id % 3}`, ...extra,
}) as Producto
const negocio = (n: number, productos = 3): NegocioPublico => ({ slug: `n${n}`, nombre: `Negocio ${n}`, logoUrl: '', categoria: 'Hogar', plan: 'PYME', productos })

function pintar(nodo: ReactNode, datos: [readonly unknown[], unknown][] = []) {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  for (const [clave, valor] of datos) cliente.setQueryData(clave, valor)
  return renderToStaticMarkup(createElement(QueryClientProvider, { client: cliente }, createElement(MemoryRouter, null, createElement(ToastProvider, null, nodo))))
}

afterEach(async () => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
  await i18n.changeLanguage('es')
})

describe('hero corto: siempre visible', () => {
  it('el título sale en el primer pintado, sin animación, observador ni parallax', () => {
    const html = pintar(createElement(HeroCorto, { principal: true }))
    expect(html).toMatch(/<h1 id="hero-titulo"[^>]*>Comprá a negocios ticos, sin vueltas<\/h1>/)
    expect(html).not.toMatch(/hc-observa|hc-reveal|hc-palabra|hc-parallax|hc-pop|opacity/)
  })

  it('es h1 solo en Marcas: Productos y Explorar ya tienen el suyo', () => {
    const html = pintar(createElement(HeroCorto, { principal: false }))
    expect(html).toContain('<h2 id="hero-titulo"')
    expect(html).not.toContain('<h1')
  })

  it('mientras cargan, los destacados ocupan lo mismo que las tarjetas (CLS)', () => {
    const cargando = pintar(createElement(HeroCorto, { principal: true }))
    expect(cargando.match(/data-testid="destacado-esqueleto"/g)).toHaveLength(4)
    expect(cargando).toContain('h-[66px]')
    const listo = pintar(createElement(HeroCorto, { principal: true }), [[['home', 'destacados'], [1, 2, 3, 4].map((n) => prod(n))], [['home', 'catalogo', 24], []]])
    expect(listo.match(/href="\/productos\/\d+"/g)).toHaveLength(4)
    expect(listo).toContain('h-[66px]')
  })

  it('da entrada a foto, favoritos, seguimiento del pedido y asistente', () => {
    const html = pintar(createElement(HeroCorto, { principal: true }))
    for (const href of ['/buscar/foto', '/wishlist', '/mis-pedidos']) expect(html).toContain(`href="${href}"`)
    expect(html).toContain('aria-label="Preguntar al asistente"')
  })
})

describe('orden de las secciones de Marcas', () => {
  it('negocios, categorías, ocasiones, presupuesto, ofertas, asistente y confianza', () => {
    // `HomeSeo` arma los datos estructurados con el origen del sitio.
    vi.stubGlobal('location', { origin: 'https://hotclick.lat' })
    vi.stubEnv('VITE_FF_OCASIONES', 'true')
    const catalogo = [1, 2, 3, 4, 5, 6].map((n) => prod(n, n === 2 ? { precioOferta: 500 } : {}))
    const html = pintar(createElement(VistaMarcas), [
      [['home', 'destacados'], []], [['home', 'catalogo', 24], catalogo], [['marcas', 'catalogo', 50], catalogo],
      [['home', 'carrusel', 'negocios', 5], []], [['inicio', 'negocios', 200], [negocio(1)]],
      [['categorias-con-productos'], [{ id: 1, nombre: 'Hogar', cantidad: 3, fotoUrl: null }]],
      [['inicio', 'ocasiones'], [{ slug: 'regalar', nombre: 'Regalar' }]],
    ])
    const ids = ['inicio-negocios', 'home-categorias', 'inicio-ocasiones', 'inicio-presupuesto', 'inicio-ofertas', 'marcas-asistente', 'home-confianza']
    const pos = ids.map((id) => html.indexOf(`id="${id}"`))
    expect(pos.every((x) => x >= 0), JSON.stringify(pos)).toBe(true)
    expect(pos).toEqual([...pos].sort((a, b) => a - b))
    expect(html).not.toContain('home-nuevos')
    // El carrusel sigue, dentro de la sección de negocios.
    const carrusel = html.indexOf('aria-roledescription="carrusel"')
    expect(carrusel).toBeGreaterThan(pos[0])
    expect(carrusel).toBeLessThan(pos[1])
  })
})

describe('elegirNegociosInicio', () => {
  const lista = Array.from({ length: 8 }, (_, i) => negocio(i))
  const slugs = (dia: number) => elegirNegociosInicio(lista, dia).map((n) => n.slug)

  it('6 distintos, estables en el día y rotando al siguiente', () => {
    expect(slugs(0)).toEqual(['n0', 'n1', 'n2', 'n3', 'n4', 'n5'])
    expect(slugs(0)).toEqual(slugs(0))
    expect(slugs(1)).toEqual(['n6', 'n7', 'n0', 'n1', 'n2', 'n3'])
  })

  it('primero los que tienen productos; sin repetidos ni nombres vacíos', () => {
    const elegidos = elegirNegociosInicio([negocio(1, 0), negocio(2), negocio(2), { ...negocio(3), nombre: ' ' }], 5)
    expect(elegidos.map((n) => n.slug)).toEqual(['n2', 'n1'])
    expect(elegirNegociosInicio([], 5)).toEqual([])
  })

  it('el día cambia a medianoche de Costa Rica (06:00 UTC)', () => {
    const antes = diaCostaRica(Date.UTC(2026, 11, 24, 5, 59))
    expect(diaCostaRica(Date.UTC(2026, 11, 24, 6, 0))).toBe(antes + 1)
  })

  it('la foto es la del primer producto con foto', () => {
    const fotos = fotosPorNegocio([prod(3, { imagenUrl: '' }), prod(6), prod(1)])
    expect(fotos.get('tienda-0')).toBe('https://cdn.example/6.jpg')
    expect(fotos.has('tienda-2')).toBe(false)
  })
})

describe('ocasiones', () => {
  it('son las 12 aprobadas, en orden, y con nombre en los tres idiomas', async () => {
    expect(OCASIONES.map((o) => o.slug)).toEqual(['regalar', 'celebrar', 'antojo', 'para-mama', 'para-papa', 'con-amor', 'aventura', 'cuidarme', 'fiesta-en-casa', 'hogar-nuevo', 'mascotas', 'para-hoy'])
    for (const lng of ['es', 'en', 'pt']) {
      await i18n.changeLanguage(lng)
      for (const o of OCASIONES) expect(i18n.exists(`inicio.ocasiones.nombres.${o.slug}`), `${lng} ${o.slug}`).toBe(true)
    }
  })

  it('una respuesta que no es una lista se lee como «sin ocasiones»', () => {
    for (const raro of [null, undefined, '<!doctype html>', { data: 1 }, [null, 3, { nombre: 'x' }, { slug: '../admin' }]]) expect(leerOcasiones(raro)).toEqual([])
    expect(leerOcasiones([{ slug: 'antojo', nombre: ' Antojo ' }, { slug: 'antojo' }])).toEqual([{ slug: 'antojo', nombre: 'Antojo' }])
  })

  it('sin endpoint (404) la consulta falla y la sección no se dibuja', async () => {
    vi.spyOn(api, 'get').mockRejectedValue({ response: { status: 404 } })
    await expect(ocasionesService.listar()).rejects.toEqual({ response: { status: 404 } })
    expect(pintar(createElement(SeccionOcasiones))).not.toContain('<section')
    expect(pintar(createElement(SeccionOcasiones), [[['inicio', 'ocasiones'], []]])).not.toContain('<section')
  })

  it('apagada por bandera (por defecto) la sección no existe aunque haya datos', () => {
    expect(pintar(createElement(SeccionOcasiones), [[['inicio', 'ocasiones'], [{ slug: 'regalar', nombre: 'Regalar' }]]])).not.toContain('<section')
  })

  it('con datos respeta el orden aprobado, enlaza al catálogo y ofrece ver todas', () => {
    const todas = ocasionesVisibles([...OCASIONES].reverse().map((o) => ({ slug: o.slug, nombre: '' })))
    expect(todas.map((o) => o.slug)).toEqual(OCASIONES.map((o) => o.slug))
    expect(ocasionesVisibles([{ slug: 'inventada', nombre: 'X' }])).toEqual([])
    const html = pintar(createElement(ListaOcasiones, { ocasiones: todas }))
    expect(html.match(/href="\/productos\?ocasion=/g)).toHaveLength(12)
    expect(html).toContain('Ver las 12')
    expect(rutaOcasion('para-mama')).toBe('/productos?ocasion=para-mama')
    expect(rutaCategoriaInicio('velas-y-aromas')).toBe('/categoria/velas-y-aromas')
  })
})

describe('presupuesto sin cifras', () => {
  const entra = (p: Producto, to: string) => {
    const q = new URLSearchParams(to.split('?')[1])
    const min = parsePrecioFromSearchParams(q, 'precioMin')
    const max = parsePrecioFromSearchParams(q, 'precioMax')
    return (!min || p.precio >= Number(min)) && (!max || p.precio <= Number(max))
  }

  it('parte el catálogo en tres tramos que no se pisan y ninguno queda vacío', () => {
    const catalogo = [1, 2, 3, 4, 5, 6, 7].map((n) => prod(n))
    const entradas = entradasPresupuesto(catalogo)
    expect(entradas.map((e) => e.clave)).toEqual(['chiquito', 'especial', 'grande'])
    for (const e of entradas) expect(catalogo.some((p) => entra(p, e.to)), e.clave).toBe(true)
    for (const p of catalogo) expect(entradas.filter((e) => entra(p, e.to))).toHaveLength(1)
  })

  it('no hay entradas si los precios no alcanzan; agotados y a cotizar no cuentan', () => {
    expect(entradasPresupuesto([prod(1), prod(2)])).toEqual([])
    expect(entradasPresupuesto([1, 2, 3, 4].map((n) => prod(n, { precio: 5000 })))).toEqual([])
    expect(entradasPresupuesto([prod(1), prod(2), prod(3, { stock: 0 }), prod(4, { esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION' })])).toEqual([])
  })

  it('el catálogo solo acepta enteros en la URL', () => {
    const leer = (v: string) => parsePrecioFromSearchParams(new URLSearchParams({ precioMax: v }), 'precioMax')
    expect(leer('15000')).toBe('15000')
    for (const v of ['', '-5', '1e9', '1.5', '<script>']) expect(leer(v)).toBe('')
  })
})
