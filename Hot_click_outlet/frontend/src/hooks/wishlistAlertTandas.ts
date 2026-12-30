import type { Id } from '@/types/api'
import type { Producto } from '@/types/producto'

export const TANDA_TAMANO = 4

export type ResultadoPeticion = {
  id: Id
  respondido: boolean
  producto?: Producto
}

export function partirEnTandas<T>(lista: T[], tamanio: number = TANDA_TAMANO): T[][] {
  const paso = Math.max(1, Math.floor(tamanio))
  const tandas: T[][] = []
  for (let i = 0; i < lista.length; i += paso) {
    tandas.push(lista.slice(i, i + paso))
  }
  return tandas
}

export function debeAnotarRevision(resultados: ResultadoPeticion[]): boolean {
  return resultados.some((r) => r.respondido)
}

// Un 4xx (salvo 429) es respuesta definitiva del servidor: cuenta como revisada.
// Un 5xx, un 429 o no tener `response` (sin conexión) cuentan como fallo y se vuelven a revisar.
export function clasificarErrorWishlist(err: unknown): boolean {
  const status = typeof err === 'object' && err !== null
    ? (err as { response?: { status?: unknown } }).response?.status
    : undefined
  return typeof status === 'number' && status >= 400 && status < 500 && status !== 429
}

export async function revisarPorTandas<T, R>(
  lista: T[],
  pedir: (item: T) => Promise<R>,
  debeSeguir: () => boolean = () => true,
): Promise<R[]> {
  let resultados: R[] = []
  for (const tanda of partirEnTandas(lista)) {
    if (!debeSeguir()) return resultados
    resultados = resultados.concat(await Promise.all(tanda.map(pedir)))
  }
  return resultados
}

export function productosRespondidos(resultados: ResultadoPeticion[]): Producto[] {
  return resultados
    .filter((r): r is ResultadoPeticion & { producto: Producto } => Boolean(r.producto))
    .map((r) => r.producto)
}
