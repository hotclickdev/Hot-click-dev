import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { productService } from '@/services/productService'
import type { Producto } from '@/types/producto'
import { componerPagina, separarDestacado } from './navV2Helpers'

/**
 * «Elegido de la semana» / «Recomendado» (decisión del dueño): el distintivo ya no va fijo en el 1.º (modo A) ni en el
 * 6.º (modo C) producto de la lista. Solo lo lleva un producto que HotClick marcó como destacado (`destacado`, que solo
 * cambia el ADMIN); si la página no trae ninguno, no hay distintivo.
 *
 * Los productos pasan por el interceptor real de `services/api.ts` y por `productService.getAll`: el servidor responde
 * `GET /api/productos` con `ResponseDTO.success(…, Page)` y cada producto trae `destacado` como booleano (o nulo).
 */
type FilaServidor = { id: number; nombreProducto: string; precioVenta: number; destacado: boolean | null; empresaNombre: string; empresaSlug: string }

const fila = (id: number, destacado: boolean | null = false): FilaServidor => ({
  id,
  nombreProducto: `Producto ${id}`,
  precioVenta: 5000,
  destacado,
  empresaNombre: 'Café Sol',
  empresaSlug: 'cafe-sol',
})

const servidor = (content: FilaServidor[]): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: 'Productos obtenidos', data: { content, totalPages: 1, totalElements: content.length, number: 0, size: 24 } },
  headers: {},
  config,
})

afterEach(() => { delete api.defaults.adapter })

async function paginaDelServidor(content: FilaServidor[]): Promise<Producto[]> {
  api.defaults.adapter = servidor(content)
  const r = await productService.getAll(0, 24)
  const page = r.data as { content?: Producto[] } | Producto[]
  return Array.isArray(page) ? page : page.content ?? []
}

const grandes = (b: ReturnType<typeof componerPagina>) => b.piezas.filter((x) => x.tipo === 'grande')

describe('distintivo «Elegido de la semana» / «Recomendado»', () => {
  it('sin ningún destacado no hay distintivo en ningún modo (antes iba fijo en el 1.º y el 6.º)', async () => {
    const items = await paginaDelServidor(Array.from({ length: 12 }, (_, i) => fila(i + 1, i % 3 === 0 ? null : false)))
    expect(items).toHaveLength(12)
    for (const modo of ['A', 'B', 'C'] as const) {
      const b = componerPagina(items, modo)
      expect(grandes(b), modo).toEqual([])
      expect(b.productos.length).toBeGreaterThan(0)
    }
  })

  it('modo A: «Elegido de la semana» es el producto destacado, aunque venga 5.º en la lista', async () => {
    const items = await paginaDelServidor(Array.from({ length: 12 }, (_, i) => fila(i + 1, i + 1 === 5)))
    const [grande] = grandes(componerPagina(items, 'A'))
    expect(grande).toMatchObject({ etiqueta: 'elegido' })
    expect(grande?.tipo === 'grande' && grande.producto.nombre).toBe('Producto 5')
  })

  it('modo C: «Recomendado» es el destacado y no el 6.º de la lista', async () => {
    const items = await paginaDelServidor(Array.from({ length: 12 }, (_, i) => fila(i + 1, i + 1 === 11)))
    const b = componerPagina(items, 'C')
    const [grande] = grandes(b)
    expect(grande).toMatchObject({ etiqueta: 'recomendado' })
    expect(grande?.tipo === 'grande' && grande.producto.nombre).toBe('Producto 11')
    // El muro sigue en el orden de la lista, sin el destacado.
    expect(b.productos[5]?.nombre).toBe('Producto 6')
    expect(b.productos.map((p) => p.nombre)).not.toContain('Producto 11')
  })

  it('con varios destacados toma el primero de la página y deja el resto en su orden', () => {
    const items = [1, 2, 3, 4].map((id) => ({ id, nombre: `P${id}`, destacado: id === 2 || id === 4 }) as Producto)
    const { grande, resto } = separarDestacado(items)
    expect(grande?.id).toBe(2)
    expect(resto.map((p) => p.id)).toEqual([1, 3, 4])
    expect(separarDestacado(items.map((p) => ({ ...p, destacado: false }))).grande).toBeNull()
  })
})
