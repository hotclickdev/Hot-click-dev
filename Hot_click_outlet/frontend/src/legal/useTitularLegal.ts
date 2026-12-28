import { useQuery } from '@tanstack/react-query'
import { legalService, type TitularLegal } from '@/services/legalService'

export const CLAVE_TITULAR = ['legal', 'titular'] as const

const SIN_DATOS: TitularLegal = { nombre: '', cedula: '', domicilio: '' }

const limpio = (v: unknown) => (typeof v === 'string' ? v.trim() : '')

export function normalizarTitular(d: Partial<TitularLegal> | null | undefined): TitularLegal {
  return { nombre: limpio(d?.nombre), cedula: limpio(d?.cedula), domicilio: limpio(d?.domicilio) }
}

/** Datos del titular; vacíos mientras cargan, si fallan o si el servidor no los tiene configurados. */
export function useTitularLegal(): TitularLegal {
  const { data } = useQuery({
    queryKey: CLAVE_TITULAR,
    queryFn: () => legalService.titular().then((r) => normalizarTitular(r.data)),
    staleTime: Infinity,
  })
  return data ?? SIN_DATOS
}
