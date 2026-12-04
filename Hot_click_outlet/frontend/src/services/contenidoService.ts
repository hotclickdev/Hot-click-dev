import type { AxiosProgressEvent } from 'axios'
import api from './api'
import type { Id } from '@/types/api'

/** Contenido del vendedor (fotos, video y textos) y su cola de revisión de admin. */

export type TipoContenido = 'DETRAS' | 'CONSEJO' | 'USO' | 'HISTORIA'
export type EstadoContenido = 'BORRADOR' | 'EN_REVISION' | 'PUBLICADO' | 'RECHAZADO'

export const TIPOS_CONTENIDO: readonly TipoContenido[] = ['DETRAS', 'CONSEJO', 'USO', 'HISTORIA']

export const LIMITES_CONTENIDO = {
  titulo: 80,
  intro: 600,
  pasos: 8,
  paso: 140,
  imagenes: 5,
  productos: 3,
  motivo: 300,
} as const

export interface ContenidoVista {
  id: number
  empresaId: number
  tipo: TipoContenido
  titulo: string
  intro: string
  pasos: string[]
  imagenes: string[]
  videoUrl: string | null
  videoClave: string | null
  videoArchivoUrl: string | null
  videoEnRevision: boolean
  posterUrl: string | null
  productoIds: number[]
  estado: EstadoContenido
  motivo: string | null
  vistas: number
  publicadoEn: string | null
  creadoEn: string
  actualizadoEn: string
}

export interface ContenidoCuerpo {
  tipo: TipoContenido
  titulo: string
  intro: string
  pasos: string[]
  imagenes: string[]
  videoUrl?: string | null
  videoClave?: string | null
  productoIds: number[]
}

export interface PaginaContenido {
  items: ContenidoVista[]
  total: number
  page: number
  totalPages: number
}

export interface ImagenSubida {
  url: string
  enRevision: boolean
  estado: 'APROBADA' | 'EN_REVISION'
}

export interface VideoSubido {
  videoClave: string
  videoUrl: string | null
  posterUrl: string | null
  enRevision: boolean
  duracionSegundos: number
}

export interface ContenidoEnRevision {
  contenido: ContenidoVista
  videoRevisionUrl: string | null
  posterRevisionUrl: string | null
}

export interface ColaContenido {
  conteos: Partial<Record<EstadoContenido, number>>
  total: number
  items: ContenidoEnRevision[]
}

/** El interceptor de `api` ya quita el envoltorio; esto cubre también la respuesta cruda. */
export function datosDe<T>(payload: unknown): T {
  if (payload && typeof payload === 'object' && 'success' in payload && 'data' in payload) {
    return (payload as { data: T }).data
  }
  return payload as T
}

const BASE = '/vendedor/contenido'
/** Subir un video puede tardar bastante más que el resto de la API (15 s). */
const TIMEOUT_VIDEO_MS = 5 * 60_000

function archivo(file: File | Blob): FormData {
  const fd = new FormData()
  fd.append('file', file)
  return fd
}

export const contenidoService = {
  listar: (page = 0, size = 20) =>
    api.get(BASE, { params: { page, size } }).then((r) => datosDe<PaginaContenido>(r.data)),
  obtener: (id: Id) => api.get(`${BASE}/${id}`).then((r) => datosDe<ContenidoVista>(r.data)),
  crear: (cuerpo: ContenidoCuerpo) => api.post(BASE, cuerpo).then((r) => datosDe<ContenidoVista>(r.data)),
  actualizar: (id: Id, cuerpo: ContenidoCuerpo) =>
    api.put(`${BASE}/${id}`, cuerpo).then((r) => datosDe<ContenidoVista>(r.data)),
  borrar: (id: Id) => api.delete(`${BASE}/${id}`),
  /** El estado resultante (PUBLICADO o EN_REVISION) dice qué aviso mostrar; el interceptor descarta el `message`. */
  publicar: (id: Id) => api.post(`${BASE}/${id}/publicar`).then((r) => datosDe<ContenidoVista>(r.data)),
  subirImagen: (file: File | Blob) =>
    api.post(`${BASE}/imagen`, archivo(file), { timeout: 60_000 }).then((r) => datosDe<ImagenSubida>(r.data)),
  subirVideo: (file: File, alProgresar?: (porcentaje: number) => void) =>
    api
      .post(`${BASE}/video`, archivo(file), {
        timeout: TIMEOUT_VIDEO_MS,
        onUploadProgress: (e: AxiosProgressEvent) => {
          if (alProgresar && e.total) alProgresar(Math.min(100, Math.round((e.loaded / e.total) * 100)))
        },
      })
      .then((r) => datosDe<VideoSubido>(r.data)),
}

export const contenidoAdminService = {
  listar: (estado: EstadoContenido = 'EN_REVISION', page = 0, size = 20) =>
    api.get('/admin/contenido', { params: { estado, page, size } }).then((r) => datosDe<ColaContenido>(r.data)),
  /** `actualizadoEn` es el del ContenidoVista que vio el admin: si el vendedor cambió algo, el servidor responde 409 CONTENIDO_CAMBIO. */
  aprobar: (id: Id, actualizadoEn: string) => api.put(`/admin/contenido/${id}/aprobar`, { actualizadoEn }),
  rechazar: (id: Id, motivo: string) => api.put(`/admin/contenido/${id}/rechazar`, { motivo }),
}
