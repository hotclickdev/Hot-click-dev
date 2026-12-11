import { useQuery } from '@tanstack/react-query'
import { contenidoPublicoService, type ContenidoPublico, type FiltrosContenido } from '@/services/contenidoPublicoService'

const VIGENCIA_MS = 60_000

/**
 * Lista de contenido público. Si el servidor lo tiene apagado (404) o falla, la lista queda vacía y la fila
 * se oculta: nunca se muestra un error por esto.
 */
export function useContenidoLista(filtros: FiltrosContenido, habilitado = true) {
  const q = useQuery({
    queryKey: ['contenido-publico', 'lista', filtros.tipo ?? '', filtros.grupo ?? '', filtros.page ?? 0, filtros.size ?? 12],
    queryFn: () => contenidoPublicoService.listar(filtros),
    enabled: habilitado,
    staleTime: VIGENCIA_MS,
    retry: false,
  })
  const items: ContenidoPublico[] = q.data?.items ?? []
  return { items, cargando: q.isPending && habilitado, apagado: q.data === null }
}
