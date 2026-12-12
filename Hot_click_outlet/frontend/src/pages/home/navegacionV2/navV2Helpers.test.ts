import { describe, expect, it, vi } from 'vitest'
import type { Producto } from '@/types/producto'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'
import { FILTROS_EXTRA_VACIOS } from '@/pages/catalogo/buscarExplorar'
import {
  bannerDeTienda, componerPagina, desfaseCascada, elegirCategoriaDestacada, elegirContenido, favoritas, filtrosActivos,
  mezclarMuro, modoPorPagina, ofertasDeLaSemana, quitarFiltro, vistaDeUrl,
} from './navV2Helpers'

const prod = (id: number, extra: Partial<Producto> = {}) =>
  ({ id, nombre: `P${id}`, precio: 1000, empresaNombre: id % 2 ? 'Café Sol' : 'Mano Viva', empresaSlug: id % 2 ? 'cafe' : 'mano', ...extra }) as Producto
const lote = (n: number) => Array.from({ length: n }, (_, i) => prod(i + 1))
/** Página con un producto destacado por HotClick (el ADMIN): el único que puede llevar el distintivo. */
const loteCon = (n: number, destacadoId = 1) => lote(n).map((p) => (p.id === destacadoId ? { ...p, destacado: true } : p))
const contenido = { id: 9, titulo: 'c' } as ContenidoPublico
const tipos = (b: ReturnType<typeof componerPagina>) => b.map((x) => x.tipo)

describe('vistaDeUrl', () => {
  it('acepta las tres pestañas y cae en marcas con cualquier otro valor', () => {
    expect(vistaDeUrl('productos')).toBe('productos')
    expect(vistaDeUrl('explorar')).toBe('explorar')
    expect(vistaDeUrl('marcas')).toBe('marcas')
    expect(vistaDeUrl(null)).toBe('marcas')
    expect(vistaDeUrl('<script>')).toBe('marcas')
  })
})

describe('modoPorPagina (MODO = página % 3)', () => {
  it('alterna A, B y C', () => {
    expect([0, 1, 2, 3, 4, 5, 6].map(modoPorPagina)).toEqual(['A', 'B', 'C', 'A', 'B', 'C', 'A'])
  })
  it('no se rompe con valores raros', () => {
    expect(modoPorPagina(-1)).toBe('C')
    expect(modoPorPagina(Number.NaN)).toBe('A')
    expect(modoPorPagina(4.9)).toBe('B')
  })
})

describe('componerPagina', () => {
  it('modo A: producto grande «elegido» al inicio y banner de tienda después de los primeros', () => {
    const b = componerPagina(loteCon(12), 'A')
    expect(b[0]).toMatchObject({ tipo: 'grande', etiqueta: 'elegido' })
    expect(tipos(b)).toContain('tienda')
    expect(b.filter((x) => x.tipo === 'producto')).toHaveLength(11)
  })
  it('modo B: contenido primero y lista de 3 productos', () => {
    const b = componerPagina(lote(12), 'B', { contenido })
    expect(b[0].tipo).toBe('contenido')
    const lista = b.find((x) => x.tipo === 'lista')
    expect(lista && lista.tipo === 'lista' && lista.productos).toHaveLength(3)
  })
  it('modo B sin contenido (servidor apagado): no hay fila de contenido', () => {
    expect(tipos(componerPagina(lote(12), 'B', { contenido: null }))).not.toContain('contenido')
  })
  it('modo C: categoría destacada y un producto grande «recomendado» a la mitad', () => {
    const b = componerPagina(loteCon(12, 8), 'C', { categoria: { id: '3', nombre: 'Hogar', cantidad: 4 } })
    expect(b[0].tipo).toBe('categoria')
    expect(b.find((x) => x.tipo === 'grande')).toMatchObject({ etiqueta: 'recomendado' })
  })
  it('no pierde ni repite productos en ningún modo', () => {
    for (const modo of ['A', 'B', 'C'] as const) {
      for (const items of [lote(24), loteCon(24, 9)]) {
        const b = componerPagina(items, modo, { contenido, categoria: { id: '1', nombre: 'x', cantidad: 1 } })
        const ids = b.flatMap((x) => (x.tipo === 'producto' || x.tipo === 'grande' ? [x.producto.id] : x.tipo === 'lista' ? x.productos.map((p) => p.id) : []))
        expect(ids).toHaveLength(24)
        expect(new Set(ids).size).toBe(24)
      }
    }
  })
  it('D-04: con pocos productos la composición se achica y no desaparece', () => {
    expect(tipos(componerPagina(loteCon(5), 'A', { contenido }))[0]).toBe('grande')
    expect(tipos(componerPagina(lote(4), 'B', { contenido }))).toEqual(['contenido', 'producto', 'lista'])
    expect(tipos(componerPagina(loteCon(3, 3), 'C', { categoria: { id: '1', nombre: 'x', cantidad: 1 } }))).toEqual(['categoria', 'producto', 'producto', 'grande'])
    // Con uno solo no hay nada que componer.
    expect(tipos(componerPagina(lote(1), 'A', { contenido }))).toEqual(['producto'])
    expect(componerPagina([], 'B', { contenido })).toEqual([])
  })
  it('D-04: con pocos productos tampoco pierde ni repite ninguno', () => {
    for (const n of [2, 3, 4, 5, 6, 7]) {
      for (const modo of ['A', 'B', 'C'] as const) {
        for (const items of [lote(n), loteCon(n, n)]) {
          const b = componerPagina(items, modo, { contenido, categoria: { id: '1', nombre: 'x', cantidad: 1 } })
          const ids = b.flatMap((x) => (x.tipo === 'producto' || x.tipo === 'grande' ? [x.producto.id] : x.tipo === 'lista' ? x.productos.map((p) => p.id) : []))
          expect(ids.length).toBe(n)
          expect(new Set(ids).size).toBe(n)
        }
      }
    }
  })
  it('D-04: muro en cascada del celular, la columna derecha de cada tramo de productos va desplazada', () => {
    const b = componerPagina(loteCon(12), 'A', { contenido })
    const d = desfaseCascada(b)
    expect(d[0]).toBe(false) // el grande
    expect(d.slice(1, 7)).toEqual([false, true, false, true, false, true])
    // Una pieza de ancho completo reinicia el tramo.
    const iTienda = b.findIndex((x) => x.tipo === 'tienda')
    expect(d[iTienda]).toBe(false)
    expect(d[iTienda + 1]).toBe(false)
    expect(d[iTienda + 2]).toBe(true)
  })
})

