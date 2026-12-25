import api from './api'
import { claveCategoria } from '@/utils/categoriaI18n'

export interface CategoriaConProductos {
  id: number
  nombre: string
  /** Nombre tal como lo guarda el servidor (`nombre` puede venir traducido). Solo lo pone useCategoriasCatalogo. */
  nombreOriginal?: string
  /** Slug estable de /categoria/:slug. */
  slug: string
  cantidad: number
  fotoUrl: string | null
}

/** Negocio de la fila «Negocios de esta categoría». `calificacion` es null si no tiene reseñas aprobadas. */
export interface NegocioDeCategoria {
  slug: string
  nombre: string
  logoUrl: string
  provincia: string
  productos: number
  calificacion: number | null
  resenas: number
}

export interface CategoriaPublica {
  id: number
  slug: string
  nombre: string
  fotoUrl: string | null
  productos: number
  /** Total de negocios; `negocios` trae como máximo los 24 con más productos. */
  totalNegocios: number
  negocios: NegocioDeCategoria[]
}

type FilaCategoria = Omit<CategoriaConProductos, 'slug' | 'fotoUrl'> & { slug?: string | null; fotoUrl?: string | null }

function esCategoriaConProductos(valor: unknown): valor is FilaCategoria {
  if (!valor || typeof valor !== 'object') return false
  const fila = valor as Record<string, unknown>
  return typeof fila.id === 'number' && typeof fila.nombre === 'string' && typeof fila.cantidad === 'number'
}

export function leerCategoriasConProductos(data: unknown): CategoriaConProductos[] {
  if (!Array.isArray(data)) return []
  return data.filter(esCategoriaConProductos).map((fila) => ({
    id: fila.id,
    nombre: fila.nombre,
    slug: fila.slug || claveCategoria(fila.nombre),
    cantidad: fila.cantidad,
    fotoUrl: fila.fotoUrl ?? null,
  }))
}

/** Una respuesta con otra forma se trata como error (la página ofrece reintentar), no como categoría vacía. */
export function leerCategoriaPublica(data: unknown): CategoriaPublica {
  const fila = data as CategoriaPublica | null
  if (typeof fila?.slug !== 'string' || typeof fila.nombre !== 'string' || !Array.isArray(fila.negocios)) {
    throw new TypeError('Respuesta de categoría no válida')
  }
  return fila
}

/** Categorías con productos visibles en el catálogo público, de la más poblada a la menos. */
export const categoriaCatalogoService = {
  conProductos: () =>
    api.get('/categorias/publicas/con-productos').then((r) => leerCategoriasConProductos(r.data)),

  /** Página de una categoría: totales y negocios. Responde 404 si no existe. */
  porSlug: (slug: string) =>
    api.get(`/categorias/publicas/${encodeURIComponent(slug)}`).then((r) => leerCategoriaPublica(r.data)),
}
