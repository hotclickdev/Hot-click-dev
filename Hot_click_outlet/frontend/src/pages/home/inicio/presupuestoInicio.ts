import type { Producto } from '@/types/producto'
import { esProductoCotizable } from '@/utils/precioProducto'
import { conStock } from '../homeCompraHelpers'

export const CLAVES_PRESUPUESTO = ['chiquito', 'especial', 'grande'] as const
export type ClavePresupuesto = typeof CLAVES_PRESUPUESTO[number]
export type EntradaPresupuesto = { clave: ClavePresupuesto; to: string }

/** Precio en la posición `p` (0..1) de la lista ordenada. */
function percentil(ordenados: number[], p: number): number {
  return ordenados[Math.min(ordenados.length - 1, Math.max(0, Math.ceil(ordenados.length * p) - 1))]
}

/**
 * «Regalos para todo presupuesto»: parte el catálogo cargado en tercios de precio y arma el enlace al catálogo ya
 * filtrado. Las cifras van solo en el enlace, nunca en esta sección. Los productos a cotizar no cuentan.
 * Si los precios no alcanzan para tres tramos distintos no hay entradas: ninguna puede abrir un catálogo vacío.
 */
export function entradasPresupuesto(catalogo: Producto[]): EntradaPresupuesto[] {
  // Solo con stock: el catálogo abre con «En stock» puesto y un tramo de agotados saldría vacío.
  const precios = conStock(catalogo)
    .filter((p) => !esProductoCotizable(p) && Number.isFinite(p.precio) && p.precio > 0)
    .map((p) => p.precio)
    .sort((a, b) => a - b)
  if (precios.length < 3) return []
  const bajo = percentil(precios, 1 / 3)
  const alto = percentil(precios, 2 / 3)
  if (!(bajo < alto && alto < precios[precios.length - 1])) return []
  return [
    { clave: 'chiquito', to: `/productos?precioMax=${bajo}` },
    { clave: 'especial', to: `/productos?precioMin=${bajo + 1}&precioMax=${alto}` },
    { clave: 'grande', to: `/productos?precioMin=${alto + 1}` },
  ]
}
