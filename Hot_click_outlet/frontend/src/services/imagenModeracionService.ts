import api from './api'
import type { Id } from '@/types/api'

export type EstadoImagen = 'PENDIENTE_ANALISIS' | 'APROBADA' | 'PENDIENTE_REVISION' | 'RECHAZADA'

export interface ImagenEnCola {
  id: number
  origen: string
  estado: EstadoImagen
  motivo: string | null
  /** 'sombra' (prueba) o 'activo' (real). */
  modo: string
  empresaId: number | null
  enCuarentena: boolean
  urlPublica: string | null
  puntajes: Record<string, { configurado?: boolean; ok?: boolean; puntajes?: Record<string, number>; detalle?: string }> | null
  creadoEn: string
}

export interface ColaImagenes {
  modo: string
  conteos: Partial<Record<EstadoImagen, number>>
  total: number
  items: ImagenEnCola[]
}

/** Cola del filtro de imágenes (solo ADMIN). */
export const imagenModeracionService = {
  /** `services/api.ts` ya desenvuelve el ResponseDTO: `respuesta.data` es la cola. */
  listar: (estado?: EstadoImagen) =>
    api.get<ColaImagenes>('/admin/imagenes', { params: estado ? { estado } : {} }),
  rutaArchivo: (id: Id) => `/api/admin/imagenes/${id}/archivo`,
  aprobar: (id: Id) => api.put(`/admin/imagenes/${id}/aprobar`),
  rechazar: (id: Id, motivo: string) => api.put(`/admin/imagenes/${id}/rechazar`, { motivo }),
}
