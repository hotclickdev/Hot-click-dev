import { describe, expect, it } from 'vitest'
import { leerCategoriaPublica, leerCategoriasConProductos } from './categoriaCatalogoService'

describe('leerCategoriaPublica', () => {
  it('deja pasar una categoría completa y rechaza otra forma', () => {
    const categoria = { id: 3, slug: 'hogar', nombre: 'Hogar', fotoUrl: null, productos: 0, totalNegocios: 0, negocios: [] }
    expect(leerCategoriaPublica(categoria)).toBe(categoria)
    for (const mala of [null, [], {}, { slug: 'hogar', nombre: 'Hogar' }]) expect(() => leerCategoriaPublica(mala)).toThrow(TypeError)
  })
})

describe('leerCategoriasConProductos', () => {
  it('conserva las filas válidas y normaliza la foto', () => {
    const filas = leerCategoriasConProductos([
      { id: 3, nombre: 'Hogar', slug: 'hogar', cantidad: 12, fotoUrl: 'hogar.jpg' },
      { id: 4, nombre: 'Mascotas', slug: 'mascotas', cantidad: 2 },
    ])
    expect(filas).toEqual([
      { id: 3, nombre: 'Hogar', slug: 'hogar', cantidad: 12, fotoUrl: 'hogar.jpg' },
      { id: 4, nombre: 'Mascotas', slug: 'mascotas', cantidad: 2, fotoUrl: null },
    ])
  })

  it('descarta respuestas que no son lista y filas incompletas', () => {
    expect(leerCategoriasConProductos({ content: [] })).toEqual([])
    expect(leerCategoriasConProductos([{ id: '1', nombre: 'X', cantidad: 1 }, null])).toEqual([])
  })
})
