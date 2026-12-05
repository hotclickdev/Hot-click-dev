import { conditionLabel } from '@/utils/format'
import type { Producto } from '@/types/producto'
import { tieneVideo, type ItemContenido } from '@/pages/tienda/contenidoItems'
import { detectVideo, marcaEsLaTienda, type OpinionProducto, type VideoDetectado } from './productoHelpers'

/** Cada punto de «Lo importante» sale de un dato que la ficha ya tiene; si el dato falta, el punto no aparece. */
export type PuntoImportante =
  | { tipo: 'categoria' | 'marca' | 'condicion' | 'talla' | 'color'; valor: string }
  | { tipo: 'garantia'; valor: number }
  | { tipo: 'aPedido' }

export const MAX_PUNTOS_IMPORTANTES = 4

function texto(valor: string | null | undefined): string {
  return typeof valor === 'string' ? valor.trim() : ''
}

/** Hasta 4 puntos, en este orden: categoría, condición, garantía, marca, talla, color y «hecho a pedido». */
export function puntosImportantes(product: Producto): PuntoImportante[] {
  const puntos: PuntoImportante[] = []
  const categoria = texto(product.categoriaNombre) || texto(product.categoria?.nombreCategoria)
  if (categoria) puntos.push({ tipo: 'categoria', valor: categoria })
  const condicion = texto(product.condicion)
  if (condicion) puntos.push({ tipo: 'condicion', valor: conditionLabel(condicion) })
  const garantia = Number(product.garantiaDias)
  if (Number.isFinite(garantia) && garantia > 0) puntos.push({ tipo: 'garantia', valor: garantia })
  const marca = texto(product.marcaNombre)
  if (marca && !marcaEsLaTienda(product)) puntos.push({ tipo: 'marca', valor: marca })
  const talla = texto(product.talla)
  if (talla) puntos.push({ tipo: 'talla', valor: talla })
  const color = texto(product.colorVariante)
  if (color) puntos.push({ tipo: 'color', valor: color })
  if (product.esPersonalizado === true) puntos.push({ tipo: 'aPedido' })
  return puntos.slice(0, MAX_PUNTOS_IMPORTANTES)
}

export type BarraEstrellas = { estrellas: number; cantidad: number; porcentaje: number }

/** Distribución de las opiniones con calificación, de 5 a 1 estrellas. */
export function distribucionEstrellas(opiniones: OpinionProducto[]): {
  barras: BarraEstrellas[]
  total: number
  promedio: number | null
} {
  const calificadas = opiniones.map((o) => o.calificacion).filter((c): c is number => c != null && c >= 1 && c <= 5)
  const total = calificadas.length
  const barras = [5, 4, 3, 2, 1].map((estrellas) => {
    const cantidad = calificadas.filter((c) => c === estrellas).length
    return { estrellas, cantidad, porcentaje: total === 0 ? 0 : Math.round((cantidad / total) * 100) }
  })
  const promedio = total === 0 ? null : Math.round((calificadas.reduce((a, b) => a + b, 0) / total) * 10) / 10
  return { barras, total, promedio }
}

export type VideoVistoEnRedes =
  | { clave: string; origen: 'producto' | 'tienda'; titulo: string; detectado: VideoDetectado; poster: string | null }
  | { clave: string; origen: 'tienda'; titulo: string; archivo: string; poster: string | null }

export const MAX_VIDEOS = 4

/** Videos de la ficha y del contenido de la tienda; el del producto va primero y no se repite. */
export function videosVistoEnRedes(
  videoProducto: string | null | undefined,
  items: ItemContenido[] | null,
  portada?: string | null,
): VideoVistoEnRedes[] {
  const videos: VideoVistoEnRedes[] = []
  const vistos = new Set<string>()
  const propio = detectVideo(videoProducto)
  if (propio) {
    vistos.add(propio.url)
    videos.push({ clave: 'producto', origen: 'producto', titulo: '', detectado: propio, poster: portada ?? null })
  }
  for (const item of items ?? []) {
    if (!tieneVideo(item)) continue
    if (item.videoUrl) {
      const detectado = detectVideo(item.videoUrl)
      if (detectado && !vistos.has(detectado.url)) {
        vistos.add(detectado.url)
        videos.push({ clave: item.id, origen: 'tienda', titulo: item.titulo, detectado, poster: item.posterUrl })
        continue
      }
    }
    if (item.videoArchivoUrl && !vistos.has(item.videoArchivoUrl)) {
      vistos.add(item.videoArchivoUrl)
      videos.push({ clave: item.id, origen: 'tienda', titulo: item.titulo, archivo: item.videoArchivoUrl, poster: item.posterUrl })
    }
  }
  return videos.slice(0, MAX_VIDEOS)
}

