import type { Id } from '@/types/api'
import type { Producto } from '@/types/producto'
import { formatMiles } from '@/utils/format'

export const fmt = (n: number | null | undefined) => formatMiles(n ?? 0)

export const CAT_COLORS = [
  { bg: 'rgba(23,71,168,0.15)',  border: 'rgba(23,71,168,0.35)',  text: '#7aa3ff' },
  { bg: 'rgba(52,211,153,0.15)', border: 'rgba(52,211,153,0.35)', text: '#34d399' },
  { bg: 'rgba(251,191,36,0.15)', border: 'rgba(251,191,36,0.35)', text: '#fbbf24' },
  { bg: 'rgba(239,68,68,0.15)',  border: 'rgba(239,68,68,0.35)',  text: '#f87171' },
  { bg: 'rgba(100,144,234,0.15)', border: 'rgba(100,144,234,0.35)', text: 'var(--hc-blue-400)' },
  { bg: 'rgba(229,169,61,0.15)', border: 'rgba(229,169,61,0.35)', text: '#E5A93D' },
  { bg: 'rgba(20,184,166,0.15)', border: 'rgba(20,184,166,0.35)', text: '#14b8a6' },
  { bg: 'rgba(236,72,153,0.15)', border: 'rgba(236,72,153,0.35)', text: '#ec4899' },
]

export type CategoriaPos = {
  id: Id
  nombreCategoria?: string
}

/** Producto en grilla POS: canónico más campos crudos del endpoint POS. */
export type ProductoPos = Producto & {
  idProducto?: Id
  precioEfectivo?: number
  stockMinimo?: number
}

export function CatColor(idx: number) { return CAT_COLORS[idx % CAT_COLORS.length] }

export function idProductoPos(p: Pick<ProductoPos, 'id' | 'idProducto'>): string {
  return String(p.id ?? p.idProducto ?? '')
}

export function stockPos(p: Pick<ProductoPos, 'stockActual' | 'stock'>): number {
  // Sin ningún dato es que el dueño no muestra existencias al equipo: se puede vender y el servidor valida el stock.
  return p.stockActual ?? p.stock ?? Number.POSITIVE_INFINITY
}

export type ResultadoLectura =
  | { tipo: 'agregar'; producto: ProductoPos }
  | { tipo: 'sinStock'; producto: ProductoPos }
  | { tipo: 'varios'; lista: ProductoPos[] }
  | { tipo: 'ninguno' }
  | { tipo: 'error' }

/**
 * Qué hacer con un texto confirmado con Enter (pistola o teclado) y los resultados de ESE texto.
 * Manda el código de barras exacto, luego el SKU exacto y, si no hay código, el único resultado.
 * Ante la duda (varios) no elige: cobrar otro producto es peor que pedir que lo toquen.
 */
export function elegirPorLectura(lista: ProductoPos[], texto: string): ResultadoLectura {
  const codigo = texto.trim().toLowerCase()
  const igual = (valor: string | null | undefined) => valor?.trim().toLowerCase() === codigo
  const porBarras = lista.filter((p) => igual(p.barcode))
  const porSku = lista.filter((p) => igual(p.sku))
  const candidatos = [porBarras, porSku, lista].find((grupo) => grupo.length > 0) ?? []
  if (candidatos.length === 0) return { tipo: 'ninguno' }
  if (candidatos.length > 1) return { tipo: 'varios', lista: candidatos }
  const [producto] = candidatos
  return { tipo: stockPos(producto) > 0 ? 'agregar' : 'sinStock', producto }
}

export function listaDesdeRespuesta<T>(data: unknown): T[] {
  if (Array.isArray(data)) return data as T[]
  if (data && typeof data === 'object') {
    const obj = data as { data?: unknown; content?: unknown }
    if (Array.isArray(obj.data)) return obj.data as T[]
    if (Array.isArray(obj.content)) return obj.content as T[]
  }
  return []
}
