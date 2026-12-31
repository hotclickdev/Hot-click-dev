import api from './api'
import type { Id } from '@/types/api'

export type EncargoFotoCrear = {
  descripcion: string
  cantidad: number | null
  /** Colones enteros. */
  presupuesto: number | null
  correo: string | null
  telefono: string | null
  /** Referencia que devuelve POST /servicios/fotos; null si la persona no quiso adjuntarla. */
  foto: string | null
  aceptaFoto: boolean
  aceptaPrivacidad: boolean
  autorizaAvisar: boolean
  negocios: string[]
  turnstileToken?: string
}

export type FiltroEncargos = 'nuevo' | 'gestion' | 'resuelto' | 'todos'

/** Encargos desde /buscar/foto: el comprador los deja y el admin de plataforma los gestiona. */
export const encargoFotoService = {
  crear: (datos: EncargoFotoCrear) => api.post('/public/encargos-foto', datos),

  listar: (filtro: FiltroEncargos, page = 0) => api.get('/admin/encargos-foto', { params: { filtro, page, size: 20 } }),

  actualizar: (id: Id, cambio: { estado?: string; notaInterna?: string }) => api.put(`/admin/encargos-foto/${id}`, cambio),

  responder: (id: Id, mensaje: string) => api.post(`/admin/encargos-foto/${id}/responder`, { mensaje }),

  avisarNegocios: (id: Id) => api.post(`/admin/encargos-foto/${id}/avisar-negocios`),
}
