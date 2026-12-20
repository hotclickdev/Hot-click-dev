import { useQuery } from '@tanstack/react-query'
import { productService } from '@/services/productService'
import type { Producto } from '@/types/producto'

const TAMANO_CATALOGO_HOME = 24
const VIGENCIA_MS = 60_000

function listaDePagina(data: unknown): Producto[] {
  if (Array.isArray(data)) return data as Producto[]
  if (data && typeof data === 'object' && 'content' in data) return (data as { content: Producto[] }).content ?? []
  return []
}

/** Consultas de productos que comparten el hero y el inicio clásico (mismas claves, así se piden una sola vez). */
export function useDatosInicio() {
  const destacadosQuery = useQuery({
    queryKey: ['home', 'destacados'],
    queryFn: () => productService.getDestacados().then((r) => r.data),
    staleTime: VIGENCIA_MS,
  })
  const catalogoQuery = useQuery({
    queryKey: ['home', 'catalogo', TAMANO_CATALOGO_HOME],
    queryFn: () => productService.getAll(0, TAMANO_CATALOGO_HOME).then((r) => listaDePagina(r.data)),
    staleTime: VIGENCIA_MS,
  })
  return { destacadosQuery, catalogoQuery }
}
