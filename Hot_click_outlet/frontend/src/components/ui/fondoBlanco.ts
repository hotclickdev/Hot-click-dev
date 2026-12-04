import { productService } from '@/services/productService'

export type CupoFondoBlanco = { activo: boolean; usados?: number; limite?: number; restantes?: number }

export type EstadoFondoBlanco = {
  id: string
  estado: 'EN_COLA' | 'PROCESANDO' | 'LISTO' | 'ERROR'
  codigo?: string
  imagen?: string
}

/** Código del backend a clave i18n de `multiImagePicker`. */
const CLAVES_CODIGO: Record<string, string> = {
  SIN_CUPO: 'fondoBlancoSinCupo',
  COLA_LLENA: 'fondoBlancoOcupado',
  EN_REVISION: 'fondoBlancoEnRevision',
  IMAGEN_INVALIDA: 'fondoBlancoFotoInvalida',
  URL_INVALIDA: 'fondoBlancoFotoInvalida',
  APAGADO: 'fondoBlancoNoDisponible',
  NO_DISPONIBLE: 'fondoBlancoNoDisponible',
  LENTO: 'fondoBlancoNoDisponible',
}

export function claveErrorFondoBlanco(codigo?: string): string {
  return (codigo && CLAVES_CODIGO[codigo]) || 'fondoBlancoError'
}

function datos<T>(payload: unknown): T | undefined {
  if (!payload || typeof payload !== 'object') return undefined
  return (payload as { data?: T }).data
}

/** Código de rechazo de un error de axios (`{ data: { codigo } }`). */
export function codigoDeError(err: unknown): string | undefined {
  const body = (err as { response?: { data?: unknown } } | null)?.response?.data
  return datos<{ codigo?: string }>(body)?.codigo
}

export async function consultarCupoFondoBlanco(): Promise<CupoFondoBlanco> {
  try {
    const r = await productService.fondoBlancoCupo()
    return datos<CupoFondoBlanco>(r.data) ?? { activo: false }
  } catch {
    return { activo: false }
  }
}

export async function encolarFondoBlanco(url: string): Promise<EstadoFondoBlanco> {
  const r = await productService.fondoBlancoEncolar(url)
  const e = datos<EstadoFondoBlanco>(r.data)
  if (!e?.id) throw new Error('Respuesta sin id')
  return e
}

export async function estadoFondoBlanco(id: string): Promise<EstadoFondoBlanco> {
  const r = await productService.fondoBlancoEstado(id)
  const e = datos<EstadoFondoBlanco>(r.data)
  if (!e?.id) throw new Error('Respuesta sin estado')
  return e
}

/** Data URL (JPG) a archivo, para pasarlo por la subida normal. */
export async function dataUrlAArchivo(dataUrl: string, nombre: string): Promise<File> {
  const blob = await (await fetch(dataUrl)).blob()
  return new File([blob], nombre, { type: blob.type || 'image/jpeg' })
}
