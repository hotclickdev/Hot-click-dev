import type { ProductoEmprendedor } from '../types'

export const TODOS = 'Todos'

/** Categorías reales de los productos publicados, sin vacías ni repetidas (orden de aparición). */
export function categoriasPublicadas(publicados: ProductoEmprendedor[]): string[] {
  const categorias: string[] = []
  for (const producto of publicados) {
    const categoria = producto.categoria.trim()
    if (categoria && !categorias.includes(categoria)) categorias.push(categoria)
  }
  return categorias
}

/** Quita mayúsculas y tildes para que «Café» coincida con «cafe». */
export function normalizarTexto(texto: string): string {
  return texto.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
}

export type FiltroTienda = { categoria: string; busqueda: string }

/** Combina la categoría elegida con la búsqueda por nombre (sin mayúsculas ni tildes). */
export function filtrarProductos(publicados: ProductoEmprendedor[], filtro: FiltroTienda): ProductoEmprendedor[] {
  const consulta = normalizarTexto(filtro.busqueda.trim())
  return publicados.filter((producto) => {
    const enCategoria = filtro.categoria === TODOS || producto.categoria.trim() === filtro.categoria
    const enBusqueda = !consulta || normalizarTexto(producto.nombre).includes(consulta)
    return enCategoria && enBusqueda
  })
}
