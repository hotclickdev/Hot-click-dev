import { encargoDesdeRespuesta, type Encargo } from '@/services/encargoService'

export type FalloEncargo = 'noEncontrado' | 'falloCarga'

export function clasificarErrorCarga(err: unknown): FalloEncargo {
  const status = (err as { response?: { status?: number } } | null | undefined)?.response?.status
  if (status === 400 || status === 404 || status === 410) return 'noEncontrado'
  return 'falloCarga'
}

export function clasificarRespuesta(data: unknown): Encargo | null {
  const encargo = encargoDesdeRespuesta(data)
  if (encargo && typeof encargo === 'object' && 'id' in encargo && 'estado' in encargo) return encargo
  return null
}
