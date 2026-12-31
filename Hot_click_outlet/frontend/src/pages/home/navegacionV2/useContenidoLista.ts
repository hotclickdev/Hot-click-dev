import { useQuery } from '@tanstack/react-query'
import { contenidoActivo } from '@/config/featureFlags'
import { contenidoPublicoService, type ContenidoPublico, type FiltrosContenido } from '@/services/contenidoPublicoService'

const VIGENCIA_MS = 60_000

/**
 * Lista de contenido público. Si el servidor lo tiene apagado (404) o falla, la lista queda vacía y la fila
 * se oculta: nunca se muestra un error por esto. Con `VITE_FF_CONTENIDO` apagado ni se pide (N-048: era un 404 por visita).
 */
export function useContenidoLista(filtros: FiltrosContenido, pedir = true) {
  const activo = contenidoActivo()
  const habilitado = pedir && activo
  const q = useQuery({
    queryKey: ['contenido-publico', 'lista', filtros.tipo ?? '', filtros.grupo ?? '', filtros.page ?? 0, filtros.size ?? 12],
    queryFn: () => contenidoPublicoService.listar(filtros),
    enabled: habilitado,
    staleTime: VIGENCIA_MS,
    retry: false,
  })
  const items: ContenidoPublico[] = q.data?.items ?? []
  return { items, cargando: q.isPending && habilitado, apagado: !activo || q.data === null }
}
