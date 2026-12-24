import { useQuery } from '@tanstack/react-query'
import { categoriaCatalogoService } from '@/services/categoriaCatalogoService'
import { normalizeProduct, productService } from '@/services/productService'
import { cargarCatalogoCompleto } from '@/pages/catalogo/useCatalogoFetch'
import { colapsarGruposVariante } from '@/pages/catalogo/catalogoHelpers'
import type { Producto } from '@/types/producto'

const VIGENCIA_MS = 60_000

function esNoEncontrada(error: unknown): boolean {
  return (error as { response?: { status?: number } } | null)?.response?.status === 404
}

/** Datos de /categoria/:slug. `noExiste` separa el 404 (aviso amable) de una falla de red (reintentar). */
export function useCategoriaPublica(slug: string) {
  const consulta = useQuery({
    queryKey: ['categoria-publica', slug],
    queryFn: () => categoriaCatalogoService.porSlug(slug),
    staleTime: VIGENCIA_MS,
    retry: (intentos, error) => !esNoEncontrada(error) && intentos < 1,
  })
  return {
    categoria: consulta.data,
    cargando: consulta.isLoading,
    noExiste: esNoEncontrada(consulta.error),
    error: consulta.isError,
    reintentar: () => { void consulta.refetch() },
  }
}

/** Productos SOLO de la categoría: los filtra el servidor (`GET /productos?categoria=`). */
export function useProductosDeCategoria(slug: string) {
  const consulta = useQuery({
    queryKey: ['categoria-productos', slug],
    queryFn: async () => {
      const todos = await cargarCatalogoCompleto((pagina, tamano) => productService.getAll(pagina, tamano, { categoria: slug }))
      return colapsarGruposVariante(todos.map(normalizeProduct) as Producto[])
    },
    staleTime: VIGENCIA_MS,
  })
  return {
    productos: consulta.data,
    cargando: consulta.isLoading,
    error: consulta.isError,
    reintentar: () => { void consulta.refetch() },
  }
}
