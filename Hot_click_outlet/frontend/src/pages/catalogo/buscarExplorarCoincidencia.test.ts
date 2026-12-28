import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import {
  filtrarExtras, filtrarProductosConsulta, FILTROS_EXTRA_VACIOS, leerRangoPrecio, partirCoincidencia,
  sugerenciasBusqueda, tiendasDelCatalogo,
} from './buscarExplorar'

const p = (id: number, nombre: string, extra: Partial<Producto> = {}): Producto =>
  ({ id, nombre, precio: 1000, stock: 5, categoriaNombre: 'Hogar', empresaNombre: 'Casa Luna 506', ...extra }) as Producto

const catalogo = [
  p(1, 'Café de altura tostado', { categoriaNombre: 'TV', empresaNombre: 'Casa Luna ' }),
  p(2, 'Casita de madera', { empresaNombre: ' Guanacaste Gifts' }),
  p(3, 'Sofá de sala dos plazas'),
  p(4, 'TV Samsung 43 pulgadas', { categoriaNombre: 'TV' }),
]

describe('tiendas con espacios', () => {
  const productos = [
    p(1, 'Taza azul', { empresaNombre: 'Casa Luna ' }),
    p(2, 'Taza roja', { empresaNombre: ' Casa Luna' }),
    p(3, 'Plato blanco', { empresaNombre: 'Otra Tienda' }),
  ]
  it('las tiendas del filtro salen sin espacios', () => {
    expect(tiendasDelCatalogo(productos).map((t) => t.nombre)).toEqual(['Casa Luna', 'Otra Tienda'])
  })
  it('elegir la tienda del filtro muestra sus productos', () => {
    const tienda = tiendasDelCatalogo(productos)[0].nombre
    expect(tienda).toBe('Casa Luna')
    expect(filtrarExtras(productos, { ...FILTROS_EXTRA_VACIOS, tiendas: new Set([tienda]) }).map((x) => x.id)).toEqual([1, 2])
  })
})

describe('sugerencias que dan resultados', () => {
  it('no sugiere una palabra a mitad de otra («cas» y «Guanacaste»)', () => {
    expect(sugerenciasBusqueda('cas', catalogo)).toEqual(['casita de madera'])
  })
  it('no sugiere una categoría corta sin resultados («sp» contra «SPA»)', () => {
    const sinSpa = [p(9, 'Silla de madera', { categoriaNombre: 'SPA' })]
    expect(sugerenciasBusqueda('sp', sinSpa)).toEqual([])
  })
  it('no sugiere una categoría corta que por sí sola no encuentra nada («sp» contra «SPO»)', () => {
    const conSpaghetti = [p(11, 'Spaghetti a la boloñesa', { categoriaNombre: 'SPO' })]
    expect(sugerenciasBusqueda('sp', conSpaghetti)).toEqual(['spaghetti a la boloñesa'])
  })
  it('sugiere la categoría corta si la búsqueda sí encuentra productos', () => {
    const conSpa = [p(10, 'Spa en casa', { categoriaNombre: 'SPA' })]
    expect(sugerenciasBusqueda('spa casa', conSpa)).toEqual(['spa', 'spa en casa'])
  })
  it('cada sugerencia buscada otra vez da productos en el mismo catálogo', () => {
    for (const consulta of ['cas', 'tv', 'sala', 'cafe']) {
      for (const sugerencia of sugerenciasBusqueda(consulta, catalogo)) {
        expect(filtrarProductosConsulta(catalogo, sugerencia)).not.toHaveLength(0)
      }
    }
  })
})

describe('partirCoincidencia', () => {
  const casos: Array<[string, string, [string, string, string]]> = [
    ['  Café con leche', 'cafe', ['  ', 'Café', ' con leche']],
    ['ca\u0301fe con leche', 'cafe', ['', 'ca\u0301fe', ' con leche']],
    ['cafe\u0301 con leche', 'cafe', ['', 'cafe\u0301', ' con leche']],
    ['Guanacaste', 'cas', ['Guanacaste', '', '']],
    ['Sillón verde', 'sillon', ['', 'Sillón', ' verde']],
  ]
  it('resalta la coincidencia solo al inicio de palabra, con o sin acentos', () => {
    for (const [texto, consulta, [antes, coincidencia, despues]] of casos) {
      expect(partirCoincidencia(texto, consulta)).toEqual({ antes, coincidencia, despues })
    }
  })
})

describe('leerRangoPrecio', () => {
  it('texto que no es número o negativo no da monto', () => {
    expect(leerRangoPrecio('abc|-5')).toEqual({ desde: null, hasta: null })
  })
  it('un trozo de solo espacios no cuenta como 0', () => {
    expect(leerRangoPrecio(' | ')).toEqual({ desde: null, hasta: null })
    expect(leerRangoPrecio(' |1000')).toEqual({ desde: null, hasta: 1000 })
  })
  it('un rango válido sigue funcionando', () => {
    expect(leerRangoPrecio('1000|35000')).toEqual({ desde: 1000, hasta: 35000 })
    expect(leerRangoPrecio('|35000')).toEqual({ desde: null, hasta: 35000 })
  })
})
