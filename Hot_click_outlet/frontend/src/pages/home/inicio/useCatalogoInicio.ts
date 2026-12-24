import { useQuery } from '@tanstack/react-query'
import { productService } from '@/services/productService'
import type { Producto } from '@/types/producto'

const VIGENCIA_MS = 60_000
/** Tope del catálogo público por página (`MAX_PAGE_SIZE_PUBLIC`). */
const TAMANO_CATALOGO = 50
export const CLAVE_CATALOGO_INICIO = ['marcas', 'catalogo', TAMANO_CATALOGO] as const

function listaDePagina(data: unknown): Producto[] {
  if (Array.isArray(data)) return data as Producto[]
  if (data && typeof data === 'object' && 'content' in data) return (data as { content: Producto[] }).content ?? []
  return []
}

/** Primera página grande del catálogo: fotos de los negocios, ofertas, presupuesto y colecciones salen de una sola consulta. */
export function useCatalogoInicio() {
  return useQuery({
    queryKey: CLAVE_CATALOGO_INICIO,
    queryFn: () => productService.getAll(0, TAMANO_CATALOGO).then((r) => listaDePagina(r.data)),
    staleTime: VIGENCIA_MS,
  })
}
