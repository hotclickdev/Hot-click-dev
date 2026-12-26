import { describe, expect, it } from 'vitest'
import { paginaEnRango, parsePageFromSearchParams } from '@/pages/catalogo/catalogoFiltros'
import { leerNegociosOcasion, leerOcasiones, leerProductosOcasion, leerSlugs } from '@/services/ocasionService'
import { alternarOcasion, idProductoValido, mismasOcasiones, nombreOcasion, productoParaTarjeta, rutaOcasion } from './ocasionHelpers'

const regalar = { slug: 'regalar', nombreEs: 'Regalar', nombreEn: 'Gift ideas', nombrePt: 'Presentear' }

describe('nombreOcasion', () => {
  it('elige el idioma activo y cae a español', () => {
    expect(nombreOcasion(regalar, 'es-CR')).toBe('Regalar')
    expect(nombreOcasion(regalar, 'en')).toBe('Gift ideas')
    expect(nombreOcasion(regalar, 'pt-BR')).toBe('Presentear')
    expect(nombreOcasion({ ...regalar, nombreEn: ' ' }, 'en')).toBe('Regalar')
    expect(nombreOcasion({ slug: 'x', nombreEs: '', nombreEn: '', nombrePt: '' }, 'es')).toBe('x')
  })
})

describe('alternarOcasion (tope de 3)', () => {
  it('suma, quita y respeta el máximo', () => {
    expect(alternarOcasion([], 'a')).toEqual(['a'])
    expect(alternarOcasion(['a', 'b'], 'a')).toEqual(['b'])
    expect(alternarOcasion(['a', 'b', 'c'], 'd')).toEqual(['a', 'b', 'c'])
    expect(alternarOcasion(['a', 'b', 'c'], 'c')).toEqual(['a', 'b'])
  })
  it('compara sin importar el orden', () => {
    expect(mismasOcasiones(['a', 'b'], ['b', 'a'])).toBe(true)
    expect(mismasOcasiones(['a'], ['a', 'b'])).toBe(false)
  })
})

describe('idProductoValido', () => {
  it('solo enteros positivos', () => {
    expect(idProductoValido(' 123 ')).toBe(123)
    for (const mala of ['', '0', '-4', '1.5', 'abc', '12a', '1'.repeat(13)]) expect(idProductoValido(mala)).toBeNull()
  })
})

describe('productoParaTarjeta', () => {
  const base = { id: 7, nombre: 'Taza', precio: 5000, precioAnterior: null, aCotizar: false, imagenUrl: null, negocioSlug: 'n', negocioNombre: 'Neg' }
  it('sin oferta usa el precio tal cual', () => {
    const p = productoParaTarjeta(base)
    expect(p.precio).toBe(5000)
    expect(p.precioOferta).toBeNull()
    expect(p.empresaNombre).toBe('Neg')
  })
  it('con oferta: lista = precioAnterior y oferta = precio cobrado', () => {
    const p = productoParaTarjeta({ ...base, precio: 4000, precioAnterior: 5000 })
    expect(p.precio).toBe(5000)
    expect(p.precioOferta).toBe(4000)
  })
  it('a cotizar no es compra directa y no tiene precio', () => {
    const p = productoParaTarjeta({ ...base, precio: null, aCotizar: true })
    expect(p).toMatchObject({ esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION', precioOferta: null })
  })
})

describe('lectores de la API', () => {
  it('toleran datos raros sin romper', () => {
    expect(leerOcasiones(null)).toEqual([])
    expect(leerOcasiones([{ slug: 'a', nombreEs: 'A' }, { nombreEs: 'sin slug' }, 4])).toHaveLength(1)
    expect(leerSlugs({ slugs: ['a', 3, 'b'] })).toEqual(['a', 'b'])
    expect(leerSlugs(undefined)).toEqual([])
  })
  it('leen la página de Spring', () => {
    const prod = leerProductosOcasion({ content: [{ id: 1, nombre: 'X', precio: 10, aCotizar: false }, { id: 'no' }], totalElements: 30, totalPages: 2, number: 1 })
    expect(prod).toMatchObject({ total: 30, paginas: 2, pagina: 1 })
    expect(prod.items).toHaveLength(1)
    const neg = leerNegociosOcasion({ content: [{ slug: 'n', nombre: 'N', productos: 3 }] })
    expect(neg.items[0]).toMatchObject({ slug: 'n', logoUrl: null, productos: 3 })
    expect(leerNegociosOcasion(undefined)).toMatchObject({ items: [], total: 0, paginas: 1 })
  })
  it('rutaOcasion codifica el slug', () => {
    expect(rutaOcasion('para-mama')).toBe('/ocasion/para-mama')
    expect(rutaOcasion('a/b')).toBe('/ocasion/a%2Fb')
  })
  it('mismasOcasiones ignora el orden y distingue listas distintas', () => {
    expect(mismasOcasiones(['b', 'a'], ['a', 'b'])).toBe(true)
    expect(mismasOcasiones(['a'], ['a', 'b'])).toBe(false)
    expect(mismasOcasiones([], [])).toBe(true)
  })
  it('la página de la URL se acota al total real (996-3)', () => {
    const url = (q: string) => parsePageFromSearchParams(new URLSearchParams(q))
    expect(paginaEnRango(url('page=999'), 2)).toBe(1)
    expect(paginaEnRango(url('page=abc'), 2)).toBe(0)
    expect(paginaEnRango(url('page=-3'), 2)).toBe(0)
    expect(paginaEnRango(url('page=2'), 5)).toBe(1)
  })
})
