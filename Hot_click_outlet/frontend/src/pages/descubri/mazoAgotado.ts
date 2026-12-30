import { productoYaVisto, type GustosPerfil } from '@/utils/gustos'
import type { Producto } from '@/types/producto'

/**
 * true si ya no queda ningún producto por ver: rearmar el mazo daría otra vez un mazo vacío
 * (H-91). Usa el mismo criterio que `armarMazo` en `DescubriPage`.
 */
export function mazoAgotado(products: readonly Producto[], perfil: GustosPerfil): boolean {
  return !products.some((p) => !productoYaVisto(p.id, perfil))
}
