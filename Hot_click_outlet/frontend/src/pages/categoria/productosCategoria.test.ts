import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import {
  FILTROS_CATEGORIA_VACIOS, hayFiltrosCategoria, ORDENES_CATEGORIA, ordenDesdeUrl, productosVisibles,
} from './productosCategoria'

const producto = (id: number, precio: number, stock: number, empresaNombre: string) =>
  ({ id, nombre: `P${id}`, precio, stock, empresaNombre }) as Producto

const LISTA = [producto(1, 9000, 0, 'Luna'), producto(2, 5000, 3, 'Luna'), producto(3, 7000, 1, 'Sol')]
const ids = (lista: Producto[]) => lista.map((p) => p.id)

describe('productosVisibles', () => {
  it('por defecto muestra todo, con los agotados al final, y no toca la lista original', () => {
    expect(ids(productosVisibles(LISTA, FILTROS_CATEGORIA_VACIOS, 'default'))).toEqual([2, 3, 1])
    expect(ids(LISTA)).toEqual([1, 2, 3])
  })

  it('ordena por precio y filtra por precio, tienda y stock', () => {
    expect(ids(productosVisibles(LISTA, FILTROS_CATEGORIA_VACIOS, 'price_desc'))).toEqual([1, 3, 2])
    expect(ids(productosVisibles(LISTA, { ...FILTROS_CATEGORIA_VACIOS, priceMin: '6000', priceMax: '8000' }, 'default'))).toEqual([3])
    expect(ids(productosVisibles(LISTA, { ...FILTROS_CATEGORIA_VACIOS, soloConStock: true }, 'default'))).toEqual([2, 3])
    const tienda = { ...FILTROS_CATEGORIA_VACIOS, extras: { ...FILTROS_CATEGORIA_VACIOS.extras, tiendas: new Set(['Luna']) } }
    expect(ids(productosVisibles(LISTA, tienda, 'default'))).toEqual([2, 1])
    expect(hayFiltrosCategoria(tienda)).toBe(true)
    expect(hayFiltrosCategoria(FILTROS_CATEGORIA_VACIOS)).toBe(false)
  })
})

describe('ordenDesdeUrl', () => {
  it('acepta solo los órdenes de la página', () => {
    expect(ordenDesdeUrl(new URLSearchParams('sort=price_asc'))).toBe('price_asc')
    expect(ordenDesdeUrl(new URLSearchParams('sort=para_vos'))).toBe('default')
    expect(ordenDesdeUrl(new URLSearchParams('sort=x'))).toBe('default')
    expect(ORDENES_CATEGORIA.map((o) => o.value)).not.toContain('para_vos')
  })
})
