import api from './api'

/** Máximo de ocasiones por producto; lo valida también el servidor (`OcasionesProductoRequest`). */
export const MAX_OCASIONES_PRODUCTO = 3

export interface Ocasion {
  slug: string
  nombreEs: string
  nombreEn: string
  nombrePt: string
  icono: string | null
}

export interface OcasionAdmin extends Ocasion {
  id: number
  orden: number
  activo: boolean
}

export interface OcasionNegocio {
  slug: string
  nombre: string
  logoUrl: string | null
  categoria: string | null
  productos: number
}

export interface OcasionProducto {
  id: number
  nombre: string
  precio: number | null
  precioAnterior: number | null
  aCotizar: boolean
  imagenUrl: string | null
  negocioSlug: string
  negocioNombre: string
}

/** Página de Spring (solo lo que se usa). */
export interface PaginaOcasion<T> {
  items: T[]
  total: number
  paginas: number
  pagina: number
}

const texto = (v: unknown): string => (typeof v === 'string' ? v : '')
const textoONulo = (v: unknown): string | null => (typeof v === 'string' && v.trim() !== '' ? v : null)
const registros = (v: unknown): Record<string, unknown>[] =>
  Array.isArray(v) ? v.filter((f): f is Record<string, unknown> => !!f && typeof f === 'object') : []

export function leerOcasiones(data: unknown): Ocasion[] {
  return registros(data)
    .filter((f) => texto(f.slug) !== '')
    .map((f) => ({
      slug: texto(f.slug), nombreEs: texto(f.nombreEs), nombreEn: texto(f.nombreEn), nombrePt: texto(f.nombrePt), icono: textoONulo(f.icono),
    }))
}

export function leerOcasionesAdmin(data: unknown): OcasionAdmin[] {
  return registros(data)
    .filter((f) => texto(f.slug) !== '' && typeof f.id === 'number')
    .map((f) => ({
      id: f.id as number,
      slug: texto(f.slug), nombreEs: texto(f.nombreEs), nombreEn: texto(f.nombreEn), nombrePt: texto(f.nombrePt), icono: textoONulo(f.icono),
      orden: typeof f.orden === 'number' ? f.orden : 0,
      activo: f.activo !== false,
    }))
}

function leerPagina<T>(data: unknown, mapa: (f: Record<string, unknown>) => T | null): PaginaOcasion<T> {
  const d = (data && typeof data === 'object' ? data : {}) as Record<string, unknown>
  const items = registros(d.content).map(mapa).filter((x): x is T => x !== null)
  return {
    items,
    total: typeof d.totalElements === 'number' ? d.totalElements : items.length,
    paginas: typeof d.totalPages === 'number' ? Math.max(1, d.totalPages) : 1,
    pagina: typeof d.number === 'number' ? d.number : 0,
  }
}

export const leerProductosOcasion = (data: unknown): PaginaOcasion<OcasionProducto> =>
  leerPagina(data, (f) => (typeof f.id === 'number' && texto(f.nombre) !== ''
    ? {
        id: f.id, nombre: texto(f.nombre),
        precio: typeof f.precio === 'number' ? f.precio : null,
        precioAnterior: typeof f.precioAnterior === 'number' ? f.precioAnterior : null,
        aCotizar: f.aCotizar === true,
        imagenUrl: textoONulo(f.imagenUrl), negocioSlug: texto(f.negocioSlug), negocioNombre: texto(f.negocioNombre),
      }
    : null))

export const leerNegociosOcasion = (data: unknown): PaginaOcasion<OcasionNegocio> =>
  leerPagina(data, (f) => (texto(f.slug) !== ''
    ? {
        slug: texto(f.slug), nombre: texto(f.nombre), logoUrl: textoONulo(f.logoUrl), categoria: textoONulo(f.categoria),
        productos: typeof f.productos === 'number' ? f.productos : 0,
      }
    : null))

const base = (slug: string) => `/public/ocasiones/${encodeURIComponent(slug)}`

/** Lectura pública (sin sesión) y edición solo ADMIN de las ocasiones de un producto. */
export const ocasionService = {
  listar: () => api.get('/public/ocasiones').then((r) => leerOcasiones(r.data)),
  productos: (slug: string, page = 0, size = 24) =>
    api.get(`${base(slug)}/productos`, { params: { page, size } }).then((r) => leerProductosOcasion(r.data)),
  negocios: (slug: string, page = 0, size = 24) =>
    api.get(`${base(slug)}/negocios`, { params: { page, size } }).then((r) => leerNegociosOcasion(r.data)),

  adminListar: () => api.get('/admin/ocasiones').then((r) => leerOcasionesAdmin(r.data)),
  adminDeProducto: (productoId: number) =>
    api.get(`/admin/productos/${productoId}/ocasiones`).then((r) => leerSlugs(r.data)),
  adminFijar: (productoId: number, slugs: string[]) =>
    api.put(`/admin/productos/${productoId}/ocasiones`, { slugs }).then((r) => leerSlugs(r.data)),
}

export function leerSlugs(data: unknown): string[] {
  const slugs = (data as { slugs?: unknown } | null)?.slugs
  return Array.isArray(slugs) ? slugs.filter((s): s is string => typeof s === 'string') : []
}
