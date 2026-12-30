import { afterAll, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import type { Producto } from '@/types/producto'
import { FORMAS_PROVINCIA, SLUGS_PROVINCIA, normalizarProvincias, productosDeTienda, provinciasFueraDelTop, topProvincias, type Provincia } from './provinciasHelpers'
import MapaProvincias from './MapaProvincias'

const aqui = dirname(fileURLToPath(import.meta.url))
const tienda = (slug: string) => ({ slug, nombre: `Tienda ${slug}`, tagline: '', logoUrl: '' })
const prov = (slug: Provincia['slug'], n: number): Provincia => ({ slug, nombre: slug, tiendas: Array.from({ length: n }, (_, i) => tienda(`${slug}-${i}`)) })

function html(nodo: ReturnType<typeof createElement>): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(MemoryRouter, null, nodo)))
}

describe('provincias: datos de /api/public/seo/provincias', () => {
  it('normaliza con o sin sobre y descarta slugs raros y provincias sin tiendas', () => {
    const crudo = [
      { slug: 'heredia', nombre: 'Heredia', tiendas: [{ slug: 'a', nombre: 'A', tagline: null, logoUrl: null }] },
      { slug: 'marte', nombre: 'Marte', tiendas: [{ slug: 'b', nombre: 'B' }] },
      { slug: 'limon', nombre: 'Limón', tiendas: [] },
    ]
    const esperado = [{ slug: 'heredia', nombre: 'Heredia', tiendas: [{ slug: 'a', nombre: 'A', tagline: '', logoUrl: '' }] }]
    expect(normalizarProvincias(crudo)).toEqual(esperado)
    expect(normalizarProvincias({ success: true, data: crudo })).toEqual(esperado)
    expect(normalizarProvincias(null)).toEqual([])
  })

  it('Top 5 por cantidad de tiendas; empate según el orden del backend', () => {
    const lista = [prov('san-jose', 2), prov('alajuela', 5), prov('cartago', 2), prov('heredia', 1), prov('guanacaste', 3), prov('limon', 1)]
    expect(topProvincias(lista).map((p) => p.slug)).toEqual(['alajuela', 'guanacaste', 'san-jose', 'cartago', 'heredia'])
  })

  it('N-056: explica quién queda fuera del Top 5: por empate o por no tener tiendas', () => {
    const lista = [prov('alajuela', 1), prov('cartago', 1), prov('heredia', 1), prov('guanacaste', 1), prov('puntarenas', 1), prov('limon', 1)]
    expect(topProvincias(lista).map((p) => p.slug)).not.toContain('limon')
    expect(provinciasFueraDelTop(lista)).toEqual({ conTiendas: ['limon'], sinTiendas: ['San José'] })
    // Con una sola tienda San José entra: en un empate va primero.
    expect(topProvincias([prov('san-jose', 1), ...lista])[0].slug).toBe('san-jose')
  })

  it('productos de una tienda: sin agotados, primero con foto y máximo 4', () => {
    const p = (id: number, extra: Partial<Producto> = {}) => ({ id, nombre: `P${id}`, precio: 1000, stock: 3, imagenUrl: `f${id}.jpg`, empresaSlug: 'x', ...extra }) as Producto
    const catalogo = [p(1, { imagenUrl: '' }), p(2, { stock: 0 }), p(3), p(4), p(5), p(6), p(7, { empresaSlug: 'y' })]
    expect(productosDeTienda(catalogo, 'x').map((q) => q.id)).toEqual([3, 4, 5, 6])
  })

  it('el mapa dibuja las 7 provincias', () => {
    expect(Object.keys(FORMAS_PROVINCIA).sort()).toEqual([...SLUGS_PROVINCIA].sort())
  })
})

describe('MapaProvincias', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it('solo las provincias con tiendas son botones; acordeón cerrado al entrar', async () => {
    await i18n.changeLanguage('es')
    const marcado = html(createElement(MapaProvincias, { provincias: [prov('heredia', 2), prov('limon', 1)], catalogo: [] }))
    expect(marcado.match(/<path[^>]*role="button"/g)).toHaveLength(2)
    expect(marcado.match(/<path/g)).toHaveLength(7)
    expect(marcado).toContain('aria-label="heredia: 2 tiendas"')
    expect(marcado).toContain('aria-expanded="false"')
    expect(marcado).toContain('href="/tiendas/heredia"')
    expect(marcado).toContain('Ver las 2 tiendas de heredia')
    expect(marcado).not.toContain('bg-hc-n-100')
  })

  it('N-056: la regla del Top 5 y las provincias sin tiendas se dicen en la pantalla', async () => {
    await i18n.changeLanguage('es')
    const marcado = html(createElement(MapaProvincias, { provincias: [prov('heredia', 2), prov('limon', 1)], catalogo: [] }))
    expect(marcado).toContain('Son las provincias con más tiendas.')
    expect(marcado).toContain('Sin tiendas aún: San José, Alajuela, Cartago, Guanacaste y Puntarenas.')
    expect(marcado).not.toContain('También con tiendas')
  })

  it('sin provincias no dibuja nada', () => {
    expect(html(createElement(MapaProvincias, { provincias: [], catalogo: [] }))).toBe('')
  })

  it('orden de bloques: Colecciones, asistente, mapa y provincias', () => {
    const vista = readFileSync(resolve(aqui, 'VistaMarcas.tsx'), 'utf8')
    const pos = ['<BloqueColecciones', '<BloqueAsistente', '<MapaProvincias'].map((x) => vista.indexOf(x))
    expect(pos.every((x) => x > 0)).toBe(true)
    expect(pos).toEqual([...pos].sort((a, b) => a - b))
  })

  it('textos del mapa en es/en/pt', async () => {
    for (const [lng, texto] of [['es', '1 tienda'], ['en', '1 store'], ['pt', '1 loja']]) {
      await i18n.changeLanguage(lng)
      expect(i18n.t('marcasV2.provincias.cantidad', { count: 1 })).toBe(texto)
    }
  })
})
