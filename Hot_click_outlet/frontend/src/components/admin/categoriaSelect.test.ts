import { describe, expect, it } from 'vitest'
import { ariaLabelNivel, rutaCategoria } from './categoriaPath'

const categorias = [
  { id: 1, nombreCategoria: 'Ropa', padreId: null },
  { id: 2, nombreCategoria: 'Camisas', padreId: 1 },
  { id: 3, nombreCategoria: 'Oxford', padreId: 2 },
]

describe('rutaCategoria', () => {
  it('arma la ruta completa de tres niveles', () => {
    expect(rutaCategoria(3, categorias)).toEqual(['1', '2', '3'])
    expect(rutaCategoria('3', categorias)).toEqual(['1', '2', '3'])
    expect(rutaCategoria(1, categorias)).toEqual(['1'])
  })

  it('calcula el camino aunque la lista llegue después', () => {
    expect(rutaCategoria(3, [])).toEqual([])
    expect(rutaCategoria(3, categorias)).toEqual(['1', '2', '3'])
  })

  it('trata como primer nivel una categoría cuyo padre no está en la lista', () => {
    const conSuelta = [...categorias, { id: 9, nombreCategoria: 'Suelta', padreId: 999 }]
    expect(rutaCategoria(9, conSuelta)).toEqual(['9'])
  })

  it('corta la ruta cuando dos categorías son padre una de otra', () => {
    const conCiclo = [
      { id: 4, nombreCategoria: 'A', padreId: 5 },
      { id: 5, nombreCategoria: 'B', padreId: 4 },
    ]
    expect(rutaCategoria(4, conCiclo)).toEqual(['5', '4'])
    expect(rutaCategoria(7, [{ id: 7, nombreCategoria: 'A', padreId: 7 }])).toEqual(['7'])
  })

  it('devuelve ruta vacía si la categoría ya no existe en la lista', () => {
    expect(rutaCategoria(99, categorias)).toEqual([])
  })

  it('devuelve ruta vacía sin value', () => {
    expect(rutaCategoria(null, categorias)).toEqual([])
    expect(rutaCategoria(undefined, categorias)).toEqual([])
    expect(rutaCategoria('', categorias)).toEqual([])
  })
})

describe('ariaLabelNivel', () => {
  it('etiqueta los niveles para el lector de pantalla', () => {
    expect(ariaLabelNivel(0)).toBe('Categoría')
    expect(ariaLabelNivel(1)).toBe('Subcategoría, nivel 2')
    expect(ariaLabelNivel(2)).toBe('nivel 3')
    expect(ariaLabelNivel(3)).toBe('nivel 4')
  })
})
