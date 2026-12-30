import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import {
  FILTROS_LISTADO_VACIOS, aplicarFiltrosListado, chipTrasQuitar, esBusquedaOAsistente, filtrosDeUrl, hayFiltrosListado, normalizarTienda, opcionesDeListado,
  paramsConFiltro, textoDeChip, TIENDA_MAX,
} from './listadoFiltros'

const CATEGORIAS = [
  { id: 7, slug: 'tecnologia', nombreOriginal: 'Tecnología' },
  { id: 9, slug: 'ropa-y-moda', nombreOriginal: 'Ropa y Moda' },
]

const p = (id: number, extra: Partial<Producto>): Producto => ({
  id, nombre: `P${id}`, precio: 1000, stock: 5, ...extra,
} as unknown as Producto)

const PRODUCTOS = [
  p(1, { precio: 9000, empresaSlug: 'ticotech', empresaNombre: 'TicoTech', marcaId: 3, marcaNombre: 'Acme' }),
  p(2, { precio: 3000, empresaSlug: 'casa-verde', empresaNombre: 'Casa Verde', marcaId: 3, marcaNombre: 'Acme' }),
  p(3, { precio: 6000, empresaSlug: 'ticotech', empresaNombre: 'TicoTech', stock: 0 }),
  p(4, { precio: 1500, empresaSlug: 'ticotech', empresaNombre: 'TicoTech', marcaId: 8, marcaNombre: 'Zeta' }),
]

describe('filtrosDeUrl', () => {
  it('sin parámetros no hay filtros', () => {
    expect(filtrosDeUrl(new URLSearchParams(), CATEGORIAS)).toEqual(FILTROS_LISTADO_VACIOS)
  })

  it('lee categoría, marca, tienda, tope y orden', () => {
    const f = filtrosDeUrl(new URLSearchParams('categoria=tecnologia&marcaId=3&tienda=ticotech&max=5000&sort=price_asc'), CATEGORIAS)
    expect(f).toEqual({ categoria: 'tecnologia', marcaId: '3', tienda: 'ticotech', max: 5000, orden: 'price_asc' })
  })

  it('acepta los enlaces viejos: ?cat=<id>, nombre y ?marcas=', () => {
    expect(filtrosDeUrl(new URLSearchParams('cat=9'), CATEGORIAS).categoria).toBe('ropa-y-moda')
    expect(filtrosDeUrl(new URLSearchParams('categoria=Ropa%20y%20Moda'), CATEGORIAS).categoria).toBe('ropa-y-moda')
    expect(filtrosDeUrl(new URLSearchParams('marcas=3,8'), CATEGORIAS).marcaId).toBe('3')
  })

  it('ignora valores inválidos (categoría inventada, tope no numérico o negativo, orden raro, para_vos)', () => {
    const f = filtrosDeUrl(new URLSearchParams('categoria=inventada&max=abc&marcaId=x&sort=para_vos'), CATEGORIAS)
    expect(f).toEqual(FILTROS_LISTADO_VACIOS)
    expect(filtrosDeUrl(new URLSearchParams('max=-5'), CATEGORIAS).max).toBeNull()
    expect(filtrosDeUrl(new URLSearchParams('max=0'), CATEGORIAS).max).toBeNull()
  })
})

describe('marca en la URL (M4)', () => {
  it.each([['marcaId=0003', '3'], ['marcas=0003,8', '3'], ['marcaId=0', ''], ['marcaId=-3', ''], [`marcaId=${'9'.repeat(80)}`, '']])('%s -> «%s»', (qs, esperado) => {
    expect(filtrosDeUrl(new URLSearchParams(qs), CATEGORIAS).marcaId).toBe(esperado)
  })
})

describe('chipTrasQuitar (M1: a dónde va el foco)', () => {
  it('va al siguiente; si era el último, al anterior; si no queda ninguno, null', () => {
    expect(chipTrasQuitar(['categoria', 'tienda', 'max'], 'categoria')).toBe('tienda')
    expect(chipTrasQuitar(['categoria', 'tienda', 'max'], 'max')).toBe('tienda')
    expect(chipTrasQuitar(['tienda'], 'tienda')).toBeNull()
  })
})

describe('paramsConFiltro', () => {
  const base = { ...FILTROS_LISTADO_VACIOS, categoria: 'tecnologia', max: 5000 }

  it('cambia un filtro, conserva utm_* y vuelve a la página 1', () => {
    const out = paramsConFiltro(new URLSearchParams('categoria=tecnologia&max=5000&utm_source=ig&page=3'), { tienda: 'ticotech' }, base)
    expect(out.get('categoria')).toBe('tecnologia')
    expect(out.get('max')).toBe('5000')
    expect(out.get('tienda')).toBe('ticotech')
    expect(out.get('utm_source')).toBe('ig')
    expect(out.has('page')).toBe(false)
  })

  it('quitar un filtro lo borra de la URL y el orden por defecto no se escribe', () => {
    const out = paramsConFiltro(new URLSearchParams('categoria=tecnologia&max=5000&sort=name'), { max: null, orden: 'default' }, { ...base, orden: 'name' })
    expect(out.toString()).toBe('categoria=tecnologia')
  })

  it('reescribe ?cat= viejo como ?categoria=<slug>', () => {
    const out = paramsConFiltro(new URLSearchParams('cat=9'), {}, { ...FILTROS_LISTADO_VACIOS, categoria: 'ropa-y-moda' })
    expect(out.toString()).toBe('categoria=ropa-y-moda')
  })
})

