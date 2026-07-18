import axios from 'axios'
import { unwrapResponseDTO } from './api'
import { normalizeProduct } from './productService'
import useTiendaStore from '../store/tiendaStore'

// Instancia sin interceptor JWT — todas las llamadas son públicas
const tiendaApi = axios.create({
  baseURL: '/api/tienda',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
})

// Adjunta el slug activo como header en cada petición.
// El backend hoy resuelve el tenant por path variable ({slug} en la URL);
// este header es redundante para las rutas actuales pero cubre endpoints
// futuros que no lleven el slug en el path (ver SlugTenantInterceptor.java).
tiendaApi.interceptors.request.use((config) => {
  const slug = useTiendaStore.getState().slug
  if (slug) {
    config.headers['X-Tenant-Slug'] = slug
  }
  return config
})

// Auto-unwrap ResponseDTO { success, message, data } — mismo unwrap que api.js,
// pero SIN su manejo de 401 (acá no hay sesión que refrescar ni login al que redirigir)
tiendaApi.interceptors.response.use(unwrapResponseDTO, (error) => Promise.reject(error))

const tiendaService = {
  /** Metadatos públicos de la tienda: nombre, logo, colores. */
  getInfo: (slug) =>
    tiendaApi.get(`/${slug}`).then(r => r.data),

  /** Catálogo paginado. Parámetros opcionales: q (búsqueda), categoriaId. */
  getProductos: (slug, { page = 0, size = 20, q, categoriaId } = {}) =>
    tiendaApi.get(`/${slug}/productos`, { params: { page, size, q, categoriaId } })
      .then(r => ({
        ...r.data,
        content: (r.data.content ?? []).map(normalizeProduct),
      })),

  /** Detalle de un producto individual. */
  getProducto: (slug, productoId) =>
    tiendaApi.get(`/${slug}/productos/${productoId}`)
      .then(r => normalizeProduct(r.data)),

  /** Categorías de la tienda. */
  getCategorias: (slug) =>
    tiendaApi.get(`/${slug}/categorias`).then(r => r.data ?? []),

  /** Marcas de la tienda. */
  getMarcas: (slug) =>
    tiendaApi.get(`/${slug}/marcas`).then(r => r.data ?? []),

  /**
   * Crea un pedido como invitado.
   * @param {string} slug
   * @param {{ nombreCliente, correoCliente, telefonoCliente, direccionEntrega,
   *            metodoPago, metodoEnvio, notas,
   *            items: Array<{productoId, cantidad}> }} dto
   */
  crearPedido: (slug, dto) =>
    tiendaApi.post(`/${slug}/pedidos`, dto).then(r => r.data),
}

export default tiendaService
