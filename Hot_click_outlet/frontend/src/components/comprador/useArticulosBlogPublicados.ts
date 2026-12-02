import { useQuery } from '@tanstack/react-query'
import { blogService } from '@/services/blogService'
import { listaEntradas } from '@/pages/blog/blogHelpers'

/** Clave compartida: los tests la precargan y el admin puede invalidarla al publicar. */
export const CLAVE_ARTICULOS_BLOG_PUBLICADOS = ['blog-publico-cantidad'] as const

const VIGENCIA_MS = 10 * 60_000

async function contarArticulosPublicados(): Promise<number> {
  const r = await blogService.getPublicos()
  return listaEntradas(r.data).length
}

/**
 * Cantidad de artículos publicados (`/api/blog/publico`). Mientras carga o si falla cuenta 0:
 * el enlace al blog queda oculto en vez de llevar a una página vacía.
 */
export function useArticulosBlogPublicados(): number {
  const { data } = useQuery({
    queryKey: CLAVE_ARTICULOS_BLOG_PUBLICADOS,
    queryFn: contarArticulosPublicados,
    staleTime: VIGENCIA_MS,
    retry: false,
  })
  return data ?? 0
}