describe('aplicarFiltrosListado', () => {
  it('filtra por tienda, marca y precio máximo (inclusive)', () => {
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, tienda: 'ticotech' }).map((x) => x.id).sort()).toEqual([1, 3, 4])
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, marcaId: '3' }).map((x) => x.id).sort()).toEqual([1, 2])
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, max: 3000 }).map((x) => x.id).sort()).toEqual([2, 4])
  })

  it('combina filtros', () => {
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, tienda: 'ticotech', max: 6000 }).map((x) => x.id).sort()).toEqual([3, 4])
  })

  it('orden por defecto: agotados al final; por precio, ascendente y descendente', () => {
    expect(aplicarFiltrosListado(PRODUCTOS, FILTROS_LISTADO_VACIOS).map((x) => x.id)).toEqual([1, 2, 4, 3])
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, orden: 'price_asc' }).map((x) => x.id)).toEqual([4, 2, 3, 1])
    expect(aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, orden: 'price_desc' }).map((x) => x.id)).toEqual([1, 3, 2, 4])
  })

  it('no modifica la lista de entrada', () => {
    const copia = [...PRODUCTOS]
    aplicarFiltrosListado(PRODUCTOS, { ...FILTROS_LISTADO_VACIOS, orden: 'price_asc' })
    expect(PRODUCTOS).toEqual(copia)
  })
})

describe('opcionesDeListado y hayFiltrosListado', () => {
  it('cuenta tiendas y marcas reales (sin marca no cuenta) y ordena por cantidad', () => {
    const { tiendas, marcas } = opcionesDeListado(PRODUCTOS)
    expect(tiendas).toEqual([
      { valor: 'ticotech', nombre: 'TicoTech', cantidad: 3 },
      { valor: 'casa-verde', nombre: 'Casa Verde', cantidad: 1 },
    ])
    expect(marcas).toEqual([
      { valor: '3', nombre: 'Acme', cantidad: 2 },
      { valor: '8', nombre: 'Zeta', cantidad: 1 },
    ])
  })

  it('el orden no cuenta como filtro', () => {
    expect(hayFiltrosListado({ ...FILTROS_LISTADO_VACIOS, orden: 'name' })).toBe(false)
    expect(hayFiltrosListado({ ...FILTROS_LISTADO_VACIOS, max: 1 })).toBe(true)
  })
})

describe('esBusquedaOAsistente (qué sigue en la pantalla de resultados de siempre)', () => {
  it.each([
    ['search=silla', true],
    ['q=silla', true],
    ['ai=1&q=Hola', true],
    ['sort=para_vos', true],
    ['', false],
    ['categoria=tecnologia', false],
    ['marcaId=3&marcaNombre=Acme', false],
    ['search=', false],
  ])('%s -> %s', (qs, esperado) => {
    expect(esBusquedaOAsistente(new URLSearchParams(qs))).toBe(esperado)
  })
})

describe('normalizarTienda', () => {
  it('recorta, junta espacios y quita caracteres de control', () => {
    expect(normalizarTienda('  casa \n\t verde  ')).toBe('casa verde')
    expect(normalizarTienda('x'.repeat(500))).toHaveLength(TIENDA_MAX)
  })
  it.each([61, 70, 100])('A1: un slug de %i caracteres se lee entero, filtra y sigue en la URL', (largo) => {
    const slug = 'a'.repeat(largo)
    const f = filtrosDeUrl(new URLSearchParams({ tienda: slug }), CATEGORIAS)
    expect(f.tienda).toBe(slug)
    expect(aplicarFiltrosListado([...PRODUCTOS, p(9, { empresaSlug: slug })], f).map((x) => x.id)).toEqual([9])
    expect(paramsConFiltro(new URLSearchParams(), { max: 1000 }, f).get('tienda')).toBe(slug)
  })
  it('el chip recorta solo lo que se muestra', () => {
    expect(textoDeChip('Casa Verde')).toBe('Casa Verde')
    expect(textoDeChip('a'.repeat(60))).toHaveLength(60)
    expect(textoDeChip('a'.repeat(100))).toBe(`${'a'.repeat(59)}…`)
  })
  it('filtrosDeUrl aplica el límite a ?tienda=', () => {
    expect(filtrosDeUrl(new URLSearchParams({ tienda: 'a'.repeat(200) }), CATEGORIAS).tienda).toHaveLength(TIENDA_MAX)
  })
})
