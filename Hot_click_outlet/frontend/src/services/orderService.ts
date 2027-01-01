import api from './api'
import type { Id, JsonBody } from '@/types/api'

export const orderService = {
  create: (data: JsonBody) => api.post('/pedidos', data),
  createManual: (data: JsonBody) => api.post('/pedidos/manual', data),
  getById: (id: Id) => api.get(`/pedidos/${id}`),
  getCompra: (id: Id) => api.get(`/pedidos/${id}/compra`),
  getByUser: (userId: Id, page = 0, size = 20) => api.get(`/pedidos/usuario/${userId}?page=${page}&size=${size}`),
  getAll: () => api.get('/pedidos'),
  /** Página de pedidos del negocio (más recientes primero): data = { content, totalElements, totalPages, number, size }. */
  getPage: (page = 0, size = 20) => api.get('/pedidos', { params: { page, size } }),
  getPending: () => api.get('/pedidos/pendientes'),
  getDespacho: (id: Id) => api.get(`/pedidos/${id}/despacho`),
  updateStatus: (id: Id, estado: string, nota?: string | null) => api.put(`/pedidos/${id}/estado`, { estado, nota: nota || null }),
  marcarEntregadoNegocio: (id: Id) => api.post(`/pedidos/${id}/marcar-entregado`),
  asignarGuia:  (id: Id, numeroGuia: string) => api.put(`/pedidos/${id}/guia`, { numeroGuia }),
  procesarEnvio:(id: Id, guia: string, costoEnvio: number) => api.put(`/pedidos/${id}/envio`, { guia, costoEnvio }),
  delete: (id: Id) => api.delete(`/pedidos/${id}`),
  notificar: (id: Id) => api.post(`/pedidos/${id}/notificar`),
}

export const ventaService = {
  create: (data: JsonBody) => api.post('/ventas', data),
  getAll: (page = 0, size = 300) => api.get('/ventas', { params: { page, size } }),
  getClientes: () => api.get('/ventas/clientes'),
}

