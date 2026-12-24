import { useQuery } from '@tanstack/react-query'
import { negocioService } from '@/services/negocioService'

const VIGENCIA_MS = 60_000
/** Tope del directorio público (`DirectorioNegociosService.LIMITE_MAXIMO`). */
export const TOPE_TIENDAS = 200

/** Directorio público de negocios; lo comparten el inicio (6 tarjetas) y el bloque «Tiendas» de Explorar (total). */
export function useNegociosPublicos() {
  return useQuery({
    queryKey: ['inicio', 'negocios', TOPE_TIENDAS],
    queryFn: ({ signal }) => negocioService.buscar({ limite: TOPE_TIENDAS }, signal).then((r) => (Array.isArray(r.data) ? r.data : [])),
    staleTime: VIGENCIA_MS,
  })
}
