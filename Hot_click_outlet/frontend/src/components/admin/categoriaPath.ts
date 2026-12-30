import type { Id } from '@/types/api'

export type CategoriaArbol = {
  id: Id
  nombreCategoria?: string
  padreId?: Id | null
}

// Ruta de ids desde la raíz hasta la categoría indicada:
// - si el padre no está en la lista, la categoría se trata como primer nivel;
// - si dos categorías se tienen una a otra como padre, se corta al repetir;
// - si la categoría ya no está en la lista, devuelve ruta vacía.
export function rutaCategoria(
  value: Id | null | undefined | '',
  categories: CategoriaArbol[],
): string[] {
  if (value === null || value === undefined || value === '') return []
  const porId = new Map(categories.map((c) => [String(c.id), c]))
  let actual = porId.get(String(value))
  if (!actual) return []
  const ruta = [String(actual.id)]
  const vistos = new Set(ruta)
  while (actual.padreId !== null && actual.padreId !== undefined && String(actual.padreId) !== '') {
    const idPadre = String(actual.padreId)
    if (vistos.has(idPadre)) break
    const padre = porId.get(idPadre)
    if (!padre) break
    ruta.unshift(idPadre)
    vistos.add(idPadre)
    actual = padre
  }
  return ruta
}

export function ariaLabelNivel(nivel: number): string {
  if (nivel === 0) return 'Categoría'
  if (nivel === 1) return 'Subcategoría, nivel 2'
  return `nivel ${nivel + 1}`
}
