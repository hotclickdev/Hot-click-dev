import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import type { CatalogCategoria } from './catalogoTipos'
import { construirFilasCategorias } from './categoryRowsFilas'

const p = (id: number, categoriaId?: number): Producto =>
  ({ id, nombre: `Producto ${id}`, precio: 1000, stock: 5, categoriaId }) as Producto

const cat = (id: number, nombre: string, padreId?: number): CatalogCategoria =>
  (padreId ? { id, nombreCategoria: nombre, padreId } : { id, nombreCategoria: nombre }) as CatalogCategoria

// Árbol de 3 niveles: Raíz > Hija A/B > Nieta A1/B1
const categorias = [
  cat(1, 'Raíz'),
  cat(2, 'Hija A', 1),
  cat(3, 'Hija B', 1),
  cat(4, 'Nieta A1', 2),
  cat(5, 'Nieta B1', 3),
]

describe('construirFilasCategorias', () => {
  it('la fila de la madre incluye sus productos propios después de las hijas', () => {
    const rows = construirFilasCategorias(
      [p(1, 2), p(2, 1)],
      categorias,
    )
    const madre = rows.find(r => String(r.catId) === '1')
    expect(madre?.type).toBe('parent')
    if (madre?.type !== 'parent') return
    expect(madre.childItems.map(i => i.childId)).toEqual([2, 1])
    const propias = madre.childItems[1]
    expect(propias.childName).toBe('Raíz')
    expect(propias.count).toBe(1)
    expect(madre.totalCount).toBe(2)
  })

  it('madre con hijas vacías y productos propios se muestra como fila leaf', () => {
    const rows = construirFilasCategorias([p(1, 1)], categorias)
    const madre = rows.find(r => String(r.catId) === '1')
    expect(madre?.type).toBe('leaf')
    expect(madre?.totalCount).toBe(1)
  })

  it('un producto en tercer nivel cuenta dentro de su hija (segundo nivel)', () => {
    const rows = construirFilasCategorias([p(1, 4)], categorias)
    const hijaA = rows.find(r => String(r.catId) === '1')
    expect(hijaA?.type).toBe('parent')
    if (hijaA?.type !== 'parent') return
    expect(hijaA.childItems.map(i => i.childId)).toEqual([2])
    expect(hijaA.childItems[0].count).toBe(1)
    expect(rows.some(r => r.catName === 'Otros productos')).toBe(false)
  })

  it('productos sin categoría van a «Otros productos»', () => {
    const rows = construirFilasCategorias([p(1)], categorias)
    const otros = rows.find(r => r.catName === 'Otros productos')
    expect(otros?.type).toBe('leaf')
    expect(otros?.totalCount).toBe(1)
  })

  it('productos con categoría inexistente van a «Otros productos»', () => {
    const rows = construirFilasCategorias([p(1, 99)], categorias)
    const otros = rows.find(r => r.catName === 'Otros productos')
    expect(otros?.totalCount).toBe(1)
  })

  it('empate en cantidad: las filas quedan ordenadas por nombre', () => {
    const raices = [cat(10, 'Zeta'), cat(11, 'Alfa')]
    const rows = construirFilasCategorias([p(1, 10), p(2, 11)], raices)
    expect(rows.map(r => r.catName)).toEqual(['Alfa', 'Zeta'])
  })

  it('cada producto cuenta una sola vez y la suma de filas es el total', () => {
    const products = [
      p(1, 1), // propio de la madre
      p(2, 2), // hija de segundo nivel
      p(3, 3), // hija de segundo nivel
      p(4, 4), // nieta (tercer nivel)
      p(5, 5), // nieta (tercer nivel)
      p(6), // sin categoría
      p(7, 99), // categoría inexistente
    ]
    const rows = construirFilasCategorias(products, categorias)
    expect(rows.reduce((s, r) => s + r.totalCount, 0)).toBe(products.length)
  })
})
