import { useMemo } from 'react'
import { useQuery } from '@tanstack/react-query'
import { negocioService } from '@/services/negocioService'
import { soloPublicables } from '@/pages/plataforma/destacados'
import { MAX_POR_BLOQUE, armarBloques } from './bannerSlides'
import { useDatosInicio } from './useDatosInicio'

const VIGENCIA_MS = 60_000

/** Datos del carrusel «Modo descubrir», iguales en el inicio con pestañas y en el clásico. */
export function useBloquesCarrusel() {
  const { destacadosQuery, catalogoQuery } = useDatosInicio()
  const negociosQuery = useQuery({
    queryKey: ['home', 'carrusel', 'negocios', MAX_POR_BLOQUE],
    queryFn: () => negocioService.destacados(MAX_POR_BLOQUE).then((r) => (Array.isArray(r.data) ? soloPublicables(r.data) : [])),
    staleTime: VIGENCIA_MS,
  })
  const bloques = useMemo(
    () => armarBloques(destacadosQuery.data ?? [], negociosQuery.data ?? [], catalogoQuery.data ?? []),
    [destacadosQuery.data, negociosQuery.data, catalogoQuery.data],
  )
  return { bloques, cargando: catalogoQuery.isPending || destacadosQuery.isPending || negociosQuery.isPending }
}
