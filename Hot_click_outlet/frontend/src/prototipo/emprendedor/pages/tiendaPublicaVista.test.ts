import { describe, expect, it } from 'vitest'
import type { ProductoEmprendedor } from '../types'
import { TODOS, categoriasPublicadas, filtrarProductos, normalizarTexto } from './tiendaPublicaVista'

function producto(nombre: string, categoria: string): ProductoEmprendedor {
  return {
    id: nombre,
    nombre,
    categoria,
    precio: 1000,
    precioCompra: 500,
    estado: 'Publicado',
    stock: 1,
    recienAgregado: false,
    descripcion: '',
  }
}

const publicados = [
  producto('Teclado mecánico', 'Tecnología'),
  producto('Camiseta de algodón', 'Ropa'),
  producto('Mouse inalámbrico', 'Tecnología'),
  producto('Café molido', 'Café'),
]

describe('categoriasPublicadas', () => {
  it('armado con las categorías reales, sin vacías ni repetidas', () => {
    expect(categoriasPublicadas(publicados)).toEqual(['Tecnología', 'Ropa', 'Café'])
  })
  it('devuelve la categoría única tal cual, o vacía si no hay publicados', () => {
    expect(categoriasPublicadas([producto('Café', 'Café')])).toEqual(['Café'])
    expect(categoriasPublicadas([])).toEqual([])
    expect(categoriasPublicadas([producto('Café', '')])).toEqual([])
  })
  it('ignora espacios de más y categorías repetidas', () => {
    expect(categoriasPublicadas([producto('A', ' Ropa '), producto('B', 'Ropa')])).toEqual(['Ropa'])
  })
})

describe('normalizarTexto', () => {
  it('sin mayúsculas ni tildes', () => {
    expect(normalizarTexto('Café Molido')).toBe('cafe molido')
    expect(normalizarTexto('CAMISETA')).toBe('camiseta')
  })
})

describe('filtrarProductos', () => {
  it('filtra por categoría', () => {
    const nombres = filtrarProductos(publicados, { categoria: 'Tecnología', busqueda: '' }).map((p) => p.nombre)
    expect(nombres).toEqual(['Teclado mecánico', 'Mouse inalámbrico'])
  })
  it('«Todos» muestra todos los publicados', () => {
    expect(filtrarProductos(publicados, { categoria: TODOS, busqueda: '' })).toHaveLength(4)
  })
  it('búsqueda sin distinguir mayúsculas ni tildes, combinada con la categoría', () => {
    expect(filtrarProductos(publicados, { categoria: TODOS, busqueda: 'CAFE' }).map((p) => p.nombre)).toEqual(['Café molido'])
    expect(filtrarProductos(publicados, { categoria: 'Tecnología', busqueda: 'teclado' }).map((p) => p.nombre)).toEqual(['Teclado mecánico'])
    expect(filtrarProductos(publicados, { categoria: 'Tecnología', busqueda: 'cafe' })).toEqual([])
  })
  it('coincide con la categoría aunque el producto tenga espacios de más', () => {
    const conEspacios = [producto('Camiseta de algodón', ' Ropa '), producto('Teclado mecánico', 'Tecnología')]
    expect(filtrarProductos(conEspacios, { categoria: 'Ropa', busqueda: '' }).map((p) => p.nombre)).toEqual(['Camiseta de algodón'])
  })
  it('sin coincidencias devuelve vacío', () => {
    expect(filtrarProductos(publicados, { categoria: TODOS, busqueda: 'zzz' })).toEqual([])
  })
})