describe('bannerDeTienda y selecciones', () => {
  it('toma hasta 3 productos de la misma tienda y exige nombre y enlace', () => {
    const todos = lote(12)
    expect(bannerDeTienda(todos[0], todos)?.productos).toHaveLength(3)
    expect(bannerDeTienda(prod(99, { empresaSlug: null }), todos)).toBeNull()
    expect(bannerDeTienda(undefined, todos)).toBeNull()
  })
  it('categoría destacada: nunca la activa y rota con la página', () => {
    const cats = [{ id: 1, nombre: 'A' }, { id: 2, nombre: 'B' }, { id: 3, nombre: 'C', padreId: 1 }]
    const conteo = { 1: 5, 2: 3, 3: 2 }
    expect(elegirCategoriaDestacada(cats, conteo, '1', 0)?.id).toBe('2')
    expect(elegirCategoriaDestacada(cats, conteo, '', 0)?.id).toBe('1')
    expect(elegirCategoriaDestacada(cats, conteo, '', 1)?.id).toBe('2')
    expect(elegirCategoriaDestacada(cats, {}, '', 0)).toBeNull()
  })
  it('contenido rota por página', () => {
    const xs = [{ id: 1 }, { id: 2 }] as ContenidoPublico[]
    expect(elegirContenido(xs, 3)?.id).toBe(2)
    expect(elegirContenido([], 0)).toBeNull()
  })
  it('ofertas y favoritas', () => {
    const ps = [prod(1, { precio: 100, precioOferta: 80 }), prod(2, { destacado: true }), prod(3)]
    expect(ofertasDeLaSemana(ps).map((p) => p.id)).toEqual([1])
    expect(favoritas(ps).map((p) => p.id)).toEqual([2])
    expect(favoritas(ps, new Set([2]))).toEqual([])
  })
})

describe('filtros activos', () => {
  const base = { search: 'zapato', categoriaNombre: null, priceMin: '', priceMax: '', extras: FILTROS_EXTRA_VACIOS, marcas: [] }
  it('sin filtros no hay chips (ni búsqueda ni «solo con stock»)', () => {
    expect(filtrosActivos(base)).toEqual([])
  })
  it('lista categoría, precio, tienda y marca', () => {
    const chips = filtrosActivos({
      ...base, categoriaNombre: 'Hogar', priceMin: '1000', priceMax: '',
      extras: { tiendas: new Set(['Café Sol']), hechoAPedido: true, retiroEnTienda: false },
      marcas: [{ id: '4', nombre: 'Acme' }],
    })
    expect(chips.map((c) => c.tipo)).toEqual(['categoria', 'precio', 'tienda', 'pedido', 'marca'])
  })
  it('cada × llama a la acción de su filtro', () => {
    const a = {
      setCategory: vi.fn(), setPrice: vi.fn(), quitarTienda: vi.fn(), quitarPedido: vi.fn(), quitarRetiro: vi.fn(), quitarMarca: vi.fn(),
    }
    quitarFiltro({ clave: 'c', tipo: 'categoria', valor: 'Hogar' }, a)
    quitarFiltro({ clave: 'p', tipo: 'precio', valor: '1|2' }, a)
    quitarFiltro({ clave: 't', tipo: 'tienda', valor: 'Café Sol' }, a)
    quitarFiltro({ clave: 'm', tipo: 'marca', valor: '4' }, a)
    quitarFiltro({ clave: 'x', tipo: 'pedido', valor: '' }, a)
    quitarFiltro({ clave: 'r', tipo: 'retiro', valor: '' }, a)
    expect(a.setCategory).toHaveBeenCalledWith('')
    expect(a.setPrice).toHaveBeenCalledWith('', '')
    expect(a.quitarTienda).toHaveBeenCalledWith('Café Sol')
    expect(a.quitarMarca).toHaveBeenCalledWith('4')
    expect(a.quitarPedido).toHaveBeenCalledTimes(1)
    expect(a.quitarRetiro).toHaveBeenCalledTimes(1)
  })
})

describe('mezclarMuro («Para vos»)', () => {
  const cs = [{ id: 1 }, { id: 2 }] as ContenidoPublico[]
  it('intercala dos productos y un contenido', () => {
    expect(mezclarMuro(lote(5), cs).map((x) => x.tipo)).toEqual(['producto', 'producto', 'contenido', 'producto', 'producto', 'contenido', 'producto'])
  })
  it('sin contenido (servidor apagado) es solo productos y sin productos es solo contenido', () => {
    expect(mezclarMuro(lote(3), []).every((x) => x.tipo === 'producto')).toBe(true)
    expect(mezclarMuro([], cs)).toHaveLength(2)
  })
  it('respeta el máximo', () => {
    expect(mezclarMuro(lote(40), cs, 10)).toHaveLength(10)
  })
})
