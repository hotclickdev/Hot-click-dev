import { useQuery } from '@tanstack/react-query'
import { ocasionService } from '@/services/ocasionService'

const VIGENCIA_MS = 60_000
const TAMANO = 24

export const esNoEncontrada = (error: unknown): boolean =>
  (error as { response?: { status?: number } } | null)?.response?.status === 404

/** Lista de ocasiones activas (el servidor la cachea 5 minutos). */
export function useOcasiones() {
  return useQuery({ queryKey: ['ocasiones'], queryFn: ocasionService.listar, staleTime: 5 * VIGENCIA_MS })
}

/** Productos de una ocasión, por página. El 404 (ocasión inexistente o apagada) no se reintenta. */
export function useProductosOcasion(slug: string, pagina: number) {
  return useQuery({
    queryKey: ['ocasion-productos', slug, pagina],
    queryFn: () => ocasionService.productos(slug, pagina, TAMANO),
    staleTime: VIGENCIA_MS,
    retry: (intentos, error) => !esNoEncontrada(error) && intentos < 1,
  })
}

export function useNegociosOcasion(slug: string) {
  return useQuery({
    queryKey: ['ocasion-negocios', slug],
    queryFn: () => ocasionService.negocios(slug, 0, TAMANO),
    staleTime: VIGENCIA_MS,
    retry: (intentos, error) => !esNoEncontrada(error) && intentos < 1,
  })
}
