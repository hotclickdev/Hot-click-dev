import api from './api'
import type { Id, JsonBody } from '@/types/api'

export const marcaService = {
  /** Sin auth — usado por catálogo/búsqueda */
  getPublicas: () =>
    api.get('/marcas/publicas'),

  getAll: () =>
    api.get('/marcas'),

  create: (data: JsonBody) =>
    api.post('/marcas', data),

  update: (id: Id, data: JsonBody) =>
    api.put(`/marcas/${id}`, data),

  delete: (id: Id) =>
    api.delete(`/marcas/${id}`),

  importBulk: (items: JsonBody[]) =>
    api.post('/marcas/bulk', items),

  /** Aviso de desnudez antes de subir: si el vendedor elige otra, rechaza con `FotoNoConfirmadaError` (sin petición). */
  uploadLogo: async (formData: FormData) => {
    const file = formData.get('file')
    if (file instanceof File) {
      // Import diferido: este servicio también lo usa el catálogo público y no debe arrastrar el aviso.
      // Si el chunk no baja, se sube sin aviso (el servidor revisa igual).
      const aviso = await import('@/utils/avisoDesnudez/confirmarFoto').catch(() => null)
      if (aviso && !(await aviso.confirmarAntesDeSubir(file))) throw new aviso.FotoNoConfirmadaError()
    }
    return api.post('/marcas/logo', formData, { headers: { 'Content-Type': undefined } })
  },
}
