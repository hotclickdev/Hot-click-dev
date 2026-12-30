import api from './api'
import type { Id, JsonBody } from '@/types/api'

export const equipoService = {
  getAll: () => api.get('/empresa/equipo'),
  invitacionesPendientes: () => api.get('/empresa/equipo/invitaciones'),
  reenviarInvitacion: (id: Id) => api.post(`/empresa/equipo/invitaciones/${id}/reenviar`),
  revocarInvitacion: (id: Id) => api.delete(`/empresa/equipo/invitaciones/${id}`),
  invitar: (data: JsonBody) => api.post('/empresa/equipo', data),
  /** D216: solo el admin de la plataforma en soporte con escritura; el servidor fija el rol y exige el código 2FA. */
  invitarComoSoporte: (data: JsonBody) => api.post('/empresa/equipo/soporte', data),
  cambiarRol: (id: Id, rolEnEmpresa: string) => api.put(`/empresa/equipo/${id}/rol`, { rolEnEmpresa }),
  eliminar: (id: Id) => api.delete(`/empresa/equipo/${id}`),
}
