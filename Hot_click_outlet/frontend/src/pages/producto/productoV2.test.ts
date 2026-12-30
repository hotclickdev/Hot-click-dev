import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { itemsDesdeRespuesta, urlSegura } from '@/pages/tienda/contenidoItems'
import { distribucionEstrellas, puntosImportantes, videosVistoEnRedes } from './productoV2'

const base = { id: 1, nombre: 'Taza', precio: 5000, stock: 3 } as unknown as Producto

describe('«Lo importante»: solo datos que la ficha ya tiene', () => {
  it('sin datos no inventa nada', () => {
    expect(puntosImportantes(base)).toEqual([])
  })

  it('arma los puntos en orden y corta en 4', () => {
    const p = {
      ...base, categoriaNombre: 'Hogar', condicion: 'USADO', garantiaDias: 30, marcaNombre: 'Luna', empresaNombre: 'Casa Sol',
      talla: 'M', colorVariante: 'Azul',
    } as Producto
    const puntos = puntosImportantes(p)
    expect(puntos).toHaveLength(4)
    expect(puntos.map((x) => x.tipo)).toEqual(['categoria', 'condicion', 'garantia', 'marca'])
    expect(puntos[2]).toEqual({ tipo: 'garantia', valor: 30 })
  })

  it('no repite la marca cuando es la propia tienda y ignora garantía 0', () => {
    const p = { ...base, categoriaNombre: 'Hogar', garantiaDias: 0, marcaNombre: 'Luna 506', empresaNombre: 'Casa Luna 506', talla: 'L' } as Producto
    expect(puntosImportantes(p).map((x) => x.tipo)).toEqual(['categoria', 'talla'])
  })

  it('un producto a pedido lo dice', () => {
    expect(puntosImportantes({ ...base, esPersonalizado: true } as Producto)).toEqual([{ tipo: 'aPedido' }])
  })
})

describe('distribución de estrellas', () => {
  it('cuenta de 5 a 1 y calcula el promedio', () => {
    const op = [5, 5, 4, 1].map((c, i) => ({ id: String(i), autor: '', comentario: 'x', calificacion: c }))
    const { barras, total, promedio } = distribucionEstrellas(op)
    expect(total).toBe(4)
    expect(promedio).toBe(3.8)
    expect(barras.map((b) => [b.estrellas, b.cantidad, b.porcentaje])).toEqual([[5, 2, 50], [4, 1, 25], [3, 0, 0], [2, 0, 0], [1, 1, 25]])
  })

  it('sin calificaciones no hay promedio', () => {
    const r = distribucionEstrellas([{ id: '1', autor: '', comentario: 'x', calificacion: null }])
    expect(r.total).toBe(0)
    expect(r.promedio).toBeNull()
  })
})

describe('contenido de la tienda', () => {
  it('lee la respuesta envuelta {success, data:{items}} y la ya desenvuelta', () => {
    const item = { id: 7, titulo: 'Horneando', tipo: 'VIDEO', videoUrl: 'https://youtu.be/abc123', videoArchivoUrl: null, posterUrl: 'https://x.cr/p.jpg' }
    expect(itemsDesdeRespuesta({ success: true, data: { items: [item] } })).toHaveLength(1)
    expect(itemsDesdeRespuesta({ items: [item] })[0].id).toBe('7')
    expect(itemsDesdeRespuesta(null)).toEqual([])
  })

  it('descarta enlaces que no son http(s) ni rutas propias', () => {
    expect(urlSegura('javascript:alert(1)')).toBeNull()
    expect(urlSegura('//evil.cr/x')).toBeNull()
    expect(urlSegura('/media/a.mp4')).toBe('/media/a.mp4')
    expect(urlSegura('https://hotclick.lat/a.mp4')).toBe('https://hotclick.lat/a.mp4')
  })

  it('«Visto en redes»: el video de la ficha va primero y no se repite', () => {
    const items = itemsDesdeRespuesta({ items: [
      { id: 1, titulo: 'A', videoUrl: 'https://www.youtube.com/watch?v=abc123xyz00' },
      { id: 2, titulo: 'B', videoArchivoUrl: 'https://cdn.hotclick.lat/b.mp4', posterUrl: 'https://cdn.hotclick.lat/b.jpg' },
      { id: 3, titulo: 'Solo foto', posterUrl: 'https://cdn.hotclick.lat/c.jpg' },
    ] })
    const videos = videosVistoEnRedes('https://www.youtube.com/watch?v=abc123xyz00', items, null)
    expect(videos.map((v) => v.clave)).toEqual(['producto', '2'])
  })

  it('sin video en la ficha ni en el contenido no hay sección', () => {
    expect(videosVistoEnRedes(null, null)).toEqual([])
    expect(videosVistoEnRedes('', [])).toEqual([])
  })
})
