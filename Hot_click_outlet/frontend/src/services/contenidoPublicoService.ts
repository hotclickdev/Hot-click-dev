import api from './api'

/** Tipos de contenido que publica una tienda («Detrás de cada negocio»). */
export const TIPOS_CONTENIDO = ['DETRAS', 'CONSEJO', 'USO', 'HISTORIA'] as const
export type TipoContenido = typeof TIPOS_CONTENIDO[number]

export type TiendaContenido = {
  slug: string
  nombre: string
  logoUrl: string | null
  categoriaNegocio: string | null
  estiloTienda: string | null
}

export type ProductoContenido = {
  id: number
  nombre: string
  precio: number
  imagenUrl: string | null
}

export type ContenidoPublico = {
  id: number
  tipo: TipoContenido
  titulo: string
  intro: string
  pasos: string[]
  imagenes: string[]
  videoUrl: string | null
  videoArchivoUrl: string | null
  posterUrl: string | null
  vistas: number
  publicadoEn: string | null
  tienda: TiendaContenido
  productos: ProductoContenido[]
}

export type PaginaContenido = {
  items: ContenidoPublico[]
  total: number
  page: number
  totalPages: number
}

export type FiltrosContenido = {
  tipo?: TipoContenido
  /** `categoriaNegocio` de la tienda. */
  grupo?: string
  page?: number
  size?: number
}

const texto = (v: unknown): string => (typeof v === 'string' ? v : '')
const textoONulo = (v: unknown): string | null => (typeof v === 'string' && v.trim() !== '' ? v : null)
const numero = (v: unknown, defecto = 0): number => (typeof v === 'number' && Number.isFinite(v) ? v : defecto)
const lista = (v: unknown): unknown[] => (Array.isArray(v) ? v : [])
const objeto = (v: unknown): Record<string, unknown> => (v && typeof v === 'object' ? v as Record<string, unknown> : {})

/** Las respuestas vienen como `{success, message, data}`; el interceptor de axios ya lo abre, pero acá se tolera cualquiera de las dos formas. */
export function abrirSobre(cuerpo: unknown): unknown {
  const c = objeto(cuerpo)
  return 'success' in c && 'data' in c ? c.data : cuerpo
}

export function esTipoContenido(v: unknown): v is TipoContenido {
  return typeof v === 'string' && (TIPOS_CONTENIDO as readonly string[]).includes(v)
}

/** Deja el ítem con la forma esperada. Todo el texto del vendedor queda como texto plano (React lo escapa al pintarlo). */
export function normalizarContenido(crudo: unknown): ContenidoPublico | null {
  const c = objeto(crudo)
  const id = numero(c.id, Number.NaN)
  const titulo = texto(c.titulo).trim()
  if (!Number.isFinite(id) || !titulo) return null
  const t = objeto(c.tienda)
  return {
    id,
    tipo: esTipoContenido(c.tipo) ? c.tipo : 'DETRAS',
    titulo,
    intro: texto(c.intro),
    pasos: lista(c.pasos).filter((p): p is string => typeof p === 'string' && p.trim() !== ''),
    imagenes: lista(c.imagenes).filter((p): p is string => typeof p === 'string' && p.trim() !== ''),
    videoUrl: textoONulo(c.videoUrl),
    videoArchivoUrl: textoONulo(c.videoArchivoUrl),
    posterUrl: textoONulo(c.posterUrl),
    vistas: numero(c.vistas),
    publicadoEn: textoONulo(c.publicadoEn),
    tienda: {
      slug: texto(t.slug),
      nombre: texto(t.nombre),
      logoUrl: textoONulo(t.logoUrl),
      categoriaNegocio: textoONulo(t.categoriaNegocio),
      estiloTienda: textoONulo(t.estiloTienda),
    },
    productos: lista(c.productos).map((p) => {
      const o = objeto(p)
      return { id: numero(o.id, Number.NaN), nombre: texto(o.nombre), precio: numero(o.precio), imagenUrl: textoONulo(o.imagenUrl) }
    }).filter((p) => Number.isFinite(p.id) && p.nombre !== ''),
  }
}

export function normalizarPagina(crudo: unknown): PaginaContenido {
  const d = objeto(abrirSobre(crudo))
  const items = lista(d.items).map(normalizarContenido).filter((x): x is ContenidoPublico => x !== null)
  return { items, total: numero(d.total, items.length), page: numero(d.page), totalPages: numero(d.totalPages, items.length > 0 ? 1 : 0) }
}

/** Con el interruptor del servidor apagado, el backend responde 404: se trata como «no hay contenido», sin error. */
export function esNoEncontrado(err: unknown): boolean {
  return objeto(objeto(err).response).status === 404
}

async function pedir<T>(url: string, params: Record<string, unknown>, leer: (cuerpo: unknown) => T): Promise<T | null> {
  try {
    const r = await api.get(url, { params })
    return leer(r.data)
  } catch (err) {
    if (esNoEncontrado(err)) return null
    throw err
  }
}

const sinVacios = (p: Record<string, unknown>) => Object.fromEntries(Object.entries(p).filter(([, v]) => v !== undefined && v !== ''))

export const contenidoPublicoService = {
  /** `GET /api/public/contenido`. `null` = el servidor respondió 404 (contenido apagado). */
  listar: ({ tipo, grupo, page = 0, size = 12 }: FiltrosContenido = {}) =>
    pedir('/public/contenido', sinVacios({ tipo, grupo, page, size }), normalizarPagina),

  /** `GET /api/public/contenido/{id}`: suma una vista. `null` = no existe o está apagado. */
  obtener: (id: number | string) =>
    pedir(`/public/contenido/${encodeURIComponent(String(id))}`, {}, (c) => normalizarContenido(abrirSobre(c))),

  /** `GET /api/tienda/{slug}/contenido`. */
  porTienda: (slug: string, { page = 0, size = 12 }: { page?: number; size?: number } = {}) =>
    pedir(`/tienda/${encodeURIComponent(slug)}/contenido`, { page, size }, normalizarPagina),
}
