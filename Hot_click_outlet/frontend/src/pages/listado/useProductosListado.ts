import { useQuery } from '@tanstack/react-query'
import { marcaService } from '@/services/marcaService'
import { normalizeProduct, productService } from '@/services/productService'
import { cargarCatalogoCompleto } from '@/pages/catalogo/useCatalogoFetch'
import { colapsarGruposVariante } from '@/pages/catalogo/catalogoHelpers'
import type { CatalogMarca } from '@/pages/catalogo/catalogoTipos'
import type { Producto } from '@/types/producto'

const VIGENCIA_MS = 60_000

type Alcance = { categoria?: string; marcaId?: string; habilitado?: boolean }

/**
 * Productos del listado único. El servidor filtra por categoría (`GET /productos?categoria=`) o por marca
 * (`GET /productos/marca/:id`); el resto de filtros (tienda, precio, orden) se aplican en el cliente.
 * Una sola consulta con caché: cambiar tienda, precio u orden no vuelve a pedir nada.
 */
export function useProductosListado({ categoria = '', marcaId = '', habilitado = true }: Alcance) {
  const consulta = useQuery({
    queryKey: ['listado-productos', categoria, categoria ? '' : marcaId],
    queryFn: async () => {
      const traer = categoria
        ? (pg: number, size: number) => productService.getAll(pg, size, { categoria })
        : marcaId
          ? (pg: number, size: number) => productService.getByMarca(marcaId, pg, size)
          : (pg: number, size: number) => productService.getAll(pg, size)
      const todos = await cargarCatalogoCompleto(traer)
      return colapsarGruposVariante(todos.map(normalizeProduct) as Producto[])
    },
    staleTime: VIGENCIA_MS,
    enabled: habilitado,
  })
  return {
    productos: consulta.data ?? [],
    cargando: !habilitado || consulta.isLoading,
    error: consulta.isError,
    reintentar: () => { void consulta.refetch() },
  }
}

/** Marcas públicas (`GET /marcas/publicas`): las que la API ya devuelve, sin inventar datos. */
export function useMarcasPublicas() {
  const consulta = useQuery({
    queryKey: ['marcas-publicas'],
    queryFn: async () => {
      const r = await marcaService.getPublicas()
      const cuerpo = r.data as { data?: unknown } | unknown[] | undefined
      const lista = Array.isArray(cuerpo) ? cuerpo : (cuerpo as { data?: unknown } | undefined)?.data
      return Array.isArray(lista) ? lista as CatalogMarca[] : []
    },
    staleTime: VIGENCIA_MS,
  })
  return { marcas: consulta.data ?? [], cargando: consulta.isLoading, error: consulta.isError, reintentar: () => { void consulta.refetch() } }
}
