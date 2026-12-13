import api from '@/services/api'
import type { Producto } from '@/types/producto'
import { fotoProducto, tarjetaAgotada } from '@/components/comprador/productCardHelpers'

/** Slugs de `ProvinciasCostaRica` del backend (los mismos de `/tiendas/:provincia`). */
export const SLUGS_PROVINCIA = ['san-jose', 'alajuela', 'cartago', 'heredia', 'guanacaste', 'puntarenas', 'limon'] as const
export type SlugProvincia = typeof SLUGS_PROVINCIA[number]

export const TOP_PROVINCIAS = 5
export const TIENDAS_POR_PROVINCIA = 3
export const PRODUCTOS_POR_TIENDA = 4

export type TiendaProvincia = { slug: string; nombre: string; tagline: string; logoUrl: string }
export type Provincia = { slug: SlugProvincia; nombre: string; tiendas: TiendaProvincia[] }

const texto = (v: unknown): string => (typeof v === 'string' ? v.trim() : '')
const objeto = (v: unknown): Record<string, unknown> => (v && typeof v === 'object' ? v as Record<string, unknown> : {})

export function esSlugProvincia(v: unknown): v is SlugProvincia {
  return typeof v === 'string' && (SLUGS_PROVINCIA as readonly string[]).includes(v)
}

/** Normaliza `GET /api/public/seo/provincias` (con o sin el sobre `{success, data}`). Solo provincias conocidas con tiendas. */
export function normalizarProvincias(crudo: unknown): Provincia[] {
  const c = objeto(crudo)
  const datos = 'success' in c && 'data' in c ? c.data : crudo
  if (!Array.isArray(datos)) return []
  const salida: Provincia[] = []
  for (const item of datos) {
    const p = objeto(item)
    if (!esSlugProvincia(p.slug)) continue
    const tiendas = (Array.isArray(p.tiendas) ? p.tiendas : [])
      .map((t) => { const o = objeto(t); return { slug: texto(o.slug), nombre: texto(o.nombre), tagline: texto(o.tagline), logoUrl: texto(o.logoUrl) } })
      .filter((t) => t.slug !== '' && t.nombre !== '')
    if (tiendas.length > 0) salida.push({ slug: p.slug, nombre: texto(p.nombre) || p.slug, tiendas })
  }
  return salida
}

export const provinciasService = {
  /** Provincias con sus tiendas públicas (mismo origen que las páginas `/tiendas/:provincia`). */
  listar: (signal?: AbortSignal) => api.get('/public/seo/provincias', { signal }).then((r) => normalizarProvincias(r.data)),
}

/** Top 5 por cantidad de tiendas; empate: el orden del backend (San José, Alajuela, Cartago…). */
export function topProvincias(provincias: Provincia[], max = TOP_PROVINCIAS): Provincia[] {
  return provincias
    .map((p, i) => ({ p, i }))
    .sort((a, b) => b.p.tiendas.length - a.p.tiendas.length || a.i - b.i)
    .slice(0, max)
    .map(({ p }) => p)
}

/** Productos de una tienda dentro del catálogo cargado (primero con foto, sin agotados). */
export function productosDeTienda(catalogo: Producto[], slug: string, max = PRODUCTOS_POR_TIENDA): Producto[] {
  return catalogo
    .filter((p) => p.empresaSlug === slug && !tarjetaAgotada(p))
    .sort((a, b) => Number(Boolean(fotoProducto(b))) - Number(Boolean(fotoProducto(a))))
    .slice(0, max)
}

/**
 * Mapa ilustrado (no a escala) de las 7 provincias en un lienzo de 400 × 320.
 * `centro` es donde va el número del Top 5.
 */
export const FORMAS_PROVINCIA: Record<SlugProvincia, { d: string; centro: [number, number] }> = {
  guanacaste: { d: 'M20 40 L120 30 L135 70 L130 120 L110 150 L80 170 L60 190 L40 175 L30 140 L15 100 Z', centro: [75, 105] },
  alajuela: { d: 'M120 30 L200 35 L230 45 L225 90 L205 125 L170 150 L150 175 L130 160 L110 150 L130 120 L135 70 Z', centro: [172, 85] },
  heredia: { d: 'M230 45 L255 48 L255 110 L235 130 L215 130 L205 125 L225 90 Z', centro: [238, 92] },
  limon: { d: 'M255 48 L300 70 L340 140 L380 200 L385 240 L365 262 L345 265 L320 215 L300 185 L275 150 L255 110 Z', centro: [322, 160] },
  'san-jose': { d: 'M170 150 L205 125 L215 130 L235 130 L250 150 L255 185 L270 215 L275 220 L300 230 L290 255 L240 240 L200 215 L175 195 L150 175 Z', centro: [225, 182] },
  cartago: { d: 'M235 130 L255 110 L275 150 L300 185 L320 215 L300 230 L275 220 L270 215 L255 185 L250 150 Z', centro: [275, 178] },
  puntarenas: { d: 'M60 190 L80 170 L110 150 L130 160 L150 175 L175 195 L200 215 L240 240 L290 255 L300 230 L320 215 L345 265 L365 262 L350 300 L320 305 L280 290 L240 275 L200 255 L165 230 L130 210 L100 215 L75 210 Z', centro: [318, 278] },
}