export const adminService = {
  getDashboard: () => api.get('/admin/dashboard'),
  getUsers: () => api.get('/admin/usuarios'),
  getOperadores: () => api.get('/admin/usuarios/operadores'),
  getPendingUsers: () => api.get('/admin/usuarios/pendientes'),
  approveUser: (id: Id, body: JsonBody = { rol: 'USUARIO_FINAL' }) => api.put(`/admin/usuarios/${id}/aprobar`, body),
  rejectUser: (id: Id) => api.put(`/admin/usuarios/${id}/rechazar`),
  setRole: (id: Id, rol: string) => api.put(`/admin/usuarios/${id}/rol`, { rol }),
  setStatus: (id: Id, estado: string) => api.put(`/admin/usuarios/${id}/estado`, { estado }),
  blockUser: (id: Id) => api.put(`/admin/usuarios/${id}/bloquear`),
  unblockUser: (id: Id) => api.put(`/admin/usuarios/${id}/desbloquear`),
  deleteUser: (id: Id) => api.delete(`/admin/usuarios/${id}`),
  restoreUser: (id: Id) => api.put(`/admin/usuarios/${id}/restaurar`),
  getEmpresas: (params?: { page?: number; size?: number }) =>
    api.get('/admin/empresas', params ? { params } : undefined),
  getEmpresasSinUbicacion: () => api.get('/admin/empresas/sin-ubicacion'),
  getEmpresa: (id: Id) => api.get(`/admin/empresas/${id}`),
  getEmpresaTab: (id: Id, tab: string, params?: Record<string, unknown>) =>
    api.get(`/admin/empresas/${id}/${tab}`, params ? { params } : undefined),
  setEmpresaPlan: (id: Id, plan: string) => api.put(`/admin/empresas/${id}/plan`, { plan }),
  setEmpresaEstado: (id: Id, estadoEmpresa: string, motivo?: string) =>
    api.put(`/admin/empresas/${id}/estado`, { estadoEmpresa, motivo: motivo ?? null }),
  setEmpresaVisibilidad: (id: Id, visibilidadPublica: boolean) =>
    api.put(`/admin/empresas/${id}/visibilidad`, { visibilidadPublica }),
  /** Carrusel del inicio: solo superadmin; el backend rechaza negocios no activos u ocultos. */
  setEmpresaDestacado: (id: Id, destacado: boolean) =>
    api.put(`/admin/empresas/${id}/destacado`, { destacado }),
  /** Con motivo, la sesión de soporte entra directo en modo escritura. */
  impersonarEmpresa: (id: Id, motivo: string) => api.post(`/admin/empresas/${id}/impersonar`, { motivo }),
  invitarMiembroEmpresa: (id: Id, body: JsonBody) => api.post(`/admin/empresas/${id}/equipo`, body),
  cambiarRolMiembroEmpresa: (id: Id, miembroId: Id, rolEnEmpresa: string, motivo: string) =>
    api.put(`/admin/empresas/${id}/equipo/${miembroId}/rol`, { rolEnEmpresa, motivo }),
  eliminarMiembroEmpresa: (id: Id, miembroId: Id, motivo: string) =>
    api.delete(`/admin/empresas/${id}/equipo/${miembroId}`, { data: { motivo } }),
  /** Dueño del negocio: un miembro (usuarioId) queda en el acto; un correo de afuera recibe una invitación. */
  asignarPropietarioEmpresa: (id: Id, body: { usuarioId?: number; correo?: string; nombre?: string; motivo: string }) =>
    api.put(`/admin/empresas/${id}/propietario`, body),
  // Fuera de /admin/** a propósito: quien cierra la sesión está autenticado como
  // el usuario impersonado, no como ADMIN (ver ImpersonacionController en el backend).
  finalizarImpersonacion: (id: Id) => api.post(`/impersonacion/${id}/finalizar`),
  habilitarEscrituraImpersonacion: (id: Id, motivo: string) =>
    api.post(`/impersonacion/${id}/escritura`, { motivo }),
  getUsuario: (id: Id) => api.get(`/usuarios/${id}`),
  updateUsuario: (id: Id, body: JsonBody) => api.put(`/usuarios/${id}`, body),
  health: () => api.get('/health'),
  /** Exige la contraseña del usuario (seg-altos-2 (c)). */
  // Confirmación: contraseña, o código por correo en cuentas que solo entran por SSO.
  resetDatos: (confirmacion: { password?: string; codigo?: string }) => api.post('/admin/reset-datos', confirmacion),
  resetConfirmacion: () =>
    api.get<{ data?: { metodo?: 'PASSWORD' | 'CODIGO' } }>('/admin/reset-confirmacion').then(r => r.data?.data?.metodo ?? 'PASSWORD'),
  resetEnviarCodigo: () => api.post('/admin/reset-codigo'),
  resetPlataformaQa: (confirmacion: string) =>
    api.post('/admin/reset-plataforma-qa', { confirmacion }),
  borrarPedidosCancelados: () => api.delete('/admin/pedidos/cancelados'),
}

export const warehouseService = {
  getAll: (params?: Record<string, unknown>) => api.get('/bodegas', params ? { params } : undefined),
  create: (data: JsonBody) => api.post('/bodegas', data),
  update: (id: Id, data: JsonBody) => api.put(`/bodegas/${id}`, data),
  delete: (id: Id) => api.delete(`/bodegas/${id}`),
  importBulk: (items: JsonBody[]) => api.post('/bodegas/bulk', items),
  getUbicacionDespacho: () => api.get('/bodegas/ubicacion-despacho'),
  getStockMovements: (productoId: Id) => api.get(`/stock/movimientos/${productoId}`),
  adjustStock: (productoId: Id, data: JsonBody) => api.post(`/stock/ajuste-entrada/${productoId}`, data),
}

export const categoriaService = {
  getAll: () => api.get('/categorias'),
  create: (data: JsonBody) => api.post('/categorias', data),
  update: (id: Id, data: JsonBody) => api.put(`/categorias/${id}`, data),
  delete: (id: Id) => api.delete(`/categorias/${id}`),
  importBulk: (items: JsonBody[]) => api.post('/categorias/bulk', items),
}
