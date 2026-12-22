import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { filtrarProductosConsulta } from '@/pages/catalogo/buscarExplorar'
import { asegurarCatalogoBusqueda } from './searchPanelCatalogo'
import { getProductCache, setBrandCache, setProductCache } from './searchPanelHelpers'

const TOTAL = 341

/** GET /api/productos como responde el servidor: ResponseDTO con una página de Spring y tope de 50 por página. */
const servidor: AxiosAdapter = (config) => {
  let data: unknown = []
  if (config.url === '/productos') {
    const { page, size } = config.params as { page: number; size: number }
    const tamano = Math.min(size, 50)
    const content = Array.from({ length: Math.max(0, Math.min(tamano, TOTAL - page * tamano)) }, (_, i) => {
      const id = page * tamano + i + 1
      return { id, nombreProducto: id === TOTAL ? 'Taladro percutor' : `Producto ${id}`, precioVenta: 1000, stockActual: 1 }
    })
    data = { content, totalElements: TOTAL }
  }
  return Promise.resolve({ status: 200, statusText: 'OK', data: { success: true, message: 'OK', data }, headers: {}, config })
}

const limpiar = () => { setProductCache(null); setBrandCache(null) }

beforeEach(() => { limpiar(); api.defaults.adapter = servidor })
afterEach(() => { limpiar(); delete api.defaults.adapter })

describe('catálogo de las sugerencias del encabezado', () => {
  it('encuentra un producto que está más allá de los primeros 48', async () => {
    await asegurarCatalogoBusqueda()
    const catalogo = getProductCache() ?? []
    expect(catalogo).toHaveLength(TOTAL)
    expect(filtrarProductosConsulta(catalogo, 'taladro').map((p) => p.nombre)).toEqual(['Taladro percutor'])
  })
})
