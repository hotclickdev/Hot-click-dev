import { productService } from '@/services/productService'
import { marcaService } from '@/services/marcaService'
import { cargarCatalogoCompleto } from '@/pages/catalogo/useCatalogoFetch'
import type { Producto } from '@/types/producto'
import { getBrandCache, getProductCache, setBrandCache, setProductCache, type MarcaBusqueda } from './searchPanelHelpers'

let vuelo: Promise<void> | null = null

function marcasDesdeRespuesta(data: unknown): MarcaBusqueda[] {
  const envelope = data as { data?: unknown }
  const brands = envelope?.data ?? data ?? []
  return Array.isArray(brands) ? brands as MarcaBusqueda[] : []
}

/**
 * Una sola carga de productos y marcas para el panel y el desplegable del header.
 * Trae el catálogo público completo, igual que /productos: la API pública no busca por texto y con una sola página
 * las sugerencias decían «No encontramos» productos que sí existen. `getAll` ya normaliza cada producto.
 */
export function asegurarCatalogoBusqueda(): Promise<void> {
  if (getProductCache() && getBrandCache()) return Promise.resolve()
  if (vuelo) return vuelo
  vuelo = Promise.all([
    getProductCache()
      ? Promise.resolve()
      : cargarCatalogoCompleto((pagina, tamano) => productService.getAll(pagina, tamano))
        .then((todos) => { setProductCache(todos as Producto[]) }),
    getBrandCache()
      ? Promise.resolve()
      : marcaService.getPublicas().then((respuesta) => { setBrandCache(marcasDesdeRespuesta(respuesta.data)) }),
  ])
    .then(() => undefined)
    .catch((err: unknown) => { console.error('[busqueda] productos/marcas', err) })
    .finally(() => { vuelo = null })
  return vuelo
}
