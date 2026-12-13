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
import { CLAVES_COLECCION, armarColecciones, iniciales, tiendasDe } from './coleccionesHelpers'
import TarjetaColeccion from './TarjetaColeccion'

const aqui = dirname(fileURLToPath(import.meta.url))

const prod = (id: number, extra: Partial<Producto> = {}) => ({
  id, nombre: `Producto ${id}`, precio: 1000 * id, precioOferta: null, stock: 5, imagenUrl: `https://cdn.example/${id}.jpg`,
  categoriaNombre: 'Hogar', empresaNombre: `Tienda ${id % 3}`, empresaSlug: `tienda-${id % 3}`, destacado: false,
  ...extra,
}) as Producto

function html(nodo: ReturnType<typeof createElement>): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(MemoryRouter, null, nodo)))
}

describe('armarColecciones: reglas simples sobre el catálogo real', () => {
  it('agrupa por categoría sin tildes y omite las colecciones vacías', () => {
    const catalogo = [
      prod(1, { categoriaNombre: 'Café y Panadería' }),
      prod(2, { categoriaNombre: 'Decoración' }),
      prod(3, { categoriaNombre: 'Ropa de mujer' }),
    ]
    const claves = armarColecciones(catalogo).map((c) => c.clave)
    expect(claves).toEqual(['desayunoTico', 'casaLinda', 'estrenaRopa'])
  })

  it('respeta el orden del prototipo', () => {
    const catalogo = [
      prod(1, { categoriaNombre: 'Ropa' }),
      prod(2, { categoriaNombre: 'Regalos' }),
      prod(3, { categoriaNombre: 'Belleza', fechaCreacion: '2026-12-01T10:00:00' } as Partial<Producto>),
    ]
    const claves = armarColecciones(catalogo, [prod(4)]).map((c) => c.clave)
    const orden = claves.map((c) => CLAVES_COLECCION.indexOf(c))
    expect(orden).toEqual([...orden].sort((a, b) => a - b))
    expect(claves).toContain('recienLlegadas')
    expect(claves).toContain('lasMasQueridas')
  })

  it('sin fecha de alta no hay «Recién llegadas» y sin destacados no hay «Las más queridas»', () => {
    const claves = armarColecciones([prod(1), prod(2)]).map((c) => c.clave)
    expect(claves).not.toContain('recienLlegadas')
    expect(claves).not.toContain('lasMasQueridas')
  })

  it('saca los agotados y deja primero los productos con foto', () => {
    const catalogo = [prod(1, { imagenUrl: '' }), prod(2, { stock: 0 }), prod(3), prod(4)]
    const [hogar] = armarColecciones(catalogo)
    expect(hogar.productos.map((p) => p.id)).toEqual([3, 4, 1])
    expect(hogar.fotos).toEqual(['https://cdn.example/3.jpg', 'https://cdn.example/4.jpg'])
  })

  it('tiendas distintas e iniciales', () => {
    expect(tiendasDe([prod(1), prod(4), prod(2)]).map((t) => t.slug)).toEqual(['tienda-1', 'tienda-2'])
    expect(iniciales('Café de la Finca')).toBe('CF')
    expect(iniciales('Ana')).toBe('A')
  })
})

describe('TarjetaColeccion', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it('muestra nombre, descripción, 3 miniaturas con precio, iniciales y «Ver N tiendas»', async () => {
    await i18n.changeLanguage('es')
    const [c] = armarColecciones([prod(1), prod(2), prod(3), prod(5)])
    const marcado = html(createElement(TarjetaColeccion, { coleccion: c }))
    expect(marcado).toContain('Casa linda')
    expect(marcado).toContain('Hogar y decoración')
    expect(marcado.match(/href="\/productos\/\d+"/g)).toHaveLength(3)
    expect(marcado).toContain('Ver 3 tiendas')
    expect(marcado).toContain('IVA incluido')
    expect(marcado).toContain('aria-expanded="false"')
  })

  it('sin fotos no dibuja collage ni recuadros grises', () => {
    const [c] = armarColecciones([prod(1, { imagenUrl: '' }), prod(2, { imagenUrl: '' })])
    const marcado = html(createElement(TarjetaColeccion, { coleccion: c }))
    expect(marcado).not.toContain('<img')
    expect(marcado).not.toContain('bg-hc-n-100')
    expect(marcado).toContain('Producto 1')
  })

  it('una tienda: plural correcto en es/en/pt', async () => {
    for (const [lng, texto] of [['es', 'Ver 1 tienda'], ['en', 'See 1 store'], ['pt', 'Ver 1 loja']]) {
      await i18n.changeLanguage(lng)
      expect(i18n.t('marcasV2.verTiendas', { count: 1 })).toBe(texto)
    }
  })
})

describe('textos de marcasV2 en es, en y pt', () => {
  const leer = (lng: string) => JSON.parse(readFileSync(resolve(aqui, `../../../i18n/locales/${lng}.json`), 'utf8')).marcasV2
  const claves = (o: Record<string, unknown>, pre = ''): string[] =>
    Object.entries(o).flatMap(([k, v]) => (v && typeof v === 'object' ? claves(v as Record<string, unknown>, `${pre}${k}.`) : [`${pre}${k}`])).sort()

  it('las tres traducciones tienen las mismas claves y cubren todas las colecciones', () => {
    const es = claves(leer('es'))
    expect(claves(leer('en'))).toEqual(es)
    expect(claves(leer('pt'))).toEqual(es)
    for (const c of CLAVES_COLECCION) expect(es).toContain(`colecciones.${c}.nombre`)
  })

  it('la pestaña Marcas usa componentes propios, no el inicio viejo', () => {
    const home = readFileSync(resolve(aqui, '../../HomePage.tsx'), 'utf8')
    expect(home).toContain("{vista === 'marcas' && <VistaMarcas />}")
    expect(home).not.toMatch(/<HomeMarcas pestanas/)
    const vista = readFileSync(resolve(aqui, 'VistaMarcas.tsx'), 'utf8')
    expect(vista).not.toMatch(/ProductCard|CategoryTile|BannerDescubrir/)
  })
})
