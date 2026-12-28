import type { Id } from '@/types/api'
import type { Producto } from '@/types/producto'

export const TANDA_TAMANO = 4

export type ResultadoPeticion = {
  id: Id
  respondido: boolean
  producto?: Producto
}

export function partirEnTandas<T>(lista: T[], tamanio: number = TANDA_TAMANO): T[][] {
  const tandas: T[][] = []
  for (let i = 0; i < lista.length; i += tamanio) {
    tandas.push(lista.slice(i, i + tamanio))
  }
  return tandas
}

export function debeAnotarRevision(resultados: ResultadoPeticion[]): boolean {
  return resultados.some((r) => r.respondido)
}

export function productosRespondidos(resultados: ResultadoPeticion[]): Producto[] {
  return resultados
    .filter((r): r is ResultadoPeticion & { producto: Producto } => Boolean(r.producto))
    .map((r) => r.producto)
}
